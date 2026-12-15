'use strict';

const tilesEl = document.getElementById('tiles');
const stageVideo = document.getElementById('stage-video');
const stagePlaceholder = document.getElementById('stage-placeholder');
const playOverlay = document.getElementById('play-overlay');
const stageName = document.getElementById('stage-name');
const statusEl = document.getElementById('status');
const healthDot = document.getElementById('health-dot');
const healthText = document.getElementById('health-text');

let patterns = [];
let selectedId = null;
let runningId = null; // last pattern whose OSC send the server accepted this session (UDP: not confirmed by the receiver)
let pending = false; // one in-flight /api/select-pattern request at a time

// Favorites are stored per browser/device (localStorage); toggling them never touches OSC.
const store = {
    get(k, d) { try { return JSON.parse(localStorage.getItem('pb.' + k)) ?? d; } catch (e) { return d; } },
    set(k, v) { try { localStorage.setItem('pb.' + k, JSON.stringify(v)); } catch (e) {} },
};
const favorites = new Set(store.get('favorites', []));
let favoritesOnly = store.get('favoritesOnly', false);
const favToggle = document.getElementById('fav-filter');
const stageHeart = document.getElementById('stage-heart');
let cols = store.get('cols', 1);
let large = store.get('large', false);
let paused = false;
const $ = id => document.getElementById(id);
const runBtn = $('run-btn'), returnBtn = $('return-btn'), pauseBtn = $('pause-btn'), runningLine = $('running-line');
let categories = [];
let assignments = store.get('categoryAssignments', {});
const activeCats = new Set(store.get('activeCats', []));
const catFilters = $('cat-filters'), catMenu = $('cat-menu'), stageTag = $('stage-tag');
const emptyEl = document.getElementById('tiles-empty');

function applyFavorites() {
    for (const w of tilesEl.querySelectorAll('.tile-wrap')) {
        const fav = favorites.has(w.dataset.id);
        const cats = assignments[w.dataset.id] || [];
        w.hidden = (favoritesOnly && !fav) || (activeCats.size > 0 && !cats.some(c => activeCats.has(c)));
        w.querySelector('.tag').classList.toggle('on', cats.length > 0);
        const h = w.querySelector('.heart');
        h.classList.toggle('on', fav);
        h.setAttribute('aria-pressed', String(fav));
    }
    favToggle.classList.toggle('on', favoritesOnly);
    favToggle.setAttribute('aria-pressed', String(favoritesOnly));
    const anyVisible = [...tilesEl.querySelectorAll('.tile-wrap')].some(w => !w.hidden);
    emptyEl.hidden = anyVisible || !patterns.length;
    emptyEl.textContent = favoritesOnly && !patterns.some(p => favorites.has(p.id)) ? 'No favorites yet. Tap the heart on a pattern to add one.' : 'No patterns match the current filters.';
    renderCatFilters();
    stageTag.hidden = !selectedId;
    stageTag.classList.toggle('on', !!(assignments[selectedId] || []).length);
    const sel = favorites.has(selectedId);
    stageHeart.classList.toggle('on', sel);
    stageHeart.setAttribute('aria-pressed', String(sel));
    stageHeart.hidden = !selectedId;
}

// The server (favorites.json) is the source of truth so favorites persist across launches and devices;
// localStorage is only a fallback if the server can't be reached.
function saveFavorites() {
    store.set('favorites', [...favorites]);
    fetch('/api/favorites', {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({favorites: [...favorites]}),
    }).catch(() => {});
}

function loadFavorites() {
    fetch('/api/favorites').then(r => r.ok ? r.json() : Promise.reject()).then(d => {
        favorites.clear();
        for (const id of d.favorites || []) favorites.add(id);
        store.set('favorites', [...favorites]);
        applyFavorites();
    }).catch(() => {});
}

function toggleFavorite(id) {
    if (favorites.has(id)) favorites.delete(id); else favorites.add(id);
    saveFavorites();
    applyFavorites();
}

favToggle.addEventListener('click', () => {
    favoritesOnly = !favoritesOnly;
    store.set('favoritesOnly', favoritesOnly);
    applyFavorites();
});
stageHeart.addEventListener('click', () => { if (selectedId) toggleFavorite(selectedId); });

function renderCatFilters() {
    catFilters.textContent = '';
    for (const c of categories) {
        const b = document.createElement('button');
        b.type = 'button';
        b.textContent = c;
        b.className = 'cat-chip' + (activeCats.has(c) ? ' on' : '');
        b.setAttribute('aria-pressed', String(activeCats.has(c)));
        b.addEventListener('click', () => {
            if (activeCats.has(c)) activeCats.delete(c); else activeCats.add(c);
            store.set('activeCats', [...activeCats]);
            applyFavorites();
        });
        catFilters.appendChild(b);
    }
}

function saveCategories() {
    store.set('categoryAssignments', assignments);
    fetch('/api/categories', {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({assignments}),
    }).catch(() => {});
}

function loadCategories() {
    fetch('/api/categories').then(r => r.ok ? r.json() : Promise.reject()).then(d => {
        categories = d.categories || [];
        assignments = d.assignments || {};
        for (const c of [...activeCats]) if (!categories.includes(c)) activeCats.delete(c);
        store.set('categoryAssignments', assignments);
        applyFavorites();
    }).catch(() => {});
}

function openCatMenu(id, anchor) {
    if (!catMenu.hidden && catMenu.dataset.id === id) { catMenu.hidden = true; return; }
    catMenu.textContent = '';
    catMenu.dataset.id = id;
    const title = document.createElement('div');
    title.className = 'cat-menu-title';
    title.textContent = 'Categories: ' + nameOf(id);
    catMenu.appendChild(title);
    for (const c of categories) {
        const l = document.createElement('label');
        const cb = document.createElement('input');
        cb.type = 'checkbox';
        cb.checked = (assignments[id] || []).includes(c);
        cb.addEventListener('change', () => {
            const cur = new Set(assignments[id] || []);
            if (cb.checked) cur.add(c); else cur.delete(c);
            if (cur.size) assignments[id] = categories.filter(x => cur.has(x)); else delete assignments[id];
            saveCategories();
            applyFavorites();
        });
        l.appendChild(cb);
        l.appendChild(document.createTextNode(' ' + c));
        catMenu.appendChild(l);
    }
    catMenu.hidden = false;
    const r = anchor.getBoundingClientRect();
    const w = catMenu.offsetWidth, h = catMenu.offsetHeight;
    catMenu.style.left = Math.max(4, Math.min(r.right - w, innerWidth - w - 4)) + 'px';
    catMenu.style.top = Math.max(4, r.top - h - 4 < 4 ? Math.min(r.bottom + 4, innerHeight - h - 4) : r.top - h - 4) + 'px';
}
document.addEventListener('pointerdown', e => { if (!catMenu.hidden && !catMenu.contains(e.target) && !e.target.closest('.tag')) catMenu.hidden = true; }, {capture: true});
tilesEl.addEventListener('scroll', () => { catMenu.hidden = true; });
stageTag.addEventListener('click', () => { if (selectedId) openCatMenu(selectedId, stageTag); });

function setStatus(text, cls) {
    statusEl.textContent = text;
    statusEl.className = cls || '';
}

function missingText(p) {
    return 'Preview video missing: expected previews/' + p.video.split('/').pop();
}

// Lazily load tile videos only when they become visible; pause when they leave.
const observer = new IntersectionObserver(entries => {
    for (const e of entries) {
        const v = e.target;
        v.dataset.visible = e.isIntersecting ? '1' : '0';
        if (e.isIntersecting) {
            if (!v.src && v.dataset.src) v.src = v.dataset.src;
            if (v.src && !paused) v.play().catch(() => {});
        } else {
            v.pause();
        }
    }
}, {root: tilesEl, rootMargin: '100px'});

function showStageVideo(p) {
    playOverlay.hidden = true;
    if (!p.videoAvailable) {
        stageVideo.hidden = true;
        stagePlaceholder.hidden = false;
        stagePlaceholder.textContent = missingText(p);
        return;
    }
    stageVideo.hidden = false;
    stagePlaceholder.hidden = true;
    stageVideo.autoplay = !paused;
    if (stageVideo.dataset.src !== p.video) {
        stageVideo.dataset.src = p.video;
        stageVideo.src = p.video;
    }
    if (paused) { stageVideo.pause(); return; }
    stageVideo.play().catch(() => {});
    clearTimeout(overlayTimer);
    overlayTimer = setTimeout(() => { if (stageVideo.paused && !stageVideo.hidden) playOverlay.hidden = false; }, 1500);
}

// Only offer the manual button if the video is still not playing 1.5 s after a start attempt.
let overlayTimer;
stageVideo.addEventListener('playing', () => { clearTimeout(overlayTimer); playOverlay.hidden = true; });
// Retry whenever data arrives, and on the first touch/click anywhere (browsers allow play() inside a user gesture).
stageVideo.addEventListener('canplay', () => { if (stageVideo.paused && !paused) stageVideo.play().catch(() => {}); });
document.addEventListener('pointerdown', () => {
    for (const v of document.querySelectorAll('video')) if (!paused && v.paused && v.src && !v.hidden) v.play().catch(() => {});
}, {capture: true});

playOverlay.addEventListener('click', () => {
    stageVideo.play().then(() => { playOverlay.hidden = true; }).catch(() => {});
});

stageVideo.addEventListener('error', () => {
    const p = patterns.find(q => q.id === selectedId);
    if (!p) return;
    p.videoAvailable = false;
    stageVideo.hidden = true;
    stagePlaceholder.hidden = false;
    stagePlaceholder.textContent = missingText(p);
    const tv = document.querySelector(`.tile-wrap[data-id="${p.id}"] video`);
    if (tv) showTileMissing(tv.closest('.tile'), p);
});

function showTileMissing(tile, p) {
    const wrap = tile.querySelector('.tile-media');
    if (!wrap || wrap.querySelector('.tile-missing')) return;
    const v = wrap.querySelector('video');
    if (v) v.remove();
    const d = document.createElement('div');
    d.className = 'tile-missing';
    d.textContent = missingText(p);
    wrap.appendChild(d);
}

function preview(p) {
    selectedId = p.id;
    stageName.textContent = p.name;
    for (const t of tilesEl.querySelectorAll('.tile')) {
        t.setAttribute('aria-pressed', String(t.dataset.id === p.id));
    }
    showStageVideo(p);
    applyFavorites();
    updateRunState();
    videoBtn.hidden = false;
    videoBtn.textContent = p.videoAvailable ? 'Change video' : 'Add video';
}

function nameOf(id) { const p = patterns.find(q => q.id === id); return p ? p.name : id; }

function updateRunState() {
    for (const w of tilesEl.querySelectorAll('.tile-wrap')) w.classList.toggle('live', w.dataset.id === runningId);
    const differs = selectedId && selectedId !== runningId;
    runBtn.hidden = !differs;
    returnBtn.hidden = !(runningId && differs);
    runBtn.textContent = 'SEND PATTERN';
    runningLine.textContent = runningId ? 'Last sent to lights: ' + nameOf(runningId) : '';
}

function applyView() {
    $('cols-btn').textContent = cols + (cols === 1 ? ' col' : ' cols');
    document.documentElement.style.setProperty('--cols', cols);
    document.documentElement.style.setProperty('--colw', large ? '400px' : '200px');
    $('size-btn').textContent = large ? 'Large' : 'Thumbnails';
    $('size-btn').classList.toggle('on', large);
    $('size-btn').setAttribute('aria-pressed', String(large));
    document.body.dataset.cols = cols;
    updateRunState();
}
$('size-btn').addEventListener('click', () => { large = !large; store.set('large', large); applyView(); });
$('cols-btn').addEventListener('click', () => { cols = cols % 3 + 1; store.set('cols', cols); applyView(); });

pauseBtn.addEventListener('click', () => {
    paused = !paused;
    stageVideo.autoplay = !paused;
    pauseBtn.textContent = paused ? 'Resume previews' : 'Pause previews';
    pauseBtn.setAttribute('aria-pressed', String(paused));
    for (const v of document.querySelectorAll('video')) {
        if (paused) v.pause(); else if (v.src && (v === stageVideo || v.closest('.tl-clip') || v.closest('.tile-wrap') && v.dataset.visible !== '0')) v.play().catch(() => {});
    }
    playOverlay.hidden = true;
});
runBtn.addEventListener('click', () => { const p = patterns.find(q => q.id === selectedId); if (p) run(p); });
returnBtn.addEventListener('click', () => { const p = patterns.find(q => q.id === runningId); if (p) preview(p); });

function select(p) {
    preview(p);
    run(p);
}

function sendPattern(p) {
    setStatus('Sending…');
    return fetch('/api/select-pattern', {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({id: p.id}),
    }).then(async res => {
        let data = null;
        try { data = await res.json(); } catch (e) {}
        if (res.ok) {
            runningId = p.id;
            updateRunState();
            setStatus('');
        } else {
            setStatus((data && data.message) || `Request failed (${res.status})`, 'error');
        }
    }).catch(() => {
        setStatus('Request failed - is the gallery server running?', 'error');
    }).finally(() => { pending = false; });
}

function run(p) {
    stopPlayback();
    if (pending) return;
    pending = true;
    sendPattern(p);
}

function buildTiles(list) {
    tilesEl.textContent = '';
    for (const p of list) {
        const wrap = document.createElement('div');
        wrap.className = 'tile-wrap';
        wrap.dataset.id = p.id;
        const tile = document.createElement('button');
        tile.className = 'tile';
        tile.dataset.id = p.id;
        tile.setAttribute('role', 'option');
        tile.setAttribute('aria-pressed', 'false');
        tile.draggable = true;
        tile.addEventListener('dragstart', e => {
            e.dataTransfer.setData('application/x-pattern', p.id);
            e.dataTransfer.setData('text/plain', p.id);
            e.dataTransfer.effectAllowed = 'copy';
        });

        const media = document.createElement('div');
        media.className = 'tile-media';
        if (p.videoAvailable) {
            const v = document.createElement('video');
            v.muted = true;
            v.loop = true;
            v.playsInline = true;
            v.preload = 'none';
            v.dataset.src = p.thumb || p.video;
            v.addEventListener('error', () => {
                if (v.dataset.src !== p.video) { v.dataset.src = p.video; v.src = p.video; if (!paused) v.play().catch(() => {}); return; }   // thumb failed: fall back to the full video
                p.videoAvailable = false; showTileMissing(tile, p);
            });
            media.appendChild(v);
            observer.observe(v);
        } else {
            const d = document.createElement('div');
            d.className = 'tile-missing';
            d.textContent = missingText(p);
            media.appendChild(d);
        }

        const name = document.createElement('div');
        name.className = 'tile-name';
        name.textContent = p.name;

        tile.appendChild(media);
        tile.appendChild(name);
        // hover highlight for real mouse pointers only (iPad Safari reports :hover for touches)
        tile.addEventListener('pointerenter', e => { if (e.pointerType === 'mouse') tile.classList.add('mouse-hover'); });
        tile.addEventListener('pointerleave', () => tile.classList.remove('mouse-hover'));
        tile.addEventListener('click', () => select(p));
        const heart = document.createElement('button');
        heart.className = 'heart';
        heart.type = 'button';
        heart.textContent = '\u2665';
        heart.setAttribute('aria-label', 'Favorite ' + p.name);
        heart.setAttribute('aria-pressed', 'false');
        heart.addEventListener('click', () => toggleFavorite(p.id));

        const tag = document.createElement('button');
        tag.className = 'tag';
        tag.type = 'button';
        tag.textContent = '#';
        tag.setAttribute('aria-label', 'Set categories for ' + p.name);
        tag.addEventListener('click', () => openCatMenu(p.id, tag));

        wrap.appendChild(tile);
        wrap.appendChild(heart);
        wrap.appendChild(tag);
        tilesEl.appendChild(wrap);
    }
    applyFavorites();
}

function pollHealth() {
    fetch('/api/health').then(r => r.ok ? r.json() : Promise.reject()).then(h => {
        healthDot.className = h.oscConfigured ? 'ok' : 'err';
        healthText.textContent = h.oscConfigured ? 'Connected' : 'OSC not configured';
    }).catch(() => {
        healthDot.className = 'err';
        healthText.textContent = 'Disconnected';
    });
}

fetch('/api/patterns').then(r => r.json()).then(list => {
    patterns = Array.isArray(list) ? list : [];
    buildTiles(patterns);
    loadFavorites();
    loadCategories();
    loadTimelines();
    if (patterns.length) {
        preview(patterns[0]);
        setStatus('Preview only - no OSC sent');
    } else {
        setStatus('No patterns configured', 'error');
    }
}).catch(() => setStatus('Could not load /api/patterns', 'error'));

applyView();
pollHealth();
setInterval(pollHealth, 5000);

/* ================= timelines ================= */

const tlTrack = $('tl-track'), tlClipsEl = $('tl-clips'), tlPlayhead = $('tl-playhead'), tlInsert = $('tl-insert'), tlEmpty = $('tl-empty');
const tlNameEl = $('tl-name'), tlCountEl = $('tl-count'), tlPlayBtn = $('tl-play'), tlLoopBtn = $('tl-loop');
const tlElapsedEl = $('tl-elapsed'), tlTotalEl = $('tl-total'), tlPrevBtn = $('tl-prev'), tlNextBtn = $('tl-next');
const tlNewBtn = $('tl-new'), tlDeleteBtn = $('tl-delete'), tlStopBtn = $('tl-stop');

let timelines = [];
let tlIndex = store.get('timelineIndex', 0);
const playback = {playing: false, t: 0, raf: null, last: 0, clipId: null};
let tlPxPerSec = 12;
const TL_CLIP_GAP = 6;

const newId = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 8);
const tlCurrent = () => timelines[tlIndex];
const tlTotal = tl => (tl ? tl.clips.reduce((s, c) => s + c.seconds, 0) : 0);
const clamp = (v, lo, hi) => Math.min(Math.max(v, lo), hi);

function fmt(s) {
    s = Math.max(0, Math.floor(s));
    const h = Math.floor(s / 3600), m = Math.floor(s % 3600 / 60), sec = s % 60;
    const mm = h ? String(m).padStart(2, '0') : String(m);
    return (h ? h + ':' : '') + mm + ':' + String(sec).padStart(2, '0');
}

function hueOf(id) {
    let h = 0;
    for (const ch of String(id)) h = (h * 31 + ch.charCodeAt(0)) % 360;
    return h;
}

let tlSaveTimer = null;
function saveTimelines() {
    store.set('timelines', timelines);
    clearTimeout(tlSaveTimer);
    tlSaveTimer = setTimeout(() => {
        fetch('/api/timelines', {
            method: 'POST',
            headers: {'Content-Type': 'application/json'},
            body: JSON.stringify({timelines}),
        }).catch(() => {});
    }, 300);
}

function loadTimelines() {
    fetch('/api/timelines').then(r => r.ok ? r.json() : Promise.reject()).then(d => {
        timelines = Array.isArray(d.timelines) ? d.timelines : [];
    }).catch(() => {
        timelines = store.get('timelines', []);
        if (!Array.isArray(timelines)) timelines = [];
    }).finally(() => {
        if (timelines.length === 0) timelines = [{id: newId(), name: '', loop: true, clips: []}];
        tlIndex = clamp(tlIndex, 0, timelines.length - 1);
        renderTimeline();
    });
}

function clipWidth(c) {
    return Math.max(96, c.seconds * tlPxPerSec);
}

function measurePxPerSec() {
    const tl = tlCurrent();
    const total = tlTotal(tl);
    const inner = tlTrack.clientWidth - 16;   // track padding
    tlPxPerSec = total > 0 ? clamp(inner / total, 6, 40) : 12;
    document.documentElement.style.setProperty('--tl-px-per-sec', tlPxPerSec);
}

// Recomputes px/sec and resizes existing clips without rebuilding their DOM
// (rebuilding would reload every clip's video).
function layoutClips() {
    measurePxPerSec();
    const tl = tlCurrent();
    if (!tl) return;
    for (const el of tlClipsEl.querySelectorAll('.tl-clip')) {
        const c = tl.clips.find(x => x.id === el.dataset.clipId);
        if (c) el.style.width = clipWidth(c) + 'px';
    }
}

function renderTimeline() {
    const tl = tlCurrent();
    if (!tl) return;
    measurePxPerSec();
    if (playback.playing && !tl.clips.length) stopPlayback();

    tlCountEl.textContent = (tlIndex + 1) + ' / ' + timelines.length;
    tlPrevBtn.disabled = tlIndex <= 0;
    tlNextBtn.disabled = tlIndex >= timelines.length - 1;
    if (document.activeElement !== tlNameEl) tlNameEl.value = tl.name;
    tlLoopBtn.setAttribute('aria-pressed', String(tl.loop));
    tlDeleteBtn.disabled = timelines.length === 1 && tl.clips.length === 0 && !tl.name;

    tlEmpty.hidden = tl.clips.length > 0;
    tlClipsEl.textContent = '';
    let start = 0;
    for (const c of tl.clips) {
        tlClipsEl.appendChild(buildClip(c, start));
        start += c.seconds;
    }
    const total = tlTotal(tl);
    if (playback.playing && playback.t >= total) playback.t = total > 0 ? playback.t % total : 0;
    tlTotalEl.textContent = fmt(total);
    tlElapsedEl.textContent = fmt(playback.t);
    applyPlaybackHighlight();
}

function buildClip(c, startSec) {
    const p = patterns.find(q => q.id === c.patternId);
    const el = document.createElement('div');
    el.className = 'tl-clip' + (p ? '' : ' missing');
    el.draggable = true;
    el.dataset.clipId = c.id;
    el.style.setProperty('--clip-hue', hueOf(c.patternId));
    el.style.width = clipWidth(c) + 'px';

    if (p && p.videoAvailable) {
        const v = document.createElement('video');
        v.muted = true;
        v.loop = true;
        v.playsInline = true;
        v.preload = 'metadata';
        v.src = p.thumb || p.video;
        if (!paused) v.play().catch(() => {});
        el.appendChild(v);
    } else {
        const np = document.createElement('div');
        np.className = 'tl-noprev';
        el.appendChild(np);
    }
    const shade = document.createElement('div');
    shade.className = 'tl-shade';
    el.appendChild(shade);

    const prog = document.createElement('div');
    prog.className = 'tl-progress';
    el.appendChild(prog);

    const st = document.createElement('div');
    st.className = 'tl-start';
    st.textContent = fmt(startSec);
    el.appendChild(st);

    const rm = document.createElement('button');
    rm.className = 'tl-remove';
    rm.type = 'button';
    rm.textContent = '×';
    rm.setAttribute('aria-label', 'Remove ' + (p ? p.name : c.patternId));
    rm.addEventListener('click', e => {
        e.stopPropagation();
        const tl = tlCurrent();
        tl.clips = tl.clips.filter(x => x.id !== c.id);
        saveTimelines();
        renderTimeline();
    });
    el.appendChild(rm);

    const foot = document.createElement('div');
    foot.className = 'tl-foot';
    const nm = document.createElement('div');
    nm.className = 'tl-cname';
    nm.textContent = p ? p.name : 'Missing pattern';
    foot.appendChild(nm);
    const dur = document.createElement('div');
    dur.className = 'tl-dur';
    const inp = document.createElement('input');
    inp.type = 'number';
    inp.min = '1';
    inp.max = '3600';
    inp.step = '1';
    inp.value = c.seconds;
    inp.setAttribute('aria-label', 'Clip duration in seconds');
    inp.addEventListener('pointerdown', e => e.stopPropagation());
    inp.addEventListener('change', () => {
        const v = Math.round(clamp(Number(inp.value) || 10, 1, 3600) * 10) / 10;
        if (v === c.seconds) { inp.value = c.seconds; return; }
        c.seconds = v;
        saveTimelines();
        renderTimeline();
    });
    dur.appendChild(inp);
    dur.appendChild(document.createTextNode('s'));
    foot.appendChild(dur);
    el.appendChild(foot);

    const rz = document.createElement('div');
    rz.className = 'tl-resize';
    el.appendChild(rz);
    rz.addEventListener('pointerdown', e => {
        e.preventDefault();
        e.stopPropagation();
        rz.setPointerCapture(e.pointerId);
        el.classList.add('resizing');
        el.draggable = false;
        const x0 = e.clientX, s0 = c.seconds;
        const move = ev => {
            c.seconds = Math.round(clamp(s0 + (ev.clientX - x0) / tlPxPerSec, 1, 3600) * 2) / 2;
            el.style.width = clipWidth(c) + 'px';
            inp.value = c.seconds;
        };
        const up = () => {
            rz.removeEventListener('pointermove', move);
            rz.removeEventListener('pointerup', up);
            rz.removeEventListener('pointercancel', up);
            el.classList.remove('resizing');
            el.draggable = true;
            saveTimelines();
            renderTimeline();
        };
        rz.addEventListener('pointermove', move);
        rz.addEventListener('pointerup', up);
        rz.addEventListener('pointercancel', up);
    });

    el.addEventListener('dragstart', e => {
        if (e.target.closest('.tl-dur') || e.target.closest('.tl-resize')) { e.preventDefault(); return; }
        e.dataTransfer.setData('application/x-clip', c.id);
        e.dataTransfer.setData('text/plain', 'clip:' + c.id);
        e.dataTransfer.effectAllowed = 'move';
        el.classList.add('dragging');
    });
    el.addEventListener('dragend', () => el.classList.remove('dragging'));
    return el;
}

// Insertion index from a drag x-coordinate: count visible clip midpoints left of it.
function insertIndexAt(clientX) {
    const els = [...tlClipsEl.querySelectorAll('.tl-clip:not(.dragging)')];
    let i = 0;
    for (const el of els) {
        const r = el.getBoundingClientRect();
        if (r.left + r.width / 2 < clientX) i++;
    }
    return i;
}

function showInsertAt(clientX) {
    const tl = tlCurrent();
    const els = [...tlClipsEl.querySelectorAll('.tl-clip:not(.dragging)')];
    let x;
    if (!els.length) x = 0;
    else {
        const idx = insertIndexAt(clientX);
        x = idx < els.length ? els[idx].offsetLeft : els[els.length - 1].offsetLeft + els[els.length - 1].offsetWidth + TL_CLIP_GAP;
    }
    tlInsert.style.left = (tlClipsEl.offsetLeft + x) + 'px';
    tlInsert.hidden = false;
    tlTrack.classList.add('drag-over');
}

function clearInsert() {
    tlInsert.hidden = true;
    tlTrack.classList.remove('drag-over');
}

tlTrack.addEventListener('dragover', e => {
    const types = e.dataTransfer.types;
    if (!types.includes('application/x-pattern') && !types.includes('application/x-clip')) return;
    e.preventDefault();
    e.dataTransfer.dropEffect = types.includes('application/x-clip') ? 'move' : 'copy';
    showInsertAt(e.clientX);
});
tlTrack.addEventListener('dragleave', e => {
    if (!tlTrack.contains(e.relatedTarget)) clearInsert();
});
tlTrack.addEventListener('drop', e => {
    e.preventDefault();
    const patId = e.dataTransfer.getData('application/x-pattern');
    const clipId = e.dataTransfer.getData('application/x-clip');
    const idx = insertIndexAt(e.clientX);
    clearInsert();
    const tl = tlCurrent();
    if (patId) {
        const c = {id: newId(), patternId: patId, seconds: 10};
        tl.clips.splice(idx, 0, c);
        saveTimelines();
        renderTimeline();
        const el = tlClipsEl.querySelector(`.tl-clip[data-clip-id="${c.id}"]`);
        if (el) el.classList.add('just-added');
    } else if (clipId) {
        const from = tl.clips.findIndex(c => c.id === clipId);
        if (from < 0) return;
        const [c] = tl.clips.splice(from, 1);
        tl.clips.splice(from < idx ? idx - 1 : idx, 0, c);
        saveTimelines();
        renderTimeline();
    }
});

tlNameEl.addEventListener('input', () => {
    const tl = tlCurrent();
    if (!tl) return;
    tl.name = tlNameEl.value;
    tlDeleteBtn.disabled = timelines.length === 1 && tl.clips.length === 0 && !tl.name;
    saveTimelines();
});
tlLoopBtn.addEventListener('click', () => {
    const tl = tlCurrent();
    tl.loop = !tl.loop;
    saveTimelines();
    renderTimeline();
});
tlPrevBtn.addEventListener('click', () => {
    if (tlIndex <= 0) return;
    stopPlayback();
    tlIndex--;
    store.set('timelineIndex', tlIndex);
    renderTimeline();
});
tlNextBtn.addEventListener('click', () => {
    if (tlIndex >= timelines.length - 1) return;
    stopPlayback();
    tlIndex++;
    store.set('timelineIndex', tlIndex);
    renderTimeline();
});
tlNewBtn.addEventListener('click', () => {
    stopPlayback();
    timelines.push({id: newId(), name: '', loop: true, clips: []});
    tlIndex = timelines.length - 1;
    store.set('timelineIndex', tlIndex);
    saveTimelines();
    renderTimeline();
    tlNameEl.focus();
});
tlDeleteBtn.addEventListener('click', () => {
    const tl = tlCurrent();
    if (!confirm('Delete timeline "' + (tl.name || 'Untitled timeline') + '"?')) return;
    stopPlayback();
    timelines.splice(tlIndex, 1);
    if (!timelines.length) timelines.push({id: newId(), name: '', loop: true, clips: []});
    tlIndex = clamp(tlIndex, 0, timelines.length - 1);
    store.set('timelineIndex', tlIndex);
    saveTimelines();
    renderTimeline();
});

// ---- playback ----

const SVG_PLAY = '<svg viewBox="0 0 16 16" width="14" height="14" aria-hidden="true"><path d="M4 2.5v11l9-5.5z" fill="currentColor"/></svg>';
const SVG_PAUSE = '<svg viewBox="0 0 16 16" width="14" height="14" aria-hidden="true"><rect x="3.5" y="2.5" width="3.4" height="11" rx="1" fill="currentColor"/><rect x="9.1" y="2.5" width="3.4" height="11" rx="1" fill="currentColor"/></svg>';

function clipIndexAt(tl, t) {
    let acc = 0;
    for (let i = 0; i < tl.clips.length; i++) {
        acc += tl.clips[i].seconds;
        if (t < acc) return i;
    }
    return tl.clips.length - 1;
}

function clipStartOf(tl, idx) {
    let acc = 0;
    for (let i = 0; i < idx; i++) acc += tl.clips[i].seconds;
    return acc;
}

function onClipEnter(c) {
    const p = patterns.find(q => q.id === c.patternId);
    if (!p) return;
    preview(p);
    sendPattern(p);
}

function applyPlaybackHighlight() {
    const tl = tlCurrent();
    const els = [...tlClipsEl.querySelectorAll('.tl-clip')];
    els.forEach((el, i) => {
        const isCur = el.dataset.clipId === playback.clipId;
        el.classList.toggle('current', isCur);
        const prog = el.querySelector('.tl-progress');
        if (isCur && tl.clips[i]) {
            const frac = clamp((playback.t - clipStartOf(tl, i)) / tl.clips[i].seconds, 0, 1);
            prog.style.width = (frac * 100) + '%';
        } else {
            prog.style.width = '0';
        }
    });
    tlElapsedEl.textContent = fmt(playback.t);
    if (playback.playing && tl && tl.clips.length) {
        const curIdx = playback.clipId != null ? tl.clips.findIndex(c => c.id === playback.clipId) : -1;
        const i = curIdx >= 0 ? curIdx : clipIndexAt(tl, playback.t);
        const el = els[i];
        if (el) {
            const frac = clamp((playback.t - clipStartOf(tl, i)) / tl.clips[i].seconds, 0, 1);
            const x = tlClipsEl.offsetLeft + el.offsetLeft + frac * el.offsetWidth;
            tlPlayhead.style.left = x + 'px';
            tlPlayhead.hidden = false;
            if (x - tlTrack.scrollLeft > tlTrack.clientWidth - 40) tlTrack.scrollLeft = x - tlTrack.clientWidth + 40;
            else if (x < tlTrack.scrollLeft + 40) tlTrack.scrollLeft = Math.max(0, x - 40);
        }
    } else if (!playback.playing && playback.clipId == null) {
        tlPlayhead.hidden = true;
    }
}

function setTlStatus(text) {
    if (statusEl.textContent === text || (text && statusEl.className === 'error')) return;   // keep send errors visible while playing
    setStatus(text);
}

function tick(now) {
    const tl = tlCurrent();
    if (!playback.playing || !tl || !tl.clips.length) { playback.raf = null; return; }
    const total = tlTotal(tl);
    if (total <= 0) { stopPlayback(); return; }
    playback.t += (now - playback.last) / 1000;
    playback.last = now;
    if (playback.t >= total) {
        if (tl.loop) { playback.t = playback.t % total; playback.clipId = null; }
        else { stopPlayback(); return; }
    }
    const idx = clipIndexAt(tl, playback.t);
    const c = tl.clips[idx];
    if (c.id !== playback.clipId) {
        playback.clipId = c.id;
        onClipEnter(c);
    }
    setTlStatus('Timeline playing: "' + (tl.name || 'Untitled timeline') + '" · clip ' + (idx + 1) + ' / ' + tl.clips.length);
    applyPlaybackHighlight();
    playback.raf = requestAnimationFrame(tick);
}

function startPlayback() {
    const tl = tlCurrent();
    if (!tl || !tl.clips.length) return;
    playback.playing = true;
    playback.last = performance.now();
    document.body.classList.add('tl-playing');
    tlPlayBtn.classList.add('playing');
    tlPlayBtn.innerHTML = SVG_PAUSE;
    tlPlayBtn.setAttribute('aria-label', 'Pause timeline');
    if (!playback.raf) playback.raf = requestAnimationFrame(tick);
}

function pausePlayback() {
    playback.playing = false;
    if (playback.raf) { cancelAnimationFrame(playback.raf); playback.raf = null; }
    document.body.classList.remove('tl-playing');
    tlPlayBtn.classList.remove('playing');
    tlPlayBtn.innerHTML = SVG_PLAY;
    tlPlayBtn.setAttribute('aria-label', 'Play timeline');
    if (statusEl.textContent.startsWith('Timeline playing')) setTlStatus('');
}

function stopPlayback() {
    pausePlayback();
    playback.t = 0;
    playback.clipId = null;
    tlElapsedEl.textContent = fmt(0);
    applyPlaybackHighlight();
}

tlPlayBtn.addEventListener('click', () => {
    if (playback.playing) pausePlayback();
    else startPlayback();
});
tlStopBtn.addEventListener('click', stopPlayback);

new ResizeObserver(() => { if (tlCurrent()) { layoutClips(); applyPlaybackHighlight(); } }).observe(tlTrack);

/* ================= add pattern / change video ================= */

const addOverlay = $('add-overlay'), addModal = $('add-modal'), addTitle = $('add-title');
const addNameEl = $('add-name'), addNameStatic = $('add-name-static'), addOscEl = $('add-osc');
const addFileEl = $('add-file'), addPickBtn = $('add-pick'), addFileNameEl = $('add-file-name');
const addPreviewEl = $('add-preview'), addSubmitBtn = $('add-submit'), addCancelBtn = $('add-cancel');
const addErrorEl = $('add-error'), addProgressEl = $('add-progress'), addProgressBar = $('add-progress-bar');
const videoBtn = $('video-btn');
const ADD_EXTS = ['mp4', 'webm', 'mov', 'm4v'];
let addVideoFile = null;
let addXhr = null;
let addObjectUrl = null;
let addMode = 'add';   // 'add': new pattern (video optional) — 'video': add/replace the video of videoTarget
let videoTarget = null;

// Must match compactName() in custom-module.js: the OSC name is the label reduced to letters and digits.
function deriveCompact(s) { return s.replace(/[^A-Za-z0-9]/g, ''); }

function refreshAddForm() {
    if (addMode === 'add') {
        const compact = deriveCompact(addNameEl.value.trim());
        addOscEl.textContent = compact ? '/GoPattern/' + compact + '/' : '—';
        addSubmitBtn.disabled = !compact || !!addXhr;
    } else {
        addSubmitBtn.disabled = !addVideoFile || !!addXhr;
    }
}

function addError(text) {
    addErrorEl.textContent = text || '';
    addErrorEl.hidden = !text;
}

function resetAddForm() {
    addNameEl.value = '';
    addVideoFile = null;
    addFileEl.value = '';
    addFileNameEl.textContent = 'No file chosen';
    addPreviewEl.hidden = true;
    addPreviewEl.removeAttribute('src');
    addProgressEl.hidden = true;
    addProgressBar.style.width = '0';
    addError('');
}

function openAddModal() {
    addMode = 'add';
    videoTarget = null;
    resetAddForm();
    addModal.className = '';
    addTitle.textContent = 'Add pattern';
    addNameStatic.hidden = true;
    addSubmitBtn.textContent = 'Add pattern';
    refreshAddForm();
    addOverlay.hidden = false;
    addNameEl.focus();
}

function openVideoModal(p) {
    addMode = 'video';
    videoTarget = p;
    resetAddForm();
    addModal.className = 'mode-video';
    addTitle.textContent = (p.videoAvailable ? 'Change preview video' : 'Add preview video');
    addNameStatic.textContent = p.name;
    addNameStatic.hidden = false;
    addSubmitBtn.textContent = 'Save video';
    refreshAddForm();
    addOverlay.hidden = false;
}

function closeAddModal() {
    if (addXhr) { addXhr.abort(); addXhr = null; }
    if (addObjectUrl) { URL.revokeObjectURL(addObjectUrl); addObjectUrl = null; }
    addOverlay.hidden = true;
}

$('add-btn').addEventListener('click', openAddModal);
videoBtn.addEventListener('click', () => {
    const p = patterns.find(q => q.id === selectedId);
    if (p) openVideoModal(p);
});
addCancelBtn.addEventListener('click', closeAddModal);
addOverlay.addEventListener('pointerdown', e => { if (e.target === addOverlay) closeAddModal(); });
document.addEventListener('keydown', e => { if (e.key === 'Escape' && !addOverlay.hidden) closeAddModal(); });
addNameEl.addEventListener('input', () => { addError(''); refreshAddForm(); });

addPickBtn.addEventListener('click', () => addFileEl.click());
addFileEl.addEventListener('change', () => {
    addError('');
    const f = addFileEl.files && addFileEl.files[0];
    if (!f) { addVideoFile = null; addFileNameEl.textContent = 'No file chosen'; addPreviewEl.hidden = true; refreshAddForm(); return; }
    const ext = (f.name.split('.').pop() || '').toLowerCase();
    if (!ADD_EXTS.includes(ext)) {
        addVideoFile = null;
        addFileNameEl.textContent = 'No file chosen';
        addPreviewEl.hidden = true;
        addError('"' + f.name + '" is not a supported video — use one of: ' + ADD_EXTS.join(', '));
        refreshAddForm();
        return;
    }
    addVideoFile = f;
    addFileNameEl.textContent = f.name + ' (' + (f.size / 1048576).toFixed(1) + ' MB)';
    if (addObjectUrl) URL.revokeObjectURL(addObjectUrl);
    addObjectUrl = URL.createObjectURL(f);
    addPreviewEl.src = addObjectUrl;
    addPreviewEl.hidden = false;
    addPreviewEl.play().catch(() => {});
    if (addMode === 'add' && !addNameEl.value.trim()) {
        const base = f.name.replace(/\.[^.]+$/, '').replace(/[-_]+/g, ' ').trim();
        if (base) { addNameEl.value = base; }
    }
    refreshAddForm();
});

function uploadVideoFile(url, file, onDone) {
    const xhr = new XMLHttpRequest();
    addXhr = xhr;
    xhr.open('POST', url);
    xhr.setRequestHeader('Content-Type', (file && file.type) || 'application/octet-stream');
    xhr.upload.addEventListener('progress', e => {
        if (e.lengthComputable) addProgressBar.style.width = (e.loaded / e.total * 100) + '%';
    });
    xhr.addEventListener('load', () => {
        addXhr = null;
        let data = null;
        try { data = JSON.parse(xhr.responseText); } catch (e) {}
        onDone(xhr.status, data);
    });
    xhr.addEventListener('error', () => {
        addXhr = null;
        addProgressEl.hidden = true;
        addError('Upload failed - is the gallery server running?');
        refreshAddForm();
    });
    xhr.addEventListener('abort', () => { addXhr = null; });
    xhr.send(file);
}

function startUpload() {
    addProgressEl.hidden = false;
    addProgressBar.style.width = '0';
    addError('');
    refreshAddForm();
}

function uploadFailed(xhrStatus, data) {
    addProgressEl.hidden = true;
    addError((data && data.message) || 'Upload failed (' + xhrStatus + ')');
    refreshAddForm();
}

addSubmitBtn.addEventListener('click', () => {
    if (addXhr) return;
    if (addMode === 'add') {
        const name = addNameEl.value.trim();
        if (!name) return;
        const file = addVideoFile;
        const ext = file ? (file.name.split('.').pop() || '').toLowerCase() : '';
        startUpload();
        const qs = '?name=' + encodeURIComponent(name) + (file ? '&ext=' + encodeURIComponent(ext) : '');
        uploadVideoFile('/api/patterns' + qs, file || new Blob(), (status, data) => {
            if (status === 200 && data && data.ok && data.pattern) {
                const p = data.pattern;
                patterns.push({id: p.id, name: p.name, video: p.video, thumb: p.video, videoAvailable: p.videoAvailable});
                buildTiles(patterns);
                applyFavorites();
                closeAddModal();
                preview(patterns.find(q => q.id === p.id) || patterns[patterns.length - 1]);
                setStatus('Added "' + p.name + '" — tap it to send ' + (p.osc && p.osc.address ? p.osc.address : ''));
            } else {
                uploadFailed(status, data);
            }
        });
    } else {
        const p = videoTarget;
        const file = addVideoFile;
        if (!p || !file) return;
        const ext = (file.name.split('.').pop() || '').toLowerCase();
        startUpload();
        uploadVideoFile('/api/patterns/' + encodeURIComponent(p.id) + '/video?ext=' + encodeURIComponent(ext), file, (status, data) => {
            if (status === 200 && data && data.ok && data.pattern) {
                // Cache-bust so the browser refetches instead of serving the previous video from cache.
                const bust = data.pattern.video + '?v=' + Date.now();
                p.video = bust;
                p.thumb = bust;
                p.videoAvailable = true;
                buildTiles(patterns);
                applyFavorites();
                closeAddModal();
                preview(p);
                if (runningId === p.id) updateRunState();
                setStatus('Video updated for "' + p.name + '"');
            } else {
                uploadFailed(status, data);
            }
        });
    }
});
