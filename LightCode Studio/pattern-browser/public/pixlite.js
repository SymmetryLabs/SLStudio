// PixLite Mk3 status page — live data from real controllers, proxied and cached
// by the pattern-browser server (/api/pixlite/devices/...).
'use strict';

const POLL_MS = 2000;
const PORT_MAX_MA = 6000;    // current-bar full scale
const PORT_WARN_MA = 5000;   // high-current alert threshold
const TEMP_WARN_C = 70;      // conservative alert thresholds — the API exposes no device limits
const TEMP_CRIT_C = 85;

// ---- tiny helpers ---------------------------------------------------------------
function el(tag, cls, text) {
  const e = document.createElement(tag);
  if (cls) e.className = cls;
  if (text != null) e.textContent = text;
  return e;
}
const $ = id => document.getElementById(id);
const clamp = (v, lo, hi) => Math.min(hi, Math.max(lo, v));
const nf = n => n.toLocaleString('en-US');
const now = () => new Date().toTimeString().slice(0, 8);
// Defensive object access for device-controlled payloads.
const obj = v => (v !== null && typeof v === 'object' && !Array.isArray(v) ? v : {});
const arr = v => (Array.isArray(v) ? v : []);
const num = v => (typeof v === 'number' && Number.isFinite(v) ? v : null);
const str = v => (typeof v === 'string' ? v : '');
function at(value, path) {
  return path.split('.').reduce((cur, key) => obj(cur)[key], value);
}
async function api(path, options) {
  const r = await fetch(path, options);
  let data = null;
  try { data = await r.json(); } catch (e) {}
  return { status: r.status, data };
}

const ICONS = {
  error: '<svg viewBox="0 0 16 16" class="ic"><circle cx="8" cy="8" r="6.4" fill="none" stroke="currentColor" stroke-width="1.5"/><path d="M8 4.6v4" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/><circle cx="8" cy="11" r="0.95" fill="currentColor"/></svg>',
  warning: '<svg viewBox="0 0 16 16" class="ic"><path d="M8 1.6 14.8 13.5H1.2Z" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linejoin="round"/><path d="M8 6v3.4" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/><circle cx="8" cy="11.4" r="0.9" fill="currentColor"/></svg>',
};

function toastMsg(msg) {
  const t = $('toast');
  t.textContent = msg;
  t.hidden = false;
  requestAnimationFrame(() => t.classList.add('show'));
  clearTimeout(toastMsg.timer);
  toastMsg.timer = setTimeout(() => {
    t.classList.remove('show');
    setTimeout(() => { t.hidden = true; }, 300);
  }, 3200);
}

// ---- device list + connection -----------------------------------------------------
let devices = [];            // server summaries
let selectedIp = localStorage.getItem('px.selected') || null;
let status = null;           // composite status of the selected device
let pollTimer = null;

function chipLabel(d) {
  return (d.nickname || d.model || '') + '' ;
}

function renderChips() {
  const wrap = $('dev-chips');
  wrap.textContent = '';
  for (const d of devices) {
    const chip = el('button', 'dev-chip' + (d.ip === selectedIp ? ' sel' : ''), null);
    chip.type = 'button';
    chip.setAttribute('role', 'tab');
    chip.setAttribute('aria-selected', String(d.ip === selectedIp));
    const dot = el('span', 'chip-dot ' + (d.connected ? 'ok' : d.authFailed ? 'warn' : 'err'));
    const label = el('span', 'chip-name', d.nickname || d.ip);
    const sub = el('span', 'chip-ip', d.nickname ? d.ip : (d.model || ''));
    chip.append(dot, label, sub);
    chip.title = d.connected ? `${d.ip} — connected` : `${d.ip} — ${d.error || 'unreachable'}`;
    chip.addEventListener('click', () => selectDevice(d.ip));
    wrap.append(chip);
  }
}

function updateEmptyState() {
  const none = devices.length === 0;
  $('empty').hidden = !none;
  $('page').hidden = none || !selectedIp;
  $('health-pill').hidden = none;
  if (none) $('connect-bar').hidden = false;
}

async function loadDevices() {
  const { status: st, data } = await api('/api/pixlite/devices');
  if (st !== 200 || !data) return;
  devices = arr(data.devices);
  if (!devices.length) {
    selectedIp = null;
  } else if (!devices.some(d => d.ip === selectedIp)) {
    selectedIp = devices[0].ip;
  }
  localStorage.setItem('px.selected', selectedIp || '');
  renderChips();
  updateEmptyState();
}

function selectDevice(ip) {
  if (ip !== selectedIp) {
    selectedIp = ip;
    localStorage.setItem('px.selected', ip);
    status = null;
    renderChips();
    updateEmptyState();
  }
  // Always (re)start polling: when the first device is added, loadDevices() may already have
  // auto-selected it, yet the startup poll loop exited early with nothing to poll.
  pollStatus();
}

// ---- connect form -------------------------------------------------------------------
function connectToggle(show) {
  const bar = $('connect-bar');
  bar.hidden = show === undefined ? !bar.hidden : !show;
  if (!bar.hidden) $('conn-ip').focus();
}
$('connect-toggle').addEventListener('click', () => connectToggle());
$('empty-connect').addEventListener('click', () => connectToggle(true));

async function connectDevice() {
  const ip = $('conn-ip').value.trim();
  const password = $('conn-pass').value;
  const msg = $('conn-msg');
  if (!ip) { msg.textContent = 'Enter an IP address'; msg.className = 'err'; return; }
  $('conn-go').disabled = true;
  msg.textContent = 'Connecting…';
  msg.className = '';
  try {
    const { status: st, data } = await api('/api/pixlite/devices', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ ip, ...(password ? { password } : {}) }),
    });
    if (st === 200 && data && data.ok) {
      msg.textContent = '';
      $('conn-ip').value = '';
      $('conn-pass').value = '';
      connectToggle(false);
      await loadDevices();
      selectDevice(data.device.ip);
      toastMsg(`Connected to ${data.device.nickname || data.device.ip}`);
    } else {
      msg.textContent = (data && data.message) || `Connection failed (${st})`;
      msg.className = 'err';
    }
  } catch (e) {
    msg.textContent = 'Request failed — is the gallery server running?';
    msg.className = 'err';
  }
  $('conn-go').disabled = false;
}
$('conn-go').addEventListener('click', connectDevice);
$('conn-ip').addEventListener('keydown', e => { if (e.key === 'Enter') connectDevice(); });
$('conn-pass').addEventListener('keydown', e => { if (e.key === 'Enter') connectDevice(); });

$('remove-btn').addEventListener('click', async () => {
  const d = devices.find(x => x.ip === selectedIp);
  if (!d) return;
  if (!confirm(`Remove ${d.nickname || d.ip} from the monitor list?`)) return;
  const { status: st } = await api('/api/pixlite/devices/' + encodeURIComponent(d.ip), { method: 'DELETE' });
  if (st === 200) {
    selectedIp = null;
    status = null;
    await loadDevices();
    pollStatus();
  } else {
    toastMsg('Could not remove the device');
  }
});

// ---- rendering ----------------------------------------------------------------------
const SVG_NS = 'http://www.w3.org/2000/svg';
function svgEl(tag, attrs) {
  const e = document.createElementNS(SVG_NS, tag);
  for (const k in attrs) e.setAttribute(k, attrs[k]);
  return e;
}
function kvRow(k, vText) {
  const row = el('div', 'kv');
  row.append(el('span', 'k', k), el('span', 'v num', vText));
  return row;
}
function infoRow(k, vText) {
  const row = el('div', 'info-row');
  row.append(el('dt', null, k), el('dd', 'num', vText));
  return row;
}

// Card structure is rebuilt only when the hardware shape changes; values paint in place.
const dyn = { banks: [], ports: [] };
let shapeSig = null;
let alertSig = null;

function tempCard() {
  const c = el('div', 'card');
  c.append(el('div', 'card-title sec-title', 'Temperature'));
  const r = 54, C = 2 * Math.PI * r, ARC = 0.75;
  const svg = svgEl('svg', { viewBox: '0 0 140 140', class: 'gauge' });
  svg.append(
    svgEl('circle', { class: 'gauge-track', cx: 70, cy: 70, r, fill: 'none',
      'stroke-width': 10, 'stroke-linecap': 'round',
      'stroke-dasharray': `${ARC * C} ${C}`, transform: 'rotate(135 70 70)' }),
    svgEl('circle', { class: 'gauge-val t-ok', cx: 70, cy: 70, r, fill: 'none',
      'stroke-width': 10, 'stroke-linecap': 'round',
      'stroke-dasharray': `0 ${C}`, transform: 'rotate(135 70 70)' }),
    svgEl('text', { class: 'gauge-num', x: 70, y: 74 }),
    svgEl('text', { class: 'gauge-unit', x: 70, y: 94 }),
  );
  const texts = svg.querySelectorAll('text');
  dyn.gauge = { arc: svg.querySelector('.gauge-val'), num: texts[0], unit: texts[1], C, ARC };
  c.append(svg);
  dyn.tempSub = el('div', 'gauge-sub num');
  c.append(dyn.tempSub);
  dyn.cpuRow = kvRow('CPU', '—');
  c.append(dyn.cpuRow);
  return c;
}

function supplyCard(bankCount) {
  const c = el('div', 'card');
  c.append(el('div', 'card-title sec-title', 'Supply'));
  dyn.banks = [];
  if (!bankCount) {
    c.append(el('div', 'card-sub', 'No bank voltage monitoring on this model'));
    return c;
  }
  for (let i = 0; i < bankCount; i++) {
    const row = el('div', 'bank');
    const head = el('div', 'bank-head');
    const volt = el('span', 'bank-volt num', '—');
    head.append(el('span', 'bank-name', `Bank ${'ABCDEFGH'[i] || i + 1}`), volt);
    const bar = el('div', 'bar');
    const fill = el('div', 'bar-fill');
    bar.append(fill);
    row.append(head, bar);
    c.append(row);
    dyn.banks[i] = { volt, fill };
  }
  return c;
}

function currentCard() {
  const c = el('div', 'card');
  c.append(el('div', 'card-title sec-title', 'Total Current'));
  dyn.totalA = el('div', 'big num');
  dyn.totalA.append(document.createTextNode('—'), el('span', 'unit', ' A'));
  c.append(dyn.totalA);
  dyn.totalSub = el('div', 'card-sub');
  c.append(dyn.totalSub);
  return c;
}

function dataCard() {
  const c = el('div', 'card');
  c.append(el('div', 'card-title sec-title', 'Pixel Data'));
  dyn.fpsIn = kvRow('Input frame rate', '—');
  dyn.fpsOut = kvRow('Output frame rate', '—');
  dyn.overruns = kvRow('Overruns', '—');
  dyn.dropped = kvRow('Dropped frames', '—');
  c.append(dyn.fpsIn, dyn.fpsOut, dyn.overruns, dyn.dropped);
  dyn.diagSub = el('div', 'card-sub');
  c.append(dyn.diagSub);
  return c;
}

function modeCard() {
  const c = el('div', 'card');
  c.append(el('div', 'card-title sec-title', 'Mode'));
  dyn.modeBig = el('div', 'big num', '—');
  dyn.modeBig.style.fontSize = '24px';
  dyn.modeBig.style.textTransform = 'capitalize';
  c.append(dyn.modeBig);
  const brightHead = el('div', 'kv');
  dyn.brightVal = el('span', 'v num', '—');
  brightHead.append(el('span', 'k', 'Brightness'), dyn.brightVal);
  const bar = el('div', 'bar');
  dyn.brightFill = el('div', 'bar-fill');
  bar.append(dyn.brightFill);
  dyn.modeSub = el('div', 'card-sub');
  c.append(brightHead, bar, dyn.modeSub);
  return c;
}

function portTile(i) {
  const t = el('div', 'port');
  const head = el('div', 'port-head');
  head.append(el('span', 'port-num', `OUT ${String(i + 1).padStart(2, '0')}`));
  const fuse = el('span', 'fuse');
  head.append(fuse);
  const bar = el('div', 'bar');
  const fill = el('div', 'bar-fill');
  bar.append(fill);
  const amps = el('div', 'port-amps num');
  amps.append(document.createTextNode('—'), el('span', 'unit', ' mA'));
  const meta1 = el('div', 'port-meta num', '');
  const meta2 = el('div', 'port-meta', '');
  t.append(head, bar, amps, meta1, meta2);
  dyn.ports[i] = { tile: t, fuse, fill, amps: amps.firstChild, meta1, meta2 };
  return t;
}

function buildShape() {
  // Hardware shape signature: bank count, port count, voltage support — rebuild cards only when it changes.
  const constant = obj(status && status.constant);
  const dev = obj(constant.dev);
  const stats = obj(status && status.statistics);
  const bankCount = arr(at(stats, 'dev.bankVolt')).length || (num(dev.pwrBanksIn) || 0);
  const portCount = num(dev.pixPorts) || arr(at(stats, 'pixPwrOuts.current')).length;
  const sig = `${bankCount}:${portCount}:${dev.pwrOut}:${dev.pwrPixVolts}`;
  if (sig === shapeSig) return;
  shapeSig = sig;
  dyn.ports = [];
  const cards = $('cards');
  cards.textContent = '';
  cards.append(tempCard(), supplyCard(bankCount), currentCard(), dataCard(), modeCard());
  const grid = $('ports');
  grid.textContent = '';
  for (let i = 0; i < portCount; i++) grid.append(portTile(i));
  if (!portCount) {
    grid.append(el('div', 'card-sub', dev.pwrOut === false
      ? 'This model does not expose per-output power statistics'
      : 'No output statistics reported yet'));
  }
}

function paint() {
  if (!status) return;
  const stats = obj(status.statistics);
  const stat = obj(status.status);
  const dev = obj(obj(status.constant).dev);

  // temperature
  const temp = obj(at(stats, 'dev.temp'));
  const curT = num(temp.current);
  const cls = curT == null ? 't-ok' : curT >= TEMP_CRIT_C ? 't-crit' : curT >= TEMP_WARN_C ? 't-warn' : 't-ok';
  dyn.gauge.arc.setAttribute('class', `gauge-val ${cls}`);
  dyn.gauge.arc.setAttribute('stroke-dasharray', `${clamp((curT || 0) / 100, 0, 1) * dyn.gauge.ARC * dyn.gauge.C} ${dyn.gauge.C}`);
  dyn.gauge.num.textContent = curT == null ? '—' : curT.toFixed(1);
  dyn.gauge.unit.textContent = '°C';
  const minT = num(temp.min), maxT = num(temp.max);
  dyn.tempSub.textContent = minT == null || maxT == null ? '' : `min ${minT.toFixed(1)}° · max ${maxT.toFixed(1)}°`;
  const cpu = num(at(stats, 'dev.cpu'));
  dyn.cpuRow.querySelector('.v').textContent = cpu == null ? '—' : `${cpu}%`;

  // supply banks — voltages are millivolts; bar scaled 0–30 V to cover 5/12/24 V systems
  arr(at(stats, 'dev.bankVolt')).forEach((mv, i) => {
    const refs = dyn.banks[i];
    if (!refs) return;
    const v = num(mv);
    refs.volt.textContent = v == null ? '—' : `${(v / 1000).toFixed(1)} V`;
    refs.fill.style.width = v == null ? '0' : `${clamp(v / 30000, 0, 1) * 100}%`;
  });

  // outputs
  const currents = arr(at(stats, 'pixPwrOuts.current'));
  const voltages = arr(at(stats, 'pixPwrOuts.voltage'));
  const statsArr = arr(at(stats, 'pixPwrOuts.stat'));
  const fuses = arr(at(stats, 'pixPwrOuts.fuseGood'));
  let totalMa = 0, anyCurrent = false, totalW = 0, anyWatt = false;
  dyn.ports.forEach((refs, i) => {
    const ma = num(currents[i]);
    const mv = num(voltages[i]);
    const st = str(statsArr[i]);
    const fuseGood = typeof fuses[i] === 'boolean' ? fuses[i] : st !== 'OvrCur';
    if (ma != null) { totalMa += ma; anyCurrent = true; }
    if (ma != null && mv != null) { totalW += (ma * mv) / 1e6; anyWatt = true; }
    refs.tile.className = 'port' + (!fuseGood || st === 'OvrCur' ? ' fault' : ma != null && ma >= PORT_WARN_MA ? ' warn' : '');
    refs.fuse.className = 'fuse ' + (fuseGood ? 'ok' : 'bad');
    refs.fuse.textContent = st === 'OvrCur' ? 'OVERCURRENT' : fuseGood ? 'FUSE OK' : 'FUSE BLOWN';
    refs.fill.style.width = ma == null ? '0' : `${clamp(ma / PORT_MAX_MA, 0, 1) * 100}%`;
    refs.fill.className = 'bar-fill' + (!fuseGood || st === 'OvrCur' ? ' err' : ma != null && ma >= PORT_WARN_MA ? ' warn' : '');
    refs.amps.textContent = ma == null ? '—' : nf(Math.round(ma));
    refs.meta1.textContent = mv == null ? '' : `${(mv / 1000).toFixed(1)} V` + (ma != null ? ` · ${((ma * mv) / 1e6).toFixed(1)} W` : '');
    refs.meta2.textContent = st && st !== 'Good' ? st : '';
  });

  dyn.totalA.firstChild.textContent = anyCurrent ? (totalMa / 1000).toFixed(1) : '—';
  dyn.totalSub.textContent = anyWatt
    ? `≈ ${totalW.toFixed(0)} W across ${dyn.ports.length} outputs`
    : dev.pwrOut === false ? 'No power output monitoring on this model' : '';

  // pixel data
  const pix = obj(stats.pixData);
  const setKv = (row, v) => { row.querySelector('.v').textContent = v; };
  const inR = num(pix.inFrmRate), outR = num(pix.outFrmRate);
  setKv(dyn.fpsIn, inR == null ? '—' : `${inR} fps`);
  setKv(dyn.fpsOut, outR == null ? '—' : `${outR} fps`);
  const ov = num(pix.overrun), dr = num(pix.overrunDrop);
  setKv(dyn.overruns, ov == null ? '—' : nf(ov));
  setKv(dyn.dropped, dr == null ? '—' : nf(dr));
  const diag = obj(stats.diag);
  const errCnt = num(diag.errCnt);
  dyn.diagSub.textContent = errCnt ? `diagnostic errors: ${nf(errCnt)} — last: ${str(diag.err) || '?'}` : '';

  // mode + brightness
  const mode = str(stat.mode);
  dyn.modeBig.textContent = mode || '—';
  const pixInt = arr(stat.outInt).map(obj).find(o => o.out === 'Pix') || {};
  const fc = arr(pixInt.fc);
  const live = num(fc[0]), prog = num(fc[1]);
  const liveAv = pix.liveIntAv === true;
  const eff = pixInt.progPri !== 'Hi' && liveAv && live != null ? live : prog;
  dyn.brightVal.textContent = eff == null ? '—' : `${Math.round((eff * 100) / 255)}%`;
  dyn.brightFill.style.width = eff == null ? '0' : `${clamp((eff * 100) / 255, 0, 100)}%`;
  const state = obj(stat.state);
  const file = str(at(stat, 'params.file'));
  dyn.modeSub.textContent = mode === 'playback'
    ? (file ? `Playing ${file}` : 'Playback')
    : mode === 'live' ? 'Live input data' : str(state.op) || '';

  // header + info
  $('updated').textContent = status.connected ? `Last updated ${now()}` : '';
  const info = obj(status.info);
  $('dev-nick').textContent = info.nickname || devices.find(d => d.ip === selectedIp)?.nickname || selectedIp;
  $('dev-model').textContent = [info.model, info.firmware ? `fw ${info.firmware}` : ''].filter(Boolean).join(' · ') || '—';
  $('dev-webui').href = `http://${selectedIp}/`;

  const dl = $('info');
  dl.textContent = '';
  const rows = [
    ['IP Address', selectedIp],
    ['Product', info.model || str(dev.prodName) || '—'],
    ['Firmware', info.firmware || str(at(obj(status.constant).ver).fw) || '—'],
    ['API', info.api || '—'],
    ['MAC', str(dev.macAddr) || '—'],
    ['Pixel ports', num(dev.pixPorts) != null ? String(num(dev.pixPorts)) : '—'],
  ];
  const store = arr(stat.store).map(obj).find(s => s.typ === 'MicroSD');
  if (store) {
    const used = num(store.used), avail = num(store.avail);
    rows.push(['SD Card', used != null && avail != null
      ? `${(avail / 1e9).toFixed(1)} GB free of ${((used + avail) / 1e9).toFixed(1)} GB`
      : 'present']);
  } else {
    rows.push(['SD Card', mode === 'playback' ? 'not detected' : '—']);
  }
  rows.push(['Mode', mode || '—']);
  for (const [k, v] of rows) dl.append(infoRow(k, v));

  paintAlerts();
}

function paintAlerts() {
  const alerts = [];
  const stats = obj(status.statistics);
  const temp = obj(at(stats, 'dev.temp'));
  const curT = num(temp.current);
  if (curT != null) {
    if (curT >= TEMP_CRIT_C) alerts.push({ sev: 'error', text: `Temperature critical: ${curT.toFixed(1)} °C` });
    else if (curT >= TEMP_WARN_C) alerts.push({ sev: 'warning', text: `Temperature high: ${curT.toFixed(1)} °C` });
  }
  const currents = arr(at(stats, 'pixPwrOuts.current'));
  const statsArr = arr(at(stats, 'pixPwrOuts.stat'));
  const fuses = arr(at(stats, 'pixPwrOuts.fuseGood'));
  dyn.ports.forEach((refs, i) => {
    if (fuses[i] === false) alerts.push({ sev: 'error', text: `Port ${i + 1}: fuse blown — output disabled` });
    if (statsArr[i] === 'OvrCur') alerts.push({ sev: 'error', text: `Port ${i + 1}: overcurrent shutdown` });
    const ma = num(currents[i]);
    if (ma != null && ma >= PORT_WARN_MA) alerts.push({ sev: 'warning', text: `Port ${i + 1}: high current ${(ma / 1000).toFixed(2)} A` });
  });
  const diag = obj(stats.diag);
  if (num(diag.errCnt) > 0) alerts.push({ sev: 'warning', text: `Device diagnostic errors: ${nf(num(diag.errCnt))}${str(diag.err) ? ` — last: ${str(diag.err)}` : ''}` });

  const sig = JSON.stringify(alerts);
  if (sig === alertSig) return;
  alertSig = sig;
  const ul = $('alerts');
  ul.textContent = '';
  if (!alerts.length) {
    ul.append(el('li', 'alert-none', 'No active alerts'));
  } else {
    for (const a of alerts) {
      const li = el('li', `alert ${a.sev}`);
      li.insertAdjacentHTML('afterbegin', ICONS[a.sev]);
      li.append(el('span', null, a.text));
      ul.append(li);
    }
  }
  const h = alerts.some(a => a.sev === 'error') ? 'fault' : alerts.length ? 'warning' : 'healthy';
  const pill = $('health-pill');
  pill.setAttribute('class', `pill ${h}`);
  $('health-label').textContent = h === 'fault' ? 'Fault' : h === 'warning' ? 'Warning' : 'Healthy';
}

// Connection problem banner — shown instead of stale data when polling fails.
function paintConnState() {
  const banner = $('conn-error');
  const d = devices.find(x => x.ip === selectedIp);
  if (!status || (!status.connected && !status.statistics)) {
    banner.hidden = false;
    banner.textContent = d && d.authFailed
      ? `Authentication failed for ${selectedIp} — remove the device and re-add it with the correct password.`
      : `Cannot reach ${selectedIp} — ${(status && status.error) || (d && d.error) || 'connecting…'}`;
    $('health-pill').hidden = true;
    return;
  }
  banner.hidden = status.connected;
  banner.textContent = status.connected ? '' : `Connection lost — showing last data from ${new Date(status.updatedAt).toLocaleTimeString()}. ${status.error || ''}`;
  $('health-pill').hidden = false;
}

// ---- polling -------------------------------------------------------------------------
async function pollStatus() {
  clearTimeout(pollTimer);
  if (!selectedIp) { updateEmptyState(); return; }
  try {
    const { status: st, data } = await api('/api/pixlite/devices/' + encodeURIComponent(selectedIp) + '/status');
    if (st === 200 && data) {
      status = data;
      buildShape();
      paint();
    }
  } catch (e) { /* server unreachable — try again next tick */ }
  paintConnState();
  pollTimer = setTimeout(pollStatus, POLL_MS);
}

// Refresh the device list occasionally so nickname/health changes in chips stay current.
setInterval(async () => { await loadDevices(); }, 10000);

$('dev-webui').addEventListener('click', e => e.stopPropagation());
loadDevices().then(pollStatus);
