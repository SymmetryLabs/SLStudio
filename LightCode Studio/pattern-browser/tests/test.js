// Unit tests for custom-module.js — plain node, no dependencies.
// Run: node tests/test.js
'use strict';

const fs = require('fs');
const http = require('http');
const net = require('net');
const os = require('os');
const path = require('path');
const vm = require('vm');

const SRC = path.resolve(__dirname, '..');
const MAX_BODY = 4096;

let passed = 0, failed = 0;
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

// Copy the project (config, patterns, module, public/) into a temp dir so tests
// can edit config/patterns and drop dummy files without touching the real tree.
function copyProject(overrides = {}) {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'pattern-browser-'));
    fs.copyFileSync(path.join(SRC, 'custom-module.js'), path.join(dir, 'custom-module.js'));
    fs.cpSync(path.join(SRC, 'public'), path.join(dir, 'public'), {recursive: true, filter: s => !/\.(mp4|webm)$/.test(s)});   // never test against the user's real videos
    const config = JSON.parse(fs.readFileSync(path.join(SRC, 'config.json'), 'utf8'));
    const patterns = JSON.parse(fs.readFileSync(path.join(SRC, 'patterns.json'), 'utf8')).filter(p => p.id === 'AskewPlanes');
    Object.assign(config, overrides.config || {});
    fs.writeFileSync(path.join(dir, 'config.json'), JSON.stringify(config, null, 2));
    fs.writeFileSync(path.join(dir, 'patterns.json'), JSON.stringify(overrides.patterns || patterns, null, 2));
    return dir;
}

// Load custom-module.js the way Open Stage Control does: in a vm sandbox with
// only nativeRequire/send/console/global/__dirname/module.
function loadModule(dir, globalSeed) {
    const calls = [];
    const errors = [];
    const sandbox = {
        nativeRequire: require,
        send: (...a) => { calls.push(a); },
        console: {
            log: (...a) => {},
            error: (...a) => { errors.push(a.map(String).join(' ')); },
            warn: (...a) => {},
        },
        global: globalSeed || {},
        __dirname: dir,
        module: {exports: {}},
    };
    vm.createContext(sandbox);
    vm.runInContext(fs.readFileSync(path.join(dir, 'custom-module.js'), 'utf8'), sandbox, {filename: 'custom-module.js'});
    return {api: sandbox.module.exports, calls, errors, dir};
}

function req(port, {method = 'GET', path: p = '/', headers = {}, body, host = '127.0.0.1'} = {}) {
    return new Promise((resolve, reject) => {
        const r = http.request({
            host, port, path: p, method,
            headers: {Host: `127.0.0.1:${port}`, ...headers},
        }, res => {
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

function portIsFree(port) {
    return new Promise(resolve => {
        const s = net.createServer();
        s.once('error', () => resolve(false));
        s.listen(port, '127.0.0.1', () => s.close(() => resolve(true)));
    });
}

async function waitFor(cond, ms = 5000, step = 50) {
    const t0 = Date.now();
    while (Date.now() - t0 < ms) {
        try { if (await cond()) return true; } catch (e) {}   // ECONNRESET etc. while server restarts
        await new Promise(r => setTimeout(r, step));
    }
    return false;
}

// Minimal PixLite Mk3 API v1.9 simulator: /ver probe plus constantRead/statusRead/statisticRead.
function mockPixlite(port, {password = '', tamper} = {}) {
    const crypto = require('crypto');
    const auth = crypto.createHash('sha256').update(password).digest('base64url');
    const state = {requests: []};
    const server = http.createServer((req2, res) => {
        const url = new URL(req2.url, 'http://device');
        if (req2.method === 'GET' && url.pathname === '/ver') {
            res.setHeader('Content-Type', 'application/json');
            res.end(JSON.stringify({
                prodName: 'PixLite E16-S Mk3', prodFamily: 0x50697833,
                nickname: 'TestPix', fwVer: '3.15.0',
                apiVer: [{maj: 'v1', min: [9, 9]}],
            }));
            return;
        }
        if (req2.method === 'POST' && /^\/v1\.\d+\/$/.test(url.pathname)) {
            if (url.searchParams.get('auth') !== auth) { res.statusCode = 403; res.end(); return; }
            let body = '';
            req2.on('data', c => { body += c; });
            req2.on('end', () => {
                const msg = JSON.parse(body);
                state.requests.push(msg.req);
                const reply = result => {
                    res.setHeader('Content-Type', 'application/json');
                    res.end(JSON.stringify({resp: msg.req, id: msg.id, result}));
                };
                if (msg.req === 'constantRead') {
                    reply({constant: {
                        dev: {macAddr: 'AA:BB:CC:DD:EE:FF', prodName: 'PixLite E16-S Mk3', pixPorts: 16, pwrBanksIn: 2, pwrOut: true},
                        ver: {fw: '3.15.0', hw: '1.0'},
                    }});
                } else if (msg.req === 'statusRead') {
                    reply({status: {mode: 'live', outInt: [{out: 'Pix', fc: [255, 200], progPri: 'Hi'}], state: {}, params: {}, store: []}});
                } else if (msg.req === 'statisticRead') {
                    reply({statistic: {
                        dev: {temp: {current: 42.5, min: 39.0, max: 44.1}, bankVolt: [12050, 12100], cpu: 23},
                        pixPwrOuts: {current: [1250, 0], voltage: [12010, 11990], stat: ['Good', 'Inactv'], fuseGood: [true, true]},
                        pixData: {inFrmRate: 40, outFrmRate: 40, overrun: 0, overrunDrop: 0},
                        diag: {errCnt: 0},
                    }});
                } else {
                    res.end(JSON.stringify({resp: msg.req, id: msg.id, err: {code: 3, msg: 'unsupported request'}}));
                }
            });
            return;
        }
        res.statusCode = 404;
        res.end();
    });
    return new Promise(resolve => server.listen(port, '127.0.0.1', () => resolve({server, state})));
}

const DUMMY_LEN = 5000;

async function main() {
    const port = await freePort();
    const oscPort = 57120;
    const dir = copyProject({config: {http: {host: '127.0.0.1', port}, osc: {host: '127.0.0.1', port: oscPort}}});
    const mod = loadModule(dir);
    console.log(`tmp project: ${dir}  http port: ${port}`);

    mod.api.init();
    ok(await waitFor(async () => (await req(port, {path: '/api/health'})).status === 200), 'server starts listening');

    // ---- static files --------------------------------------------------------
    let r = await req(port);
    ok(r.status === 200 && /text\/html/.test(r.headers['content-type']), 'GET / serves index.html', r.status);
    r = await req(port, {path: '/styles.css'});
    ok(r.status === 200 && /text\/css/.test(r.headers['content-type']), 'GET /styles.css serves css', r.status);
    r = await req(port, {path: '/app.js'});
    ok(r.status === 200 && /javascript/.test(r.headers['content-type']), 'GET /app.js serves js', r.status);
    r = await req(port, {path: '/pixlite.html'});
    ok(r.status === 200 && /text\/html/.test(r.headers['content-type']), 'GET /pixlite.html serves html', r.status);
    r = await req(port, {path: '/pixlite.css'});
    ok(r.status === 200 && /text\/css/.test(r.headers['content-type']), 'GET /pixlite.css serves css', r.status);
    r = await req(port, {path: '/pixlite.js'});
    ok(r.status === 200 && /javascript/.test(r.headers['content-type']), 'GET /pixlite.js serves js', r.status);
    r = await req(port);
    ok(r.status === 200 && r.body.toString().includes('href="/pixlite.html"'), 'GET / links to pixlite.html', r.status);

    // ---- traversal / protected files -----------------------------------------
    for (const p of ['/../config.json', '/%2e%2e/custom-module.js', '/config.json', '/custom-module.js',
                     '/%2e%2e%2fconfig.json', '/previews/../custom-module.js', '/%2E%2E/config.json',
                     '/..%5cconfig.json', '/previews/%2e%2e/%2e%2e/config.json']) {
        r = await req(port, {path: p});
        ok(r.status === 404 || r.status === 403, `traversal blocked: ${p}`, r.status);
    }

    // ---- /api/patterns ---------------------------------------------------------
    r = await req(port, {path: '/api/patterns'});
    const list = JSON.parse(r.body);
    ok(r.status === 200 && Array.isArray(list) && list.length === 1, 'GET /api/patterns returns array');
    const pat = list[0];
    ok(pat.id === 'AskewPlanes' && typeof pat.name === 'string' && typeof pat.video === 'string' &&
       typeof pat.thumb === 'string' && pat.videoAvailable === false, 'pattern shape (videoAvailable false, no mp4)');
    ok(!('osc' in pat) && !('address' in pat) && !JSON.stringify(pat).includes('GoPattern'),
       'no OSC info leaked in /api/patterns');

    // ---- videoAvailable + range requests (dummy file in TMP copy only) ---------
    // NOTE: this is a dummy placeholder file, not a real MP4.
    const previewDir = path.join(dir, 'public', 'previews');
    fs.mkdirSync(previewDir, {recursive: true});
    fs.writeFileSync(path.join(previewDir, 'AskewPlanes.mp4'), Buffer.concat([Buffer.from('DUMMY-NOT-A-REAL-MP4'), Buffer.alloc(DUMMY_LEN - 20, 0x61)]));

    r = await req(port, {path: '/api/patterns'});
    ok(JSON.parse(r.body)[0].videoAvailable === true, 'videoAvailable true after mp4 appears');

    r = await req(port, {path: '/previews/AskewPlanes.mp4'});
    ok(r.status === 200 && /video\/mp4/.test(r.headers['content-type']) && r.body.length === DUMMY_LEN, 'full GET mp4', r.status);

    r = await req(port, {path: '/previews/AskewPlanes.mp4', headers: {Range: 'bytes=0-99'}});
    ok(r.status === 206 && r.headers['content-range'] === `bytes 0-99/${DUMMY_LEN}` && r.body.length === 100, 'range 0-99 -> 206', JSON.stringify([r.status, r.headers['content-range']]));

    r = await req(port, {path: '/previews/AskewPlanes.mp4', headers: {Range: 'bytes=4990-'}});
    ok(r.status === 206 && r.headers['content-range'] === `bytes 4990-${DUMMY_LEN - 1}/${DUMMY_LEN}` && r.body.length === 10, 'open-ended range -> 206', r.headers['content-range']);

    r = await req(port, {path: '/previews/AskewPlanes.mp4', headers: {Range: 'bytes=-50'}});
    ok(r.status === 206 && r.headers['content-range'] === `bytes ${DUMMY_LEN - 50}-${DUMMY_LEN - 1}/${DUMMY_LEN}` && r.body.length === 50, 'suffix range -> 206', r.headers['content-range']);

    r = await req(port, {path: '/previews/AskewPlanes.mp4', headers: {Range: `bytes=${DUMMY_LEN}-`}});
    ok(r.status === 416 && r.headers['content-range'] === `bytes */${DUMMY_LEN}`, 'out-of-range -> 416', r.status);

    r = await req(port, {method: 'HEAD', path: '/previews/AskewPlanes.mp4'});
    ok(r.status === 200 && r.body.length === 0 && Number(r.headers['content-length']) === DUMMY_LEN, 'HEAD mp4 -> 200, no body', r.status);

    // ---- GET must never send OSC ------------------------------------------------
    const sendsBefore = mod.calls.length;
    await req(port); await req(port, {path: '/api/patterns'}); await req(port, {path: '/api/health'});
    await req(port, {path: '/previews/AskewPlanes.mp4'});
    await req(port, {path: '/api/select-pattern'}); // GET on POST-only route
    ok(mod.calls.length === sendsBefore, 'no send() from any GET/refresh');

    // ---- select-pattern happy path ----------------------------------------------
    r = await req(port, {method: 'POST', path: '/api/select-pattern',
        headers: {'Content-Type': 'application/json'}, body: JSON.stringify({id: 'AskewPlanes'})});
    ok(r.status === 200 && mod.calls.length === 1, 'POST valid -> 200 and one send()', `${r.status} sends=${mod.calls.length}`);
    const c = mod.calls[0];
    ok(c && c[0] === '127.0.0.1' && c[1] === oscPort && c[2] === '/GoPattern/AskewPlanes/',
       'send(host, port, "/GoPattern/AskewPlanes/") exact', JSON.stringify(c));

    r = await req(port, {method: 'POST', path: '/api/select-pattern',
        headers: {'Content-Type': 'application/json'}, body: JSON.stringify({id: 'AskewPlanes'})});
    ok(r.status === 200 && mod.calls.length === 2, 'repeated POST -> second send()', mod.calls.length);

    // ---- favorites (persisted server-side) ---------------------------------------
    const favPost = body => req(port, {method: 'POST', path: '/api/favorites', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(body)});
    r = await req(port, {path: '/api/favorites'});
    ok(r.status === 200 && JSON.parse(r.body).favorites.length === 0, 'GET /api/favorites empty initially');
    r = await favPost({favorites: ['AskewPlanes', 'AskewPlanes', 'nope']});
    ok(r.status === 200 && JSON.stringify(JSON.parse(r.body).favorites) === '["AskewPlanes"]', 'POST favorites dedupes and drops unknown ids', r.body.toString());
    ok(JSON.stringify(JSON.parse(fs.readFileSync(path.join(dir, 'favorites.json'), 'utf8'))) === '["AskewPlanes"]', 'favorites.json written');
    r = await favPost({favorites: 'x'});
    ok(r.status === 400, 'invalid favorites body -> 400', r.status);
    r = await req(port, {method: 'POST', path: '/api/favorites', headers: {'Content-Type': 'application/json', Origin: 'http://evil.example'}, body: '{"favorites":[]}'});
    ok(r.status === 403, 'cross-origin favorites POST -> 403', r.status);
    ok(mod.calls.length === 2, 'favorites traffic never calls send()', mod.calls.length);
    mod.api.stop();
    ok(await waitFor(() => portIsFree(port)), 'stop before favorites reload');
    mod.api.init();
    ok(await waitFor(async () => (await req(port, {path: '/api/health'})).status === 200), 'restart');
    r = await req(port, {path: '/api/favorites'});
    ok(JSON.stringify(JSON.parse(r.body).favorites) === '["AskewPlanes"]', 'favorites persist across restart');
    await favPost({favorites: []});

    // ---- categories ---------------------------------------------------------------
    r = await req(port, {path: '/api/categories'});
    ok(r.status === 200 && JSON.stringify(JSON.parse(r.body).categories) === '["Slow","Medium","Fast","Audio"]', 'GET /api/categories default list', r.body.toString());
    const catPost = body => req(port, {method: 'POST', path: '/api/categories', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(body)});
    r = await catPost({assignments: {AskewPlanes: ['Fast', 'Fast', 'Bogus', 'Audio'], nope: ['Slow']}});
    ok(r.status === 200 && JSON.stringify(JSON.parse(r.body).assignments) === '{"AskewPlanes":["Fast","Audio"]}', 'POST categories dedupes, drops unknown ids/categories', r.body.toString());
    ok(fs.existsSync(path.join(dir, 'categories.json')), 'categories.json written');
    r = await catPost({assignments: []});
    ok(r.status === 400, 'invalid categories body -> 400', r.status);
    ok(mod.calls.length === 2, 'categories traffic never calls send()', mod.calls.length);
    await catPost({assignments: {}});

    // ---- timelines -----------------------------------------------------------------
    const tlPost = body => req(port, {method: 'POST', path: '/api/timelines', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(body)});
    r = await req(port, {path: '/api/timelines'});
    ok(r.status === 200 && JSON.stringify(JSON.parse(r.body)) === '{"timelines":[]}', 'GET /api/timelines empty initially', r.body.toString());
    r = await tlPost({timelines: [
        {id: 't1', name: 'Show', loop: false, clips: [
            {id: 'c1', patternId: 'AskewPlanes', seconds: 5},
            {id: 'c2', patternId: 'nope', seconds: 5},
            {id: 'c3', patternId: 'AskewPlanes', seconds: 99999},
            {id: 'bad id', patternId: 'AskewPlanes', seconds: 5},
        ]},
        {id: 't1', name: 'dupe', clips: []},
        {id: 't2', name: 'x'.repeat(100)},
    ]});
    const tl1 = JSON.parse(r.body).timelines;
    ok(r.status === 200 && tl1.length === 2, 'POST timelines drops dupe id, keeps 2', r.body.toString());
    ok(JSON.stringify(tl1[0].clips) === '[{"id":"c1","patternId":"AskewPlanes","seconds":5},{"id":"c3","patternId":"AskewPlanes","seconds":3600}]', 'clips cleaned: unknown pattern/invalid id dropped, seconds clamped', JSON.stringify(tl1[0].clips));
    ok(tl1[0].loop === false, 't1.loop === false');
    ok(tl1[1].loop === true && tl1[1].name.length === 60 && Array.isArray(tl1[1].clips) && tl1[1].clips.length === 0, 't2 defaults: loop true, name sliced to 60, clips []');
    ok(JSON.parse(fs.readFileSync(path.join(dir, 'timelines.json'), 'utf8')).timelines.length === 2, 'timelines.json written');
    r = await tlPost({timelines: 'x'});
    ok(r.status === 400, 'invalid timelines body -> 400', r.status);
    r = await req(port, {method: 'POST', path: '/api/timelines', headers: {'Content-Type': 'application/json', Origin: 'http://evil.example'}, body: '{"timelines":[]}'});
    ok(r.status === 403, 'cross-origin timelines POST -> 403', r.status);
    const bigClips = [];
    for (let i = 0; i < 150; i++) bigClips.push({id: 'c' + i, patternId: 'AskewPlanes', seconds: 10});
    r = await tlPost({timelines: [{id: 'big', name: 'Big', clips: bigClips}]});
    ok(r.status === 200 && JSON.parse(r.body).timelines[0].clips.length === 150, 'body > 4096 but < 256 KB accepted (150 clips)', r.status);
    r = await req(port, {method: 'POST', path: '/api/timelines', headers: {'Content-Type': 'application/json', 'Content-Length': '300000'}});
    ok(r.status === 413, 'timelines body > 262144 Content-Length -> 413', r.status);
    mod.api.stop();
    ok(await waitFor(() => portIsFree(port)), 'stop before timelines reload');
    mod.api.init();
    ok(await waitFor(async () => (await req(port, {path: '/api/health'})).status === 200), 'restart for timelines');
    r = await req(port, {path: '/api/timelines'});
    ok(JSON.stringify(JSON.parse(r.body).timelines.map(t => t.id)) === '["big"]' && JSON.parse(r.body).timelines[0].clips.length === 150, 'timelines persist across restart', r.body.toString().slice(0, 120));
    ok(mod.calls.length === 2, 'timelines traffic never calls send()', mod.calls.length);
    r = await req(port);
    ok(r.body.toString().includes('id="timeline-bar"'), 'GET / includes timeline-bar');
    await tlPost({timelines: []});

    // ---- add pattern (POST /api/patterns) ---------------------------------------------
    const videoBytes = Buffer.concat([Buffer.from('DUMMY-NOT-A-REAL-MP4'), Buffer.alloc(2000, 0x62)]);
    const addPost = (query, body, headers = {}) => req(port, {method: 'POST', path: '/api/patterns' + query,
        headers: {'Content-Type': 'video/mp4', ...headers}, body});
    const sendsBeforeAdd = mod.calls.length;

    r = await addPost('?name=Test%20Pattern&ext=mp4', videoBytes);
    const added = JSON.parse(r.body);
    ok(r.status === 200 && added.ok && added.pattern && added.pattern.id === 'TestPattern',
       'add pattern -> 200, id derived from name', r.status + ' ' + r.body.toString().slice(0, 120));
    ok(added.pattern.osc && added.pattern.osc.address === '/GoPattern/TestPattern/' && added.pattern.osc.args.length === 0,
       'osc address derived from label, no args', JSON.stringify(added.pattern.osc));
    ok(added.pattern.video === '/previews/TestPattern.mp4' && added.pattern.videoAvailable === true,
       'video path uses derived id', added.pattern.video);
    ok(fs.readFileSync(path.join(previewDir, 'TestPattern.mp4')).equals(videoBytes), 'video bytes written to previews/');
    const onDisk = JSON.parse(fs.readFileSync(path.join(dir, 'patterns.json'), 'utf8'));
    ok(onDisk.length === 2 && onDisk[1].id === 'TestPattern' && onDisk[1].osc.address === '/GoPattern/TestPattern/',
       'patterns.json updated on disk', JSON.stringify(onDisk[1] && onDisk[1].osc));

    r = await req(port, {path: '/api/patterns'});
    const afterAdd = JSON.parse(r.body);
    ok(afterAdd.length === 2 && afterAdd[1].id === 'TestPattern' && afterAdd[1].videoAvailable === true,
       'new pattern appears in GET /api/patterns, video available', r.body.toString().slice(0, 160));
    ok(!('osc' in afterAdd[1]), 'no OSC info leaked for added pattern in GET /api/patterns');

    r = await req(port, {method: 'POST', path: '/api/select-pattern',
        headers: {'Content-Type': 'application/json'}, body: JSON.stringify({id: 'TestPattern'})});
    ok(r.status === 200 && mod.calls.length === sendsBeforeAdd + 1 && mod.calls[mod.calls.length - 1][2] === '/GoPattern/TestPattern/',
       'selecting the added pattern sends its derived address', r.status + ' ' + JSON.stringify(mod.calls[mod.calls.length - 1]));

    r = await addPost('?name=Test%20Pattern&ext=mp4', videoBytes);
    ok(r.status === 200 && JSON.parse(r.body).pattern.id === 'TestPattern-2', 'duplicate name -> suffixed id', r.body.toString().slice(0, 120));

    r = await addPost('?name=%21%21%21&ext=mp4', videoBytes);
    ok(r.status === 400 && JSON.parse(r.body).error === 'invalid_name', 'punctuation-only name -> 400 invalid_name', r.status);
    r = await addPost('?name=&ext=mp4', videoBytes);
    ok(r.status === 400 && JSON.parse(r.body).error === 'invalid_name', 'empty name -> 400 invalid_name', r.status);
    r = await addPost('?name=Good&ext=exe', videoBytes);
    ok(r.status === 400 && JSON.parse(r.body).error === 'invalid_ext', 'bad extension -> 400 invalid_ext', r.status);
    r = await addPost('?name=Cross&ext=mp4', videoBytes, {Origin: 'http://evil.example'});
    ok(r.status === 403, 'cross-origin add -> 403', r.status);

    ok(!fs.existsSync(path.join(previewDir, 'Cross.mp4')) && !fs.readdirSync(previewDir).some(f => f.includes('.tmp-')),
       'rejected uploads leave no files behind');
    ok(mod.calls.length === sendsBeforeAdd + 1, 'add/reject traffic never calls send()', mod.calls.length);

    // ---- add without a video, then upload one later -----------------------------------
    r = await addPost('?name=NoVid');
    const novid = JSON.parse(r.body);
    ok(r.status === 200 && novid.pattern.id === 'NoVid' && novid.pattern.videoAvailable === false,
       'empty body -> videoless pattern created', r.status + ' ' + r.body.toString().slice(0, 140));
    ok(novid.pattern.video === '/previews/NoVid.mp4', 'videoless pattern still gets the conventional video path', novid.pattern.video);
    ok(!fs.existsSync(path.join(previewDir, 'NoVid.mp4')), 'no empty video file written for videoless pattern');
    r = await req(port, {path: '/api/patterns'});
    ok(JSON.parse(r.body).find(p => p.id === 'NoVid').videoAvailable === false, 'videoless pattern lists as unavailable');

    const vidPost = (query, body, headers = {}) => req(port, {method: 'POST', path: query,
        headers: {'Content-Type': 'video/mp4', ...headers}, body});
    r = await vidPost('/api/patterns/NoVid/video?ext=mp4', videoBytes);
    ok(r.status === 200 && JSON.parse(r.body).pattern.videoAvailable === true, 'video upload for existing pattern -> 200', r.status + ' ' + r.body.toString().slice(0, 140));
    ok(fs.readFileSync(path.join(previewDir, 'NoVid.mp4')).equals(videoBytes), 'uploaded video bytes written');
    const onDisk2 = JSON.parse(fs.readFileSync(path.join(dir, 'patterns.json'), 'utf8'));
    ok(onDisk2.find(p => p.id === 'NoVid') && !('thumb' in onDisk2.find(p => p.id === 'NoVid')), 'patterns.json video entry has no thumb', '');
    r = await req(port, {path: '/api/patterns'});
    ok(JSON.parse(r.body).find(p => p.id === 'NoVid').videoAvailable === true, 'pattern lists as available after upload');

    r = await vidPost('/api/patterns/NoVid/video?ext=webm', videoBytes);
    ok(r.status === 200 && JSON.parse(r.body).pattern.video === '/previews/NoVid.webm', 'replace with different ext updates path', r.body.toString().slice(0, 140));
    ok(fs.existsSync(path.join(previewDir, 'NoVid.webm')) && !fs.existsSync(path.join(previewDir, 'NoVid.mp4')),
       'replace removes the old video file');

    r = await vidPost('/api/patterns/NoVid/video?ext=mp4', Buffer.alloc(0));
    ok(r.status === 400 && JSON.parse(r.body).error === 'empty_video', 'empty body on video upload -> 400', r.status);
    r = await vidPost('/api/patterns/NoVid/video?ext=exe', videoBytes);
    ok(r.status === 400 && JSON.parse(r.body).error === 'invalid_ext', 'bad ext on video upload -> 400', r.status);
    r = await vidPost('/api/patterns/NoSuchPattern/video?ext=mp4', videoBytes);
    ok(r.status === 404 && JSON.parse(r.body).error === 'unknown_pattern', 'video upload for unknown id -> 404', r.status);
    r = await vidPost('/api/patterns/NoVid/video?ext=mp4', videoBytes, {Origin: 'http://evil.example'});
    ok(r.status === 403, 'cross-origin video upload -> 403', r.status);
    r = await req(port, {method: 'GET', path: '/api/patterns/NoVid/video'});
    ok(r.status === 405 || r.status === 404, 'GET on video route rejected', r.status);

    // thumb is dropped on replace so tiles don't show the stale old video
    fs.writeFileSync(path.join(dir, 'patterns.json'), JSON.stringify([
        {id: 'ThumbPat', name: 'Thumb Pat', video: '/previews/ThumbPat.mp4', thumb: '/previews/thumbs/ThumbPat.mp4',
         osc: {address: '/GoPattern/ThumbPat/', args: []}},
    ].concat(JSON.parse(fs.readFileSync(path.join(dir, 'patterns.json'), 'utf8')).filter(p => p.id !== 'ThumbPat')), null, 2));
    mod.api.reload();
    ok(await waitFor(async () => (await req(port, {path: '/api/health'})).status === 200), 'reload with thumb pattern');
    r = await vidPost('/api/patterns/ThumbPat/video?ext=mp4', videoBytes);
    const thumbEntry = JSON.parse(fs.readFileSync(path.join(dir, 'patterns.json'), 'utf8')).find(p => p.id === 'ThumbPat');
    ok(r.status === 200 && !('thumb' in thumbEntry), 'replacing video drops the stale thumb field', JSON.stringify(thumbEntry));


    // added patterns survive a restart (they must pass loadConfig validation)
    mod.api.stop();
    ok(await waitFor(() => portIsFree(port)), 'stop before add-pattern reload');
    mod.api.init();
    ok(await waitFor(async () => (await req(port, {path: '/api/health'})).status === 200), 'restart after add');
    r = await req(port, {path: '/api/patterns'});
    const reloadedIds = JSON.parse(r.body).map(p => p.id);
    ok(reloadedIds.includes('TestPattern') && reloadedIds.includes('TestPattern-2'),
       'added patterns persist across restart', JSON.stringify(reloadedIds));

    // restore the canonical single-pattern file for the downstream sections
    fs.writeFileSync(path.join(dir, 'patterns.json'), JSON.stringify([{
        id: 'AskewPlanes', name: 'Askew Planes', video: '/previews/AskewPlanes.mp4',
        osc: {address: '/GoPattern/AskewPlanes/', args: []},
    }]));
    mod.api.reload();
    ok(await waitFor(async () => (await req(port, {path: '/api/health'})).status === 200), 'reload back to canonical patterns');

    // ---- error paths --------------------------------------------------------------
    r = await req(port, {method: 'POST', path: '/api/select-pattern',
        headers: {'Content-Type': 'application/json'}, body: JSON.stringify({id: 'nope'})});
    ok(r.status === 404 && JSON.parse(r.body).error === 'unknown_pattern', 'unknown id -> 404', r.status);

    r = await req(port, {method: 'POST', path: '/api/select-pattern',
        headers: {'Content-Type': 'application/json'}, body: '{not json'});
    ok(r.status === 400, 'malformed JSON -> 400', r.status);

    r = await req(port, {method: 'POST', path: '/api/select-pattern',
        headers: {'Content-Type': 'application/json', 'Content-Length': String(MAX_BODY + 100)}});
    ok(r.status === 413, 'oversized Content-Length -> 413', r.status);

    r = await req(port, {method: 'POST', path: '/api/select-pattern',
        headers: {'Content-Type': 'application/json'}, body: Buffer.alloc(MAX_BODY + 1, 0x78)});
    ok(r.status === 413, 'oversized streamed body -> 413', r.status);

    r = await req(port, {method: 'PUT', path: '/api/select-pattern',
        headers: {'Content-Type': 'application/json'}, body: '{}'});
    ok(r.status === 405 && r.headers.allow === 'POST', 'wrong method -> 405', r.status);

    r = await req(port, {method: 'POST', path: '/api/select-pattern',
        headers: {'Content-Type': 'text/plain'}, body: 'id=AskewPlanes'});
    ok(r.status === 415, 'wrong content-type -> 415', r.status);

    r = await req(port, {method: 'POST', path: '/api/select-pattern',
        headers: {'Content-Type': 'application/json', Origin: 'http://evil.example.com'},
        body: JSON.stringify({id: 'AskewPlanes'})});
    ok(r.status === 403, 'cross-origin Origin -> 403', r.status);

    r = await req(port, {path: '/api/patterns', headers: {Host: 'evil.example.com'}});
    ok(r.status === 403, 'bad Host header -> 403', r.status);

    r = await req(port, {path: '/api/patterns', headers: {Host: `127.0.0.1:${port + 1}`}});
    ok(r.status === 403, 'Host with wrong port -> 403', r.status);

    ok(mod.calls.length === sendsBeforeAdd + 1, 'no send() from any error path', mod.calls.length);

    // ---- typed args pass through ----------------------------------------------------
    fs.writeFileSync(path.join(dir, 'patterns.json'), JSON.stringify([{
        id: 'AskewPlanes', name: 'Askew Planes', video: '/previews/AskewPlanes.mp4',
        osc: {address: '/GoPattern/AskewPlanes/', args: [
            {type: 'i', value: 1}, {type: 'f', value: 0.5}, {type: 's', value: 'hi'}, {type: 'T'},
        ]},
    }]));
    mod.calls.length = 0;
    mod.api.reload();
    ok(await waitFor(async () => (await req(port, {path: '/api/health'})).status === 200), 'reload() restarts server');
    r = await req(port, {method: 'POST', path: '/api/select-pattern',
        headers: {'Content-Type': 'application/json'}, body: JSON.stringify({id: 'AskewPlanes'})});
    const tc = mod.calls[0];
    ok(r.status === 200 && mod.calls.length === 1, 'typed-args POST -> one send()', `${r.status}`);
    ok(tc && tc[2] === '/GoPattern/AskewPlanes/' && tc.length === 7 &&
       tc[3].type === 'i' && tc[3].value === 1 &&
       tc[4].type === 'f' && tc[4].value === 0.5 &&
       tc[5].type === 's' && tc[5].value === 'hi' &&
       tc[6].type === 'T' && !('value' in tc[6]),
       'typed args i/f/s/T pass through with types intact', JSON.stringify(tc));

    // ---- bad typed arg rejects the whole pattern at load -------------------------------
    fs.writeFileSync(path.join(dir, 'patterns.json'), JSON.stringify([
        {id: 'AskewPlanes', name: 'Askew Planes', video: '/previews/AskewPlanes.mp4',
         osc: {address: '/GoPattern/AskewPlanes/', args: [{type: 'i', value: 1.5}]}},
        {id: 'good', name: 'Good', video: '/previews/x.mp4', osc: {address: '/g/', args: []}},
    ]));
    mod.api.reload();
    await waitFor(async () => (await req(port, {path: '/api/health'})).status === 200);
    r = await req(port, {path: '/api/patterns'});
    const ids = JSON.parse(r.body).map(p => p.id);
    ok(ids.length === 1 && ids[0] === 'good', 'bad typed arg pattern rejected at load', JSON.stringify(ids));

    // restore valid patterns for lifecycle tests
    fs.writeFileSync(path.join(dir, 'patterns.json'), JSON.stringify([{
        id: 'AskewPlanes', name: 'Askew Planes', video: '/previews/AskewPlanes.mp4',
        osc: {address: '/GoPattern/AskewPlanes/', args: []},
    }]));

    // ---- unconfigured OSC destination -------------------------------------------------
    const port2 = await freePort();
    const dir2 = copyProject({config: {http: {host: '127.0.0.1', port: port2}, osc: {host: '', port: null}}});
    const mod2 = loadModule(dir2);
    mod2.api.init();
    ok(await waitFor(async () => (await req(port2, {path: '/api/health'})).status === 200), 'unconfigured server still starts');
    r = await req(port2, {method: 'POST', path: '/api/select-pattern',
        headers: {'Content-Type': 'application/json'}, body: JSON.stringify({id: 'AskewPlanes'})});
    ok(r.status === 503 && JSON.parse(r.body).error === 'osc_not_configured' && mod2.calls.length === 0,
       'unconfigured destination -> 503 osc_not_configured, zero sends', r.status);
    mod2.api.stop();
    ok(await waitFor(() => portIsFree(port2)), 'unconfigured server port freed after stop()');

    // ---- lifecycle: stop/init cycles --------------------------------------------------
    let cyclesOk = true;
    for (let i = 0; i < 5; i++) {
        mod.api.stop();
        if (!await waitFor(() => portIsFree(port))) { cyclesOk = false; break; }
        mod.api.init();
        if (!await waitFor(async () => (await req(port, {path: '/api/health'})).status === 200)) { cyclesOk = false; break; }
    }
    ok(cyclesOk, 'stop() then init() x5 leaves port free and rebinds');

    mod.api.unload();
    ok(await waitFor(() => portIsFree(port)), 'unload() frees port');
    mod.api.init();
    ok(await waitFor(async () => (await req(port, {path: '/api/health'})).status === 200), 'init() after unload() works');

    // ---- EADDRINUSE: occupied port logs error without throwing -------------------------
    const port3 = await freePort();
    const blocker = net.createServer().listen(port3, '127.0.0.1');
    await new Promise(r => blocker.once('listening', r));
    const dir3 = copyProject({config: {http: {host: '127.0.0.1', port: port3}}});
    const mod3 = loadModule(dir3);
    let threw = false;
    try { mod3.api.init(); } catch (e) { threw = true; }
    await new Promise(r => setTimeout(r, 300));
    ok(!threw && mod3.errors.some(e => /EADDRINUSE|already in use/i.test(e)),
       'EADDRINUSE logs error without throwing', JSON.stringify(mod3.errors));
    blocker.close();
    mod3.api.unload();

    // ---- pixlite devices -------------------------------------------------------------
    console.log('pixlite:');
    const mockPort = await freePort();
    const mock = await mockPixlite(mockPort);
    const port4 = await freePort();
    const dir4 = copyProject({config: {http: {host: '127.0.0.1', port: port4}, osc: {host: '127.0.0.1', port: oscPort}}});
    const mod4 = loadModule(dir4, {__patternBrowser: {server: null, sockets: new Set(), pixTestPort: mockPort}});
    mod4.api.init();
    ok(await waitFor(async () => (await req(port4, {path: '/api/health'})).status === 200), 'pixlite-test server starts');

    const sameOrigin = {Origin: `http://127.0.0.1:${port4}`};
    const jpost = (p, body, headers = {}) => req(port4, {method: 'POST', path: p,
        headers: {'Content-Type': 'application/json', ...sameOrigin, ...headers}, body: JSON.stringify(body)});

    r = await req(port4, {path: '/api/pixlite/devices'});
    ok(r.status === 200 && JSON.parse(r.body).devices.length === 0, 'device list empty initially', r.status);

    r = await jpost('/api/pixlite/devices', {ip: 'http://evil'});
    ok(r.status === 400 && JSON.parse(r.body).error === 'invalid_ip', 'URL-ish ip rejected', r.status);
    r = await jpost('/api/pixlite/devices', {ip: '10.0.0.1:99'});
    ok(r.status === 400, 'ip with port rejected', r.status);
    r = await req(port4, {method: 'POST', path: '/api/pixlite/devices',
        headers: {'Content-Type': 'application/json', Origin: 'http://evil.example'}, body: JSON.stringify({ip: '127.0.0.1'})});
    ok(r.status === 403 && JSON.parse(r.body).error === 'forbidden_origin', 'cross-origin add rejected', r.status);

    r = await jpost('/api/pixlite/devices', {ip: '127.0.0.1'});
    ok(r.status === 200 && JSON.parse(r.body).ok, 'connect to mock device succeeds', `${r.status} ${r.body.toString().slice(0, 160)}`);
    const devSummary = JSON.parse(r.body).device;
    ok(devSummary.nickname === 'TestPix' && devSummary.model === 'PixLite E16-S Mk3' && devSummary.connected === true,
       'summary carries nickname/model/connected', JSON.stringify(devSummary));

    r = await jpost('/api/pixlite/devices', {ip: '127.0.0.1'});
    ok(r.status === 409 && JSON.parse(r.body).error === 'duplicate', 'duplicate ip rejected', r.status);

    r = await jpost('/api/pixlite/devices', {ip: '127.0.0.2'});
    ok(r.status === 502 && JSON.parse(r.body).error === 'connect_failed', 'unreachable device -> 502', r.status);
    ok(!/auth=/.test(r.body.toString()), 'error does not leak credential');

    // polling fills in statistics + status within a few hundred ms against the local mock
    ok(await waitFor(async () => {
        const s = await req(port4, {path: '/api/pixlite/devices/127.0.0.1/status'});
        if (s.status !== 200) return false;
        const d = JSON.parse(s.body);
        return d.connected && d.statistics && d.status;
    }), 'poller populates statistics+status');

    r = await req(port4, {path: '/api/pixlite/devices/127.0.0.1/status'});
    const composite = JSON.parse(r.body);
    ok(composite.statistics.dev.temp.current === 42.5, 'temp passes through', JSON.stringify(composite.statistics.dev));
    ok(Array.isArray(composite.statistics.dev.bankVolt) && composite.statistics.dev.bankVolt[0] === 12050, 'bank voltages pass through in mV');
    ok(composite.statistics.pixPwrOuts.current[0] === 1250 && composite.statistics.pixPwrOuts.fuseGood[0] === true, 'port power stats pass through');
    ok(composite.status.mode === 'live', 'mode passes through');
    ok(composite.constant.dev.macAddr === 'AA:BB:CC:DD:EE:FF', 'constants pass through');
    ok(!('auth' in composite), 'composite never exposes credential');

    // saved file holds the hash, never the password
    const saved = JSON.parse(fs.readFileSync(path.join(dir4, 'pixlite.json'), 'utf8'));
    const crypto2 = require('crypto');
    ok(saved.devices.length === 1 && saved.devices[0].ip === '127.0.0.1', 'pixlite.json persists device');
    ok(saved.devices[0].auth === crypto2.createHash('sha256').update('').digest('base64url'), 'pixlite.json stores password hash not password');

    // device list GET after connect
    r = await req(port4, {path: '/api/pixlite/devices'});
    const devs = JSON.parse(r.body).devices;
    ok(devs.length === 1 && devs[0].connected === true && typeof devs[0].error !== 'string', 'list reflects connected device');

    // auth failure path: mock demands password "secret", we connect with none
    const mockPort2 = await freePort();
    const mock2 = await mockPixlite(mockPort2, {password: 'secret'});
    const dir5 = copyProject({config: {http: {host: '127.0.0.1', port: await freePort()}}});
    const port5 = JSON.parse(fs.readFileSync(path.join(dir5, 'config.json'), 'utf8')).http.port;
    const mod5 = loadModule(dir5, {__patternBrowser: {server: null, sockets: new Set(), pixTestPort: mockPort2}});
    mod5.api.init();
    ok(await waitFor(async () => (await req(port5, {path: '/api/health'})).status === 200), 'auth-test server starts');
    r = await req(port5, {method: 'POST', path: '/api/pixlite/devices',
        headers: {'Content-Type': 'application/json', Origin: `http://127.0.0.1:${port5}`}, body: JSON.stringify({ip: '127.0.0.1'})});
    ok(r.status === 502 && /authentication failed/i.test(JSON.parse(r.body).message), 'wrong password -> auth failure message', r.body.toString().slice(0, 160));
    r = await req(port5, {method: 'POST', path: '/api/pixlite/devices',
        headers: {'Content-Type': 'application/json', Origin: `http://127.0.0.1:${port5}`}, body: JSON.stringify({ip: '127.0.0.1', password: 'secret'})});
    ok(r.status === 200 && JSON.parse(r.body).ok, 'correct password connects', `${r.status} ${r.body.toString().slice(0, 120)}`);
    const saved5 = JSON.parse(fs.readFileSync(path.join(dir5, 'pixlite.json'), 'utf8'));
    ok(!/secret/.test(JSON.stringify(saved5)), 'password never persisted in plaintext');

    // DELETE removes the device and stops polling it
    r = await req(port4, {method: 'DELETE', path: '/api/pixlite/devices/127.0.0.1', headers: sameOrigin});
    ok(r.status === 200 && JSON.parse(r.body).ok, 'DELETE removes device', r.status);
    r = await req(port4, {path: '/api/pixlite/devices'});
    ok(JSON.parse(r.body).devices.length === 0, 'device list empty after delete');
    r = await req(port4, {path: '/api/pixlite/devices/127.0.0.1/status'});
    ok(r.status === 404, 'status 404 after delete', r.status);
    r = await req(port4, {method: 'DELETE', path: '/api/pixlite/devices/127.0.0.1',
        headers: {Origin: 'http://evil.example'}});
    ok(r.status === 403 || r.status === 404, 'cross-origin delete rejected');
    ok(!fs.existsSync(path.join(dir4, 'pixlite.json')) || JSON.parse(fs.readFileSync(path.join(dir4, 'pixlite.json'), 'utf8')).devices.length === 0,
       'pixlite.json updated after delete');

    // unknown/unsupported firmware answer: /ver without api v1.9 range
    const unsupportedPort = await freePort();
    const unsupported = http.createServer((q, s) => {
        s.setHeader('Content-Type', 'application/json');
        s.end(JSON.stringify({prodName: 'PixLite E16-S Mk3', apiVer: [{maj: 'v1', min: [1, 8]}]}));
    });
    await new Promise(res2 => unsupported.listen(unsupportedPort, '127.0.0.1', res2));
    const dir6 = copyProject({config: {http: {host: '127.0.0.1', port: await freePort()}}});
    const port6 = JSON.parse(fs.readFileSync(path.join(dir6, 'config.json'), 'utf8')).http.port;
    const mod6 = loadModule(dir6, {__patternBrowser: {server: null, sockets: new Set(), pixTestPort: unsupportedPort}});
    mod6.api.init();
    await waitFor(async () => (await req(port6, {path: '/api/health'})).status === 200);
    r = await req(port6, {method: 'POST', path: '/api/pixlite/devices',
        headers: {'Content-Type': 'application/json', Origin: `http://127.0.0.1:${port6}`}, body: JSON.stringify({ip: '127.0.0.1'})});
    ok(r.status === 502 && /firmware/i.test(JSON.parse(r.body).message), 'unsupported firmware rejected with firmware message', r.body.toString().slice(0, 160));

    mod4.api.unload();
    mod5.api.unload();
    mod6.api.unload();
    mock.server.close();
    mock2.server.close();
    unsupported.close();
    ok(await waitFor(() => portIsFree(port4)), 'pixlite-test port freed after unload()');

    // final shutdown
    mod.api.stop();
    ok(await waitFor(() => portIsFree(port)), 'final stop() frees port');

    console.log(`\n${passed} passed, ${failed} failed`);
    process.exit(failed ? 1 : 0);
}

main().catch(e => { console.error('TEST CRASH:', e); process.exit(1); });
