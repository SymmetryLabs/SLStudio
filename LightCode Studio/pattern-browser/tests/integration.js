// Integration test: spawns the REAL Open Stage Control 1.31.1 binary headless,
// loads custom-module.js, and verifies actual OSC UDP packets on the wire.
// Run: node tests/integration.js
'use strict';

const {spawn, execSync} = require('child_process');
const dgram = require('dgram');
const fs = require('fs');
const http = require('http');
const net = require('net');
const os = require('os');
const path = require('path');

const SRC = path.resolve(__dirname, '..');
const APP_BIN = '/Users/Cameron/Downloads/open-stage-control-darwin-x64 3/open-stage-control.app/Contents/MacOS/open-stage-control';
const SCREENSHOT = path.join(__dirname, 'frame-screenshot.png');

// This machine exports ELECTRON_RUN_AS_NODE=1, which would make the app binary
// run as plain Node and reject app flags. Strip it for spawned processes.
const CHILD_ENV = {...process.env};
delete CHILD_ENV.ELECTRON_RUN_AS_NODE;

let passed = 0, failed = 0;
const notRun = [];
function ok(cond, name, extra) {
    if (cond) { passed++; console.log('  ok  ' + name); }
    else { failed++; console.log('  FAIL ' + name + (extra ? ' :: ' + extra : '')); }
}

function freePort() {
    return new Promise((resolve, reject) => {
        const s = net.createServer();
        s.once('error', reject);
        s.listen(0, '127.0.0.1', () => { const p = s.address().port; s.close(() => resolve(p)); });
    });
}
function portIsFree(port) {
    return new Promise(resolve => {
        const s = net.createServer();
        s.once('error', () => resolve(false));
        s.listen(port, '127.0.0.1', () => s.close(() => resolve(true)));
    });
}
function req(port, {method = 'GET', path: p = '/', headers = {}, body} = {}) {
    return new Promise((resolve, reject) => {
        const r = http.request({host: '127.0.0.1', port, path: p, method,
            headers: {Host: `127.0.0.1:${port}`, ...headers}}, res => {
            const chunks = [];
            res.on('data', c => chunks.push(c));
            res.on('end', () => resolve({status: res.statusCode, headers: res.headers, body: Buffer.concat(chunks)}));
            res.on('error', reject);
        });
        r.on('error', reject);
        if (body !== undefined) r.write(body);
        r.end();
    });
}
async function waitFor(cond, ms = 30000, step = 200) {
    const t0 = Date.now();
    while (Date.now() - t0 < ms) {
        try { if (await cond()) return true; } catch (e) {}
        await new Promise(r => setTimeout(r, step));
    }
    return false;
}
function copyProject(config, patterns) {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'pattern-browser-it-'));
    for (const f of ['custom-module.js', 'example-session.json']) {
        fs.copyFileSync(path.join(SRC, f), path.join(dir, f));
    }
    fs.cpSync(path.join(SRC, 'public'), path.join(dir, 'public'), {recursive: true});
    fs.writeFileSync(path.join(dir, 'config.json'), JSON.stringify(config, null, 2));
    fs.writeFileSync(path.join(dir, 'patterns.json'), JSON.stringify(patterns, null, 2));
    return dir;
}
function udpReceiver() {
    const packets = [];
    const sock = dgram.createSocket('udp4');
    sock.on('message', m => packets.push(m));
    return new Promise((resolve, reject) => {
        sock.once('error', reject);
        sock.bind(0, '127.0.0.1', () => resolve({sock, packets, port: sock.address().port}));
    });
}

// Minimal OSC packet parser: address string, typetag string, args.
function parseOSCString(buf, off) {
    const end = buf.indexOf(0, off);
    const str = buf.toString('ascii', off, end);
    return {str, next: off + 4 * Math.ceil((str.length + 1) / 4)};
}
function parseOSC(buf) {
    const a = parseOSCString(buf, 0);
    const t = parseOSCString(buf, a.next);
    const tags = t.str.startsWith(',') ? t.str.slice(1) : '';
    let off = t.next;
    const args = [];
    for (const tag of tags) {
        if (tag === 'i') { args.push({type: 'i', value: buf.readInt32BE(off)}); off += 4; }
        else if (tag === 'f') { args.push({type: 'f', value: buf.readFloatBE(off)}); off += 4; }
        else if (tag === 'd') { args.push({type: 'd', value: buf.readDoubleBE(off)}); off += 8; }
        else if (tag === 's') { const s = parseOSCString(buf, off); args.push({type: 's', value: s.str}); off = s.next; }
        else if ('TFNI'.includes(tag)) { args.push({type: tag}); }
        else { args.push({type: tag, unparsed: true}); break; }
    }
    return {address: a.str, tags, args};
}

async function killProc(proc) {
    if (!proc || proc.exitCode !== null) return;
    proc.kill('SIGTERM');
    const t0 = Date.now();
    while (proc.exitCode === null && Date.now() - t0 < 5000) await new Promise(r => setTimeout(r, 100));
    if (proc.exitCode === null) proc.kill('SIGKILL');
}

async function headlessRun(args) {
    const label = `args=${JSON.stringify(args)}`;
    console.log(`\n-- headless run (${label}) --`);
    const osc = await udpReceiver();
    const httpPort = await freePort();
    const appPort = await freePort();
    const appOscPort = await freePort();
    const patterns = [{
        id: 'AskewPlanes', name: 'Askew Planes', video: '/previews/AskewPlanes.mp4',
        osc: {address: '/GoPattern/AskewPlanes/', args},
    }];
    const dir = copyProject(
        {http: {host: '127.0.0.1', port: httpPort}, allowedHosts: [], allowedOrigins: [],
         osc: {host: '127.0.0.1', port: osc.port}},
        patterns);

    const proc = spawn(APP_BIN, [
        '--no-gui', '--port', String(appPort), '--osc-port', String(appOscPort),
        '--custom-module', path.join(dir, 'custom-module.js'),
        '--load', path.join(dir, 'example-session.json'),
    ], {stdio: ['ignore', 'pipe', 'pipe'], env: CHILD_ENV});
    const appLog = [];
    proc.stdout.on('data', d => appLog.push(d));
    proc.stderr.on('data', d => appLog.push(d));

    const up = await waitFor(async () => (await req(httpPort, {path: '/api/health'})).status === 200, 30000);
    ok(up, `module HTTP up under real app (${label})`, up ? '' : appLog.map(b => b.toString()).join('').slice(-2000));
    if (!up) { await killProc(proc); osc.sock.close(); return; }

    // page-load-equivalent GETs must not send OSC
    await req(httpPort); await req(httpPort, {path: '/api/patterns'}); await req(httpPort, {path: '/api/health'});
    await new Promise(r => setTimeout(r, 300));
    ok(osc.packets.length === 0, `no OSC packet on GET/page load (${label})`, osc.packets.length);

    const post = () => req(httpPort, {method: 'POST', path: '/api/select-pattern',
        headers: {'Content-Type': 'application/json'}, body: JSON.stringify({id: 'AskewPlanes'})});

    let r = await post();
    await new Promise(r2 => setTimeout(r2, 300));
    ok(r.status === 200 && osc.packets.length === 1, `one packet per POST (${label})`, `status=${r.status} packets=${osc.packets.length}`);

    if (osc.packets.length) {
        const p = parseOSC(osc.packets[0]);
        ok(p.address === '/GoPattern/AskewPlanes/', `address bytes exactly /GoPattern/AskewPlanes/ (${label})`, JSON.stringify(p.address));
        const expectedTags = args.map(a => a.type).join('');
        ok(p.tags === expectedTags, `typetag "${expectedTags || '(empty)'}" (${label})`, p.tags);
        let argsOk = p.args.length === args.length;
        args.forEach((a, i) => { if (p.args[i].type !== a.type || ('value' in a && p.args[i].value !== a.value)) argsOk = false; });
        ok(argsOk, `arg values/types match (${label})`, JSON.stringify(p.args));
    }

    r = await post();
    await new Promise(r2 => setTimeout(r2, 300));
    ok(r.status === 200 && osc.packets.length === 2, `two packets on two POSTs (${label})`, osc.packets.length);

    await killProc(proc);
    ok(await waitFor(() => portIsFree(httpPort), 10000), `HTTP port freed after kill (${label})`);
    osc.sock.close();
}

async function guiAttempt() {
    console.log('\n-- GUI screenshot attempt --');
    // The frame URL in example-session.json targets port 3000, so the module must listen there.
    if (!await portIsFree(3000)) { notRun.push('GUI screenshot: port 3000 already in use'); return; }
    const dir = copyProject(
        {http: {host: '127.0.0.1', port: 3000}, allowedHosts: [], allowedOrigins: [],
         osc: {host: '127.0.0.1', port: 57120}},
        [{id: 'AskewPlanes', name: 'Askew Planes', video: '/previews/AskewPlanes.mp4',
          osc: {address: '/GoPattern/AskewPlanes/', args: []}}]);
    const appPort = await freePort();
    const appOscPort = await freePort();
    const proc = spawn(APP_BIN, [
        '--port', String(appPort), '--osc-port', String(appOscPort),
        '--custom-module', path.join(dir, 'custom-module.js'),
        '--load', path.join(dir, 'example-session.json'),
    ], {stdio: ['ignore', 'pipe', 'pipe'], detached: true, env: CHILD_ENV});
    try {
        const up = await waitFor(async () => (await req(httpPort = 3000, {path: '/api/health'})).status === 200, 30000);
        if (!up) { notRun.push('GUI screenshot: module server never came up'); return; }
        await new Promise(r => setTimeout(r, 8000));   // let the window render the frame
        execSync(`screencapture -x "${SCREENSHOT}"`);
        ok(fs.existsSync(SCREENSHOT) && fs.statSync(SCREENSHOT).size > 10000, 'screenshot captured', SCREENSHOT);
    } catch (e) {
        notRun.push('GUI screenshot: ' + e.message);
    } finally {
        try { process.kill(-proc.pid, 'SIGTERM'); } catch (e) { await killProc(proc); }
        await new Promise(r => setTimeout(r, 1500));
        try { process.kill(-proc.pid, 'SIGKILL'); } catch (e) {}
    }
}

let httpPort;
async function main() {
    if (!fs.existsSync(APP_BIN)) {
        console.log('APP BINARY NOT FOUND:', APP_BIN);
        process.exit(1);
    }
    await headlessRun([{type: 'i', value: 1}]);
    await headlessRun([]);
    await guiAttempt();
    if (notRun.length) for (const n of notRun) console.log('  NOT RUN: ' + n);
    console.log(`\n${passed} passed, ${failed} failed, ${notRun.length} not run`);
    process.exit(failed ? 1 : 0);
}

main().catch(e => { console.error('TEST CRASH:', e); process.exit(1); });
