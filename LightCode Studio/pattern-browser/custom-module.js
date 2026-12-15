// Open Stage Control custom module: LED pattern browser backend.
// Globals used (provided by Open Stage Control's custom-module sandbox, v1.31+):
//   nativeRequire, send, console, global, __dirname
// Lifecycle: init (server start) / reload (after auto-reload) -> start(); stop (server stop) / unload -> stopServer().

const fs = nativeRequire('fs')
const http = nativeRequire('http')
const path = nativeRequire('path')
const {Buffer} = nativeRequire('buffer')   // not a global in the custom-module vm sandbox
const {setTimeout, clearTimeout} = nativeRequire('timers')   // likewise not a sandbox global
const {URL} = nativeRequire('url')         // idem
const crypto = nativeRequire('crypto')

const TAG = '[pattern-browser]'
const MAX_BODY = 4096
const TIMELINES_MAX_BODY = 262144
const MAX_VIDEO_BYTES = 256 * 1024 * 1024
const VIDEO_EXTS = ['mp4', 'webm', 'mov', 'm4v']
const TL_ID_RE = /^[A-Za-z0-9_-]{1,40}$/
const CLIP_MIN_S = 1
const CLIP_MAX_S = 3600
const PUBLIC_DIR = path.join(__dirname, 'public')
const ID_RE = /^[A-Za-z0-9_-]+$/
const TYPES = {
    '.html': 'text/html; charset=utf-8',
    '.css': 'text/css; charset=utf-8',
    '.js': 'text/javascript; charset=utf-8',
    '.json': 'application/json; charset=utf-8',
    '.mp4': 'video/mp4',
    '.webm': 'video/webm',
    '.png': 'image/png',
    '.jpg': 'image/jpeg',
    '.svg': 'image/svg+xml',
    '.ico': 'image/x-icon',
}

// Typed OSC arguments: {type, value}. Plain JSON numbers are rejected on purpose
// (Open Stage Control would turn them into floats, never integers).
const ARG_CHECKS = {
    i: v => Number.isInteger(v) && v >= -2147483648 && v <= 2147483647,
    f: v => typeof v === 'number' && isFinite(v),
    d: v => typeof v === 'number' && isFinite(v),
    s: v => typeof v === 'string',
    T: v => v === undefined,
    F: v => v === undefined,
    N: v => v === undefined,
    I: v => v === undefined,
}

// state survives module reloads through the persistent `global` object so a stale server can always be closed
const state = global.__patternBrowser || (global.__patternBrowser = {server: null, sockets: new Set()})

let config = null
let patterns = []
let categoryAssign = {}   // pattern id -> [category names]; persisted in categories.json
let favorites = []   // persisted in favorites.json so they survive restarts and are shared by all clients
let timelines = []   // persisted in timelines.json

function log(...a) { console.log(TAG, ...a) }
function logError(...a) { console.error('(ERROR, PATTERN BROWSER)', ...a) }

function readJSON(file) {
    return JSON.parse(fs.readFileSync(path.join(__dirname, file), 'utf8').replace(/^\ufeff/, ''))
}

function validateArgs(args) {
    if (!Array.isArray(args)) return 'args must be an array'
    for (const [n, a] of args.entries()) {
        if (!a || typeof a !== 'object' || !ARG_CHECKS[a.type]) return `args[${n}] must be {"type": one of ${Object.keys(ARG_CHECKS).join('')}, "value": ...}`
        if (!ARG_CHECKS[a.type](a.value)) return `args[${n}]: invalid value for OSC type "${a.type}"`
    }
    return null
}

function loadConfig() {
    config = readJSON('config.json')
    const h = config.http || {}
    config.http = {host: h.host || '127.0.0.1', port: Number.isInteger(h.port) ? h.port : 3000}
    config.allowedHosts = (config.allowedHosts || []).map(s => String(s).toLowerCase())
    config.allowedOrigins = (config.allowedOrigins || []).map(s => String(s).toLowerCase())
    config.categories = Array.isArray(config.categories) && config.categories.length ? config.categories.map(String) : ['Slow', 'Medium', 'Fast', 'Audio']
    config.osc = config.osc || {}

    const list = readJSON('patterns.json')
    if (!Array.isArray(list)) throw new Error('patterns.json must contain an array')
    patterns = []
    for (const p of list) {
        const problem = !p || typeof p !== 'object' ? 'not an object'
            : !ID_RE.test(p.id || '') ? 'invalid "id" (allowed: letters, digits, _ and -)'
            : patterns.some(q => q.id === p.id) ? 'duplicate id'
            : typeof p.name !== 'string' || !p.name ? 'missing "name"'
            : typeof p.video !== 'string' || p.video[0] !== '/' ? '"video" must be a URL path like /previews/File.mp4'
            : !p.osc || typeof p.osc.address !== 'string' || p.osc.address[0] !== '/' ? '"osc.address" must start with "/"'
            : validateArgs(p.osc.args === undefined ? [] : p.osc.args)
        if (problem) logError(`patterns.json: skipping entry ${JSON.stringify(p && p.id)}: ${problem}`)
        else patterns.push({...p, osc: {address: p.osc.address, args: p.osc.args || []}})
    }
}

function loadFavorites() {
    try { favorites = readJSON('favorites.json').filter(id => patterns.some(p => p.id === id)) } catch (e) { favorites = [] }
}

function loadCategories() {
    try { categoryAssign = cleanAssign(readJSON('categories.json')) } catch (e) { categoryAssign = {} }
}

function loadTimelines() {
    try {
        const data = readJSON('timelines.json')
        timelines = cleanTimelines(Array.isArray(data) ? data : data.timelines)
    } catch (e) { timelines = [] }
}

// Normalizes a timelines list: drops anything that does not match the stored shape,
// clamps clip durations, and removes clips whose pattern no longer exists.
function cleanTimelines(list) {
    if (!Array.isArray(list)) return []
    const seen = new Set()
    const out = []
    for (const t of list) {
        if (out.length >= 50) break
        if (!t || typeof t !== 'object' || !TL_ID_RE.test(t.id || '') || seen.has(t.id)) continue
        seen.add(t.id)
        const clips = []
        if (Array.isArray(t.clips)) {
            const clipIds = new Set()
            for (const c of t.clips) {
                if (clips.length >= 200) break
                if (!c || typeof c !== 'object' || !TL_ID_RE.test(c.id || '') || clipIds.has(c.id)) continue
                if (!patterns.some(p => p.id === c.patternId)) continue
                clipIds.add(c.id)
                const s = Number(c.seconds)
                clips.push({id: c.id, patternId: c.patternId, seconds: Number.isFinite(s) ? Math.round(Math.min(Math.max(s, CLIP_MIN_S), CLIP_MAX_S) * 10) / 10 : 10})
            }
        }
        out.push({id: t.id, name: String(t.name ?? '').slice(0, 60), loop: t.loop !== false, clips})
    }
    return out
}

function handleTimelines(req, res) {
    if (req.method === 'GET') return sendJSON(res, 200, {timelines: cleanTimelines(timelines)})
    withJSONBody(req, res, data => {
        if (!data || !Array.isArray(data.timelines)) return sendJSON(res, 400, {ok: false, error: 'invalid_request', message: 'Expected {"timelines": [...]}'})
        const next = cleanTimelines(data.timelines)
        const file = path.join(__dirname, 'timelines.json')
        try {
            fs.writeFileSync(file + '.tmp', JSON.stringify({timelines: next}, null, 2) + '\n')
            fs.renameSync(file + '.tmp', file)
        } catch (e) {
            logError('could not save timelines.json:', e.message)
            return sendJSON(res, 500, {ok: false, error: 'save_failed', message: 'Could not save timelines.json'})
        }
        timelines = next
        sendJSON(res, 200, {ok: true, timelines: next})
    }, TIMELINES_MAX_BODY)
}

function cleanAssign(a) {
    const out = {}
    if (!a || typeof a !== 'object' || Array.isArray(a)) return out
    for (const [id, list] of Object.entries(a)) {
        if (!patterns.some(p => p.id === id) || !Array.isArray(list)) continue
        const c = [...new Set(list)].filter(x => config.categories.includes(x))
        if (c.length) out[id] = c
    }
    return out
}

function handleCategories(req, res) {
    if (req.method === 'GET') return sendJSON(res, 200, {categories: config.categories, assignments: cleanAssign(categoryAssign)})
    withJSONBody(req, res, data => {
        if (!data || !data.assignments || typeof data.assignments !== 'object' || Array.isArray(data.assignments)) return sendJSON(res, 400, {ok: false, error: 'invalid_request', message: 'Expected {"assignments": {"<pattern id>": ["<category>", ...]}}'})
        const next = cleanAssign(data.assignments)
        const file = path.join(__dirname, 'categories.json')
        try {
            fs.writeFileSync(file + '.tmp', JSON.stringify(next, null, 2) + '\n')
            fs.renameSync(file + '.tmp', file)
        } catch (e) {
            logError('could not save categories.json:', e.message)
            return sendJSON(res, 500, {ok: false, error: 'save_failed', message: 'Could not save categories.json'})
        }
        categoryAssign = next
        sendJSON(res, 200, {ok: true, categories: config.categories, assignments: next})
    })
}

function handleFavorites(req, res) {
    if (req.method === 'GET') return sendJSON(res, 200, {favorites: favorites.filter(id => patterns.some(p => p.id === id))})
    withJSONBody(req, res, data => {
        if (!data || !Array.isArray(data.favorites) || !data.favorites.every(id => typeof id === 'string')) return sendJSON(res, 400, {ok: false, error: 'invalid_request', message: 'Expected {"favorites": ["<pattern id>", ...]}'})
        const next = [...new Set(data.favorites)].filter(id => patterns.some(p => p.id === id))
        const file = path.join(__dirname, 'favorites.json')
        try {
            fs.writeFileSync(file + '.tmp', JSON.stringify(next, null, 2) + '\n')
            fs.renameSync(file + '.tmp', file)
        } catch (e) {
            logError('could not save favorites.json:', e.message)
            return sendJSON(res, 500, {ok: false, error: 'save_failed', message: 'Could not save favorites.json'})
        }
        favorites = next
        sendJSON(res, 200, {ok: true, favorites})
    })
}

// Returns {missing: [...]} describing what must still be configured before OSC can be sent.
function oscDestination() {
    const {host, port} = config.osc
    const missing = []
    if (typeof host !== 'string' || !/^[A-Za-z0-9._-]+$/.test(host)) missing.push('osc.host')  // no ":" allowed: send() would split it as host:port
    if (!Number.isInteger(port) || port < 1 || port > 65535) missing.push('osc.port')
    return {host, port, missing}
}

// ---- helpers ---------------------------------------------------------------

function sendJSON(res, status, body, extra) {
    const data = JSON.stringify(body)
    res.writeHead(status, {'Content-Type': 'application/json; charset=utf-8', 'Content-Length': Buffer.byteLength(data), 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff', ...extra})
    res.end(data)
}

function resolvePublic(urlPath) {
    let rel
    try { rel = decodeURIComponent(urlPath) } catch (e) { return null }
    if (rel.includes('\0') || rel.includes('\\')) return null
    const file = path.join(PUBLIC_DIR, path.normalize('/' + rel))
    if (file !== PUBLIC_DIR && !file.startsWith(PUBLIC_DIR + path.sep)) return null
    try {
        const real = fs.realpathSync(file)   // blocks symlinks pointing outside public/
        if (!real.startsWith(fs.realpathSync(PUBLIC_DIR) + path.sep)) return null
        return fs.statSync(real).isFile() ? real : null
    } catch (e) { return null }
}

function hostnameOf(hostHeader) {
    const m = /^(\[[^\]]+\]|[^:]+)(?::(\d+))?$/.exec(hostHeader || '')
    return m ? {name: m[1].toLowerCase(), port: m[2] ? Number(m[2]) : 80} : null
}

// DNS-rebinding guard: only loopback names, IP literals, or configured names may be used to reach us.
function hostAllowed(req) {
    const h = hostnameOf(req.headers.host)
    if (!h || h.port !== config.http.port) return false
    return h.name === 'localhost' || h.name === '[::1]' || /^\d{1,3}(\.\d{1,3}){3}$/.test(h.name) || config.allowedHosts.includes(h.name)
}

function originAllowed(req) {
    const site = req.headers['sec-fetch-site']
    if (site && site !== 'same-origin' && site !== 'none') return false
    const origin = req.headers.origin
    if (!origin) return true  // non-browser clients (curl, scripts) send no Origin
    const o = origin.toLowerCase()
    return o === 'http://' + String(req.headers.host).toLowerCase() || config.allowedOrigins.includes(o)
}

// ---- static files ----------------------------------------------------------

function serveFile(req, res, file) {
    const {size, mtime} = fs.statSync(file)
    const ext = path.extname(file).toLowerCase()
    const etag = `W/"${size.toString(16)}-${Math.floor(mtime.getTime()).toString(16)}"`
    const headers = {'Content-Type': TYPES[ext] || 'application/octet-stream', 'Accept-Ranges': 'bytes', 'Cache-Control': ext === '.mp4' || ext === '.webm' ? 'public, max-age=600' : 'no-cache', 'ETag': etag, 'Last-Modified': mtime.toUTCString(), 'X-Content-Type-Options': 'nosniff'}
    if (!req.headers.range && (req.headers['if-none-match'] === etag)) {   // revalidation hit: skip re-sending the video/page
        res.writeHead(304, headers)
        return res.end()
    }
    let start = 0, end = size - 1, status = 200
    const range = req.headers.range
    if (range) {
        const m = /^bytes=(\d*)-(\d*)$/.exec(range.trim())   // multi-range requests fall through and get the full file
        if (m && (m[1] || m[2])) {
            if (m[1]) { start = Number(m[1]); end = m[2] ? Math.min(Number(m[2]), size - 1) : size - 1 }
            else { start = Math.max(size - Number(m[2]), 0) }  // suffix range: last N bytes
            if (start >= size || start > end) {
                res.writeHead(416, {...headers, 'Content-Range': `bytes */${size}`})
                return res.end()
            }
            status = 206
            headers['Content-Range'] = `bytes ${start}-${end}/${size}`
        }
    }
    headers['Content-Length'] = size ? end - start + 1 : 0
    res.writeHead(status, headers)
    if (req.method === 'HEAD' || !size) return res.end()
    const stream = fs.createReadStream(file, {start, end})
    stream.on('error', () => res.destroy())
    res.on('close', () => stream.destroy())
    stream.pipe(res)
}

// ---- API -------------------------------------------------------------------

// Shared POST plumbing: content-type, origin and size checks, then JSON parsing; calls handler(data) on success.
function withJSONBody(req, res, handler, maxBody = MAX_BODY) {
    if (!/^application\/json\b/i.test(req.headers['content-type'] || '')) return sendJSON(res, 415, {ok: false, error: 'unsupported_media_type', message: 'Content-Type must be application/json'})
    if (!originAllowed(req)) return sendJSON(res, 403, {ok: false, error: 'forbidden_origin', message: 'Cross-origin request rejected'})
    if (Number(req.headers['content-length']) > maxBody) { res.setHeader('Connection', 'close'); return sendJSON(res, 413, {ok: false, error: 'payload_too_large', message: 'Request body too large'}) }

    let body = '', size = 0, done = false
    req.on('data', chunk => {
        size += chunk.length
        if (done) return
        if (size > maxBody) {
            done = true
            res.setHeader('Connection', 'close')
            sendJSON(res, 413, {ok: false, error: 'payload_too_large', message: 'Request body too large'})
            res.once('finish', () => req.destroy())   // destroy after the response has flushed, not before
            return
        }
        body += chunk
    })
    req.on('end', () => {
        if (done) return
        done = true
        let data
        try { data = JSON.parse(body) } catch (e) { return sendJSON(res, 400, {ok: false, error: 'invalid_json', message: 'Body is not valid JSON'}) }
        handler(data)
    })
}

// ---- adding patterns ---------------------------------------------------------

// Ids of in-flight uploads, so two simultaneous uploads of the same name can't collide.
const reservedIds = new Set()

// The OSC name for a pattern is its label reduced to letters and digits:
// "My Cool Pattern!" -> "MyCoolPattern" -> /GoPattern/MyCoolPattern/
function compactName(name) {
    return String(name).replace(/[^A-Za-z0-9]/g, '')
}

function allocId(base) {
    let id = base, n = 1
    while (patterns.some(p => p.id === id) || reservedIds.has(id)) id = base + '-' + (++n)
    reservedIds.add(id)
    return id
}

// Streams a request body to a temp file next to finalFile, enforcing the size cap.
// Calls done(result) exactly once. result is one of:
//   {size, tmpFile}            success — the caller must rename or delete tmpFile
//   {status, error, message}   failure — tmp file already removed; the caller may respond
//   {aborted: true}            client disconnected mid-upload — cleaned up; do NOT respond
function receiveVideo(req, finalFile, done) {
    const tmpFile = finalFile + '.tmp-' + Math.random().toString(36).slice(2, 10)
    let size = 0, settled = false
    const fail = (status, error, message) => {
        if (settled) return
        settled = true
        try { fs.unlinkSync(tmpFile) } catch (e) {}
        done({status, error, message})
    }
    let ws
    try {
        fs.mkdirSync(path.dirname(finalFile), {recursive: true})
        ws = fs.createWriteStream(tmpFile)
    } catch (e) {
        return fail(500, 'write_failed', 'Could not open the preview file for writing: ' + e.message)
    }
    ws.on('error', () => fail(500, 'write_failed', 'Could not write the video file'))
    req.on('data', chunk => {
        size += chunk.length
        if (size > MAX_VIDEO_BYTES) {
            req.unpipe(ws)
            ws.destroy()
            fail(413, 'payload_too_large', 'Video file too large (max 256 MB)')
        }
    })
    // Client gave up mid-upload (req.complete is false when the body never fully arrived): drop the partial file.
    req.on('close', () => {
        if (!settled && !req.complete) {
            settled = true
            ws.destroy()
            try { fs.unlinkSync(tmpFile) } catch (e) {}
            done({aborted: true})
        }
    })
    req.pipe(ws)
    ws.on('finish', () => {
        if (settled) return
        settled = true
        done({size, tmpFile})
    })
}

// Reads patterns.json fresh and writes it with mut(raw) applied, so entries this server
// would skip at load are not silently dropped. Returns true on success.
function updatePatternsFile(mut) {
    let raw
    try { raw = readJSON('patterns.json') } catch (e) { return false }
    if (!Array.isArray(raw)) return false
    mut(raw)
    const file = path.join(__dirname, 'patterns.json')
    try {
        fs.writeFileSync(file + '.tmp', JSON.stringify(raw, null, 2) + '\n')
        fs.renameSync(file + '.tmp', file)
    } catch (e) { return false }
    return true
}

function extOf(url) {
    return String(url.searchParams.get('ext') || '').toLowerCase().replace(/^\./, '')
}

// POST /api/patterns?name=<label>[&ext=<mp4|webm|mov|m4v>] with optional raw video bytes as body.
// Streams any body to public/previews/<id>.<ext>, then appends the pattern to patterns.json.
// With an empty body the pattern is created without a video; one can be uploaded later.
function handleAddPattern(req, res, url) {
    if (!originAllowed(req)) return sendJSON(res, 403, {ok: false, error: 'forbidden_origin', message: 'Cross-origin request rejected'})
    const name = String(url.searchParams.get('name') || '').trim().slice(0, 60)
    const compact = compactName(name)
    if (!name || !compact) return sendJSON(res, 400, {ok: false, error: 'invalid_name', message: 'Name must contain at least one letter or digit'})
    const extParam = extOf(url)
    if (extParam && !VIDEO_EXTS.includes(extParam)) return sendJSON(res, 400, {ok: false, error: 'invalid_ext', message: 'Video must be one of: ' + VIDEO_EXTS.join(', ')})
    const ext = extParam || 'mp4'

    const id = allocId(compact)
    const fileName = id + '.' + ext
    const finalFile = path.join(PUBLIC_DIR, 'previews', fileName)
    receiveVideo(req, finalFile, result => {
        reservedIds.delete(id)
        if (result.aborted) return
        if (result.error) return sendJSON(res, result.status, {ok: false, error: result.error, message: result.message})
        const hasVideo = result.size > 0
        if (hasVideo) {
            try { fs.renameSync(result.tmpFile, finalFile) } catch (e) {
                try { fs.unlinkSync(result.tmpFile) } catch (e2) {}
                return sendJSON(res, 500, {ok: false, error: 'write_failed', message: 'Could not store the video file: ' + e.message})
            }
        } else {
            try { fs.unlinkSync(result.tmpFile) } catch (e) {}
        }
        const address = '/GoPattern/' + compact + '/'
        const entry = {id, name, video: '/previews/' + fileName, osc: {address, args: []}}
        if (!updatePatternsFile(raw => raw.push(entry))) {
            if (hasVideo) try { fs.unlinkSync(finalFile) } catch (e) {}
            return sendJSON(res, 500, {ok: false, error: 'save_failed', message: 'Could not save patterns.json'})
        }
        patterns.push({id, name, video: entry.video, osc: {address, args: []}})
        log(`added pattern ${id} "${name}" -> ${address}${hasVideo ? ` (${(result.size / 1048576).toFixed(1)} MB)` : ' (no video yet)'}`)
        sendJSON(res, 200, {ok: true, pattern: {id, name, video: entry.video, videoAvailable: hasVideo, osc: {address, args: []}}})
    })
}

// POST /api/patterns/<id>/video?ext=<mp4|webm|mov|m4v> with the raw video bytes as body.
// Adds or replaces the preview video of an existing pattern. Any thumb is dropped because
// it would show the old video; the tile falls back to the full video.
function handlePatternVideo(req, res, url, id) {
    if (!originAllowed(req)) return sendJSON(res, 403, {ok: false, error: 'forbidden_origin', message: 'Cross-origin request rejected'})
    const pattern = patterns.find(p => p.id === id)
    if (!pattern) return sendJSON(res, 404, {ok: false, error: 'unknown_pattern', message: `Unknown pattern id "${id}"`})
    const ext = extOf(url)
    if (!VIDEO_EXTS.includes(ext)) return sendJSON(res, 400, {ok: false, error: 'invalid_ext', message: 'Video must be one of: ' + VIDEO_EXTS.join(', ')})

    const fileName = id + '.' + ext
    const video = '/previews/' + fileName
    const finalFile = path.join(PUBLIC_DIR, 'previews', fileName)
    receiveVideo(req, finalFile, result => {
        if (result.aborted) return
        if (result.error) return sendJSON(res, result.status, {ok: false, error: result.error, message: result.message})
        if (!result.size) {
            try { fs.unlinkSync(result.tmpFile) } catch (e) {}
            return sendJSON(res, 400, {ok: false, error: 'empty_video', message: 'No video data received'})
        }
        try { fs.renameSync(result.tmpFile, finalFile) } catch (e) {
            try { fs.unlinkSync(result.tmpFile) } catch (e2) {}
            return sendJSON(res, 500, {ok: false, error: 'write_failed', message: 'Could not store the video file: ' + e.message})
        }
        // Retire the previous video file if it is a different previews/ file no other pattern uses.
        const oldVideo = pattern.video
        if (!updatePatternsFile(raw => {
            let e = raw.find(q => q && q.id === id)
            if (!e) { e = {id, name: pattern.name, osc: pattern.osc}; raw.push(e) }
            e.video = video
            delete e.thumb
        })) {
            try { fs.unlinkSync(finalFile) } catch (e) {}
            return sendJSON(res, 500, {ok: false, error: 'save_failed', message: 'Could not save patterns.json'})
        }
        pattern.video = video
        delete pattern.thumb
        if (oldVideo && oldVideo !== video && /^\/previews\/[^/\\]+$/.test(oldVideo) && !patterns.some(p => p.video === oldVideo || p.thumb === oldVideo)) {
            try { fs.unlinkSync(path.join(PUBLIC_DIR, oldVideo)) } catch (e) {}
        }
        log(`video for ${id} -> ${video} (${(result.size / 1048576).toFixed(1)} MB)`)
        sendJSON(res, 200, {ok: true, pattern: {id, name: pattern.name, video, videoAvailable: true}})
    })
}

// ---- pixlite devices -----------------------------------------------------------
// Implements the documented PixLite Mk3 HTTP API v1.9 client: GET /ver is unauthenticated,
// everything else is POST /v1.<minor>/?user=admin&auth=<base64url-sha256-password> with a
// JSON body {"req": <name>, "params": {...}} answered by {"resp": <name>, "result": {...}}
// or {"err": {"code", "msg"}}. Reads are serialized per device, one outstanding request.

const PIX_HOST_RE = /^[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?$/
const PIX_MAX_DEVICES = 12
const PIX_POLL_MS = 2000
const PIX_TIMEOUT_MS = 3000
const PIX_MAX_RESPONSE = 1048576
// The map lives in the persistent global state so a module reload can stop the previous
// incarnation's pollers — otherwise their timers would keep firing with no way to stop them.
if (state.pixDevices) {
    for (const dev of state.pixDevices.values()) {
        if (dev.timer) { clearTimeout(dev.timer); dev.timer = null }
    }
    state.pixDevices.clear()
}
const pixDevices = state.pixDevices || (state.pixDevices = new Map())   // ip -> device object

function pixAuthHash(password) {
    return crypto.createHash('sha256').update(String(password || '')).digest('base64url')
}

// Errors must never leak the credential-bearing URL back to clients.
function pixError(dev, message) {
    return String(message).replace(/auth=[^\s&]+/gi, 'auth=[redacted]').split(dev.auth).join('[redacted]').slice(0, 200)
}

// One HTTP exchange with a device. GET /ver when body is null, else POST to the API path.
function pixExchange(dev, body) {
    return new Promise((resolve, reject) => {
        const apiPath = `/v1.${dev.minor}/?user=admin&auth=${dev.auth}`
        const req = http.request({
            host: dev.ip,
            port: dev.port,
            path: body ? apiPath : '/ver',
            method: body ? 'POST' : 'GET',
            headers: body ? {'Content-Type': 'application/json', 'Connection': 'close'} : {'Connection': 'close'},
        }, res => {
            const chunks = []
            let bytes = 0
            res.on('data', chunk => {
                bytes += chunk.length
                if (bytes > PIX_MAX_RESPONSE) { req.destroy(new Error('response too large')); return }
                chunks.push(chunk)
            })
            res.on('error', () => reject(new Error('incomplete response')))
            res.on('end', () => {
                if (res.statusCode === 401 || res.statusCode === 403) return reject(Object.assign(new Error('authentication failed — check the password'), {authFailed: true}))
                if (res.statusCode !== 200) return reject(new Error(`HTTP ${res.statusCode}`))
                let data
                try { data = JSON.parse(Buffer.concat(chunks).toString('utf8')) } catch (e) { return reject(new Error('malformed response')) }
                if (!data || typeof data !== 'object' || Array.isArray(data)) return reject(new Error('malformed response'))
                if (body) {
                    if (data.resp !== body.req) return reject(new Error('mismatched response'))
                    if (data.err !== undefined) {
                        const err = data.err && typeof data.err === 'object' ? data.err : {}
                        const e = new Error(typeof err.msg === 'string' ? err.msg : `device rejected ${body.req}`)
                        e.code = typeof err.code === 'number' ? err.code : undefined
                        return reject(e)
                    }
                }
                resolve(data)
            })
        })
        const deadline = setTimeout(() => req.destroy(new Error('request timeout')), PIX_TIMEOUT_MS)
        req.once('close', () => clearTimeout(deadline))
        req.on('error', e => reject(new Error(/timeout/.test(e.message) ? 'connection timed out' : 'connection failed')))
        req.end(body ? JSON.stringify(body) : undefined)
    })
}

// Serialize every exchange per device: the API expects one outstanding request per controller.
function pixSerialized(dev, fn) {
    const op = dev.queue.then(fn, fn)
    dev.queue = op.then(() => undefined, () => undefined)
    return op
}

function pixRequest(dev, reqName, params) {
    return pixSerialized(dev, () => pixExchange(dev, {req: reqName, params}).then(data => {
        const result = data.result
        if (!result || typeof result !== 'object') throw new Error('invalid result object')
        return result
    }))
}

// Validates the /ver response and negotiates the API minor version. Throws for non-PixLite answers.
function pixVerifyVersion(ver) {
    if (!ver || typeof ver.prodName !== 'string' || !ver.prodName) throw new Error('not a PixLite controller')
    const supported = (Array.isArray(ver.apiVer) ? ver.apiVer : []).find(v => v && v.maj === 'v1')
    const range = supported && Array.isArray(supported.min) ? supported.min : []
    const [low, high] = range
    if (!Number.isInteger(low) || !Number.isInteger(high) || low > 9 || high < 9) {
        throw new Error('controller does not support API v1.9 — firmware v3.15.0 or newer is required')
    }
    return {
        model: ver.prodName,
        name: typeof ver.nickname === 'string' ? ver.nickname : '',
        firmware: typeof ver.fwVer === 'string' ? ver.fwVer : '',
        minor: Math.min(high, 9),
    }
}

// First-contact sequence: /ver, then constants. Fills dev.info/dev.constant or throws.
async function pixInitialize(dev) {
    const ver = await pixSerialized(dev, () => pixExchange(dev, null))
    const info = pixVerifyVersion(ver)
    dev.minor = info.minor
    dev.info = {nickname: info.name, model: info.model, firmware: info.firmware, api: `v1.${info.minor}`}
    try {
        const result = await pixRequest(dev, 'constantRead', {path: ['dev', 'ver']})
        dev.constant = result.constant && typeof result.constant === 'object' ? result.constant : {}
    } catch (e) {
        // Only API-level "optional read denied" is tolerable here (codes 3/10/11/12); auth and
        // transport failures mean every later request will fail too, so initialization must fail.
        if (![3, 10, 11, 12].includes(e.code)) throw e
        dev.constant = {}
    }
}

async function pixPollOnce(dev) {
    if (!dev.info) await pixInitialize(dev)
    const status = await pixRequest(dev, 'statusRead', {path: ['']})
    dev.status = status.status && typeof status.status === 'object' ? status.status : {}
    const stats = await pixRequest(dev, 'statisticRead', {path: ['dev.temp', 'dev.bankVolt', 'dev.cpu', 'pixPwrOuts', 'pixData', 'diag']})
    dev.statistics = stats.statistic && typeof stats.statistic === 'object' ? stats.statistic : {}
}

// Poll loop: never overlaps itself; the next tick is scheduled only after the current one settles.
function pixSchedule(dev, delay) {
    if (!dev.timer) return
    dev.timer = setTimeout(() => pixTick(dev), delay)
}

async function pixTick(dev) {
    if (!dev.timer) return
    try {
        await pixPollOnce(dev)
        dev.connected = true
        dev.error = null
        dev.authFailed = false
        dev.updatedAt = Date.now()
    } catch (e) {
        dev.connected = false
        dev.error = pixError(dev, e.message || 'poll failed')
        if (e.authFailed) dev.authFailed = true
    }
    pixSchedule(dev, PIX_POLL_MS)
}

function pixStart(dev) {
    if (dev.timer) return
    dev.timer = setTimeout(() => pixTick(dev), 0)
}

function pixStop(dev) {
    if (dev.timer) { clearTimeout(dev.timer); dev.timer = null }
}

function pixSummary(dev) {
    return {
        ip: dev.ip,
        nickname: dev.info ? dev.info.nickname : '',
        model: dev.info ? dev.info.model : '',
        connected: dev.connected,
        error: dev.error,
        authFailed: !!dev.authFailed,
        updatedAt: dev.updatedAt || 0,
    }
}

function pixComposite(dev) {
    return {
        ...pixSummary(dev),
        info: dev.info,
        constant: dev.constant,
        statistics: dev.statistics || null,
        status: dev.status || null,
    }
}

function pixSave() {
    const list = [...pixDevices.values()].map(d => ({ip: d.ip, auth: d.auth}))
    const file = path.join(__dirname, 'pixlite.json')
    try {
        fs.writeFileSync(file + '.tmp', JSON.stringify({devices: list}, null, 2) + '\n')
        fs.renameSync(file + '.tmp', file)
    } catch (e) {
        logError('could not save pixlite.json:', e.message)
    }
}

function pixLoad() {
    let list
    try { list = readJSON('pixlite.json') } catch (e) { return }
    for (const entry of Array.isArray(list) ? list : list.devices || []) {
        if (!entry || typeof entry.ip !== 'string' || !PIX_HOST_RE.test(entry.ip) || pixDevices.has(entry.ip)) continue
        if (typeof entry.auth !== 'string') continue
        const dev = {
            ip: entry.ip, auth: entry.auth, minor: 9, port: state.pixTestPort || 80,
            info: null, constant: null, statistics: null, status: null,
            connected: false, error: null, authFailed: false, updatedAt: 0,
            queue: Promise.resolve(), timer: null,
        }
        pixDevices.set(dev.ip, dev)
        pixStart(dev)
    }
}

function pixAddDevice(ip, password) {
    if (pixDevices.size >= PIX_MAX_DEVICES) throw Object.assign(new Error(`at most ${PIX_MAX_DEVICES} devices`), {clientError: true})
    const dev = {
        ip, auth: pixAuthHash(password), minor: 9, port: state.pixTestPort || 80,
        info: null, constant: null, statistics: null, status: null,
        connected: false, error: null, authFailed: false, updatedAt: 0,
        queue: Promise.resolve(), timer: null,
    }
    return pixInitialize(dev).then(() => {
        pixDevices.set(ip, dev)
        dev.connected = true
        dev.updatedAt = Date.now()
        pixSave()
        pixStart(dev)
        return dev
    })
}

function handlePixDevices(req, res) {
    if (req.method === 'GET') {
        return sendJSON(res, 200, {devices: [...pixDevices.values()].map(pixSummary)})
    }
    if (req.method !== 'POST') return sendJSON(res, 405, {ok: false, error: 'method_not_allowed'}, {Allow: 'GET, POST'})
    withJSONBody(req, res, data => {
        if (!data || typeof data.ip !== 'string') return sendJSON(res, 400, {ok: false, error: 'invalid_request', message: 'Expected {"ip": "<address>", "password": "<optional>"}'})
        const ip = data.ip.trim().toLowerCase()
        if (!PIX_HOST_RE.test(ip) || ip.length > 253) return sendJSON(res, 400, {ok: false, error: 'invalid_ip', message: 'Enter an IPv4 address or hostname without a URL or port'})
        if (pixDevices.has(ip)) return sendJSON(res, 409, {ok: false, error: 'duplicate', message: `${ip} is already connected`})
        if (data.password !== undefined && typeof data.password !== 'string') return sendJSON(res, 400, {ok: false, error: 'invalid_request', message: '"password" must be a string'})
        pixAddDevice(ip, data.password).then(dev => {
            sendJSON(res, 200, {ok: true, device: pixSummary(dev)})
        }).catch(e => {
            const msg = pixError({auth: pixAuthHash(data.password)}, e.message || 'could not reach the controller')
            sendJSON(res, 502, {ok: false, error: 'connect_failed', message: `Could not use controller at ${ip}: ${msg}`})
        })
    })
}

function handlePixDevice(req, res, ip, tail) {
    const dev = pixDevices.get(ip)
    if (!dev) return sendJSON(res, 404, {ok: false, error: 'unknown_device', message: `No device ${ip}`})
    if (tail === 'status') {
        if (req.method !== 'GET' && req.method !== 'HEAD') return sendJSON(res, 405, {ok: false, error: 'method_not_allowed'}, {Allow: 'GET, HEAD'})
        return sendJSON(res, 200, pixComposite(dev))
    }
    if (tail === '') {
        if (req.method !== 'DELETE') return sendJSON(res, 405, {ok: false, error: 'method_not_allowed'}, {Allow: 'DELETE'})
        if (!originAllowed(req)) return sendJSON(res, 403, {ok: false, error: 'forbidden_origin', message: 'Cross-origin request rejected'})
        pixStop(dev)
        pixDevices.delete(ip)
        pixSave()
        return sendJSON(res, 200, {ok: true})
    }
    sendJSON(res, 404, {ok: false, error: 'not_found'})
}

function handleSelect(req, res) {
    withJSONBody(req, res, data => {
        if (!data || typeof data.id !== 'string') return sendJSON(res, 400, {ok: false, error: 'invalid_request', message: 'Expected {"id": "<pattern id>"}'})
        const pattern = patterns.find(p => p.id === data.id)
        if (!pattern) return sendJSON(res, 404, {ok: false, error: 'unknown_pattern', message: `Unknown pattern id "${data.id}"`})
        const dest = oscDestination()
        if (dest.missing.length) {
            logError(`select ${pattern.id}: OSC destination not configured (${dest.missing.join(', ')} in config.json); nothing sent`)
            return sendJSON(res, 503, {ok: false, error: 'osc_not_configured', message: `OSC destination not configured: set ${dest.missing.join(' and ')} in config.json and restart`, missing: dest.missing})
        }
        const {address, args} = pattern.osc
        try {
            send(dest.host, dest.port, address, ...args.map(a => ({...a})))
        } catch (e) {
            logError(`select ${pattern.id}: send() threw:`, e)
            return sendJSON(res, 500, {ok: false, error: 'send_failed', message: 'Open Stage Control send() failed; see the launcher console'})
        }
        log(`select ${pattern.id} -> udp ${dest.host}:${dest.port} ${address} args=[${args.map(a => a.type).join(',')}]`)
        sendJSON(res, 200, {ok: true, id: pattern.id, address, argTypes: args.map(a => a.type), note: 'Handed to Open Stage Control send(); UDP delivery is not acknowledged'})
    })
}

function handle(req, res) {
    let url
    try { url = new URL(req.url, 'http://x') } catch (e) { return sendJSON(res, 400, {ok: false, error: 'bad_url'}) }
    const pathname = url.pathname
    if (!hostAllowed(req)) logError(`rejected request with Host "${req.headers.host}" from ${req.socket.remoteAddress}; add the hostname (lowercase, no port) to allowedHosts in config.json`)
    if (!hostAllowed(req)) return sendJSON(res, 403, {ok: false, error: 'forbidden_host', message: 'Host header not allowed; see allowedHosts in config.json'})

    if (pathname === '/api/pixlite/devices') return handlePixDevices(req, res)
    const pixMatch = /^\/api\/pixlite\/devices\/([a-z0-9](?:[a-z0-9.-]*[a-z0-9])?)(?:\/(status))?$/.exec(pathname)
    if (pixMatch) return handlePixDevice(req, res, pixMatch[1], pixMatch[2] || '')
    if (pathname === '/api/select-pattern') {
        if (req.method !== 'POST') return sendJSON(res, 405, {ok: false, error: 'method_not_allowed'}, {Allow: 'POST'})
        return handleSelect(req, res)
    }
    if (pathname === '/api/patterns' && req.method === 'POST') return handleAddPattern(req, res, url)
    if (pathname.startsWith('/api/patterns/')) {
        const m = /^\/api\/patterns\/([A-Za-z0-9_-]+)\/video$/.exec(pathname)
        if (!m) return sendJSON(res, 404, {ok: false, error: 'not_found'})
        if (req.method !== 'POST') return sendJSON(res, 405, {ok: false, error: 'method_not_allowed'}, {Allow: 'POST'})
        return handlePatternVideo(req, res, url, m[1])
    }
    if (pathname === '/api/categories') {
        if (req.method !== 'GET' && req.method !== 'POST') return sendJSON(res, 405, {ok: false, error: 'method_not_allowed'}, {Allow: 'GET, POST'})
        return handleCategories(req, res)
    }
    if (pathname === '/api/timelines') {
        if (req.method !== 'GET' && req.method !== 'POST') return sendJSON(res, 405, {ok: false, error: 'method_not_allowed'}, {Allow: 'GET, POST'})
        return handleTimelines(req, res)
    }
    if (pathname === '/api/favorites') {
        if (req.method !== 'GET' && req.method !== 'POST') return sendJSON(res, 405, {ok: false, error: 'method_not_allowed'}, {Allow: 'GET, POST'})
        return handleFavorites(req, res)
    }
    if (req.method !== 'GET' && req.method !== 'HEAD') return sendJSON(res, 405, {ok: false, error: 'method_not_allowed'}, {Allow: 'GET, HEAD'})

    if (pathname === '/api/patterns') {
        return sendJSON(res, 200, patterns.map(p => ({id: p.id, name: p.name, video: p.video, thumb: p.thumb || p.video, videoAvailable: !!resolvePublic(p.video)})))
    }
    if (pathname === '/api/health') {
        return sendJSON(res, 200, {ok: true, patterns: patterns.length, oscConfigured: oscDestination().missing.length === 0})
    }
    if (pathname.startsWith('/api/')) return sendJSON(res, 404, {ok: false, error: 'not_found'})

    if (pathname === '/') log(`page request from ${req.socket.remoteAddress} Host="${req.headers.host}" Sec-Fetch-Dest=${req.headers['sec-fetch-dest'] || '-'} UA="${String(req.headers['user-agent'] || '').slice(0, 60)}"`)
    const file = resolvePublic(pathname.endsWith('/') ? pathname + 'index.html' : pathname)
    if (!file) { res.writeHead(404, {'Content-Type': 'text/plain; charset=utf-8'}); return res.end('Not found') }
    serveFile(req, res, file)
}

// ---- lifecycle -------------------------------------------------------------

function stopServer() {
    // stop device pollers: timers must never outlive the module lifecycle
    if (state.pixDevices) {
        for (const dev of state.pixDevices.values()) {
            if (dev.timer) { clearTimeout(dev.timer); dev.timer = null }
        }
        state.pixDevices.clear()
    }
    const {server, sockets} = state
    if (!server) return
    state.server = null
    server.close()
    for (const s of sockets) s.destroy()   // keep-alive connections would otherwise hold the port
    sockets.clear()
    log('HTTP server stopped')
}

function start() {
    const prev = state.server
    if (prev) {
        // server.close() is asynchronous: wait for the 'close' event before
        // binding the port again, otherwise a quick stop+start can EADDRINUSE.
        stopServer()
        prev.once('close', start)
        return
    }
    try { loadConfig() } catch (e) { return logError('could not load config.json / patterns.json:', e.message) }
    loadFavorites()
    loadCategories()
    loadTimelines()
    pixLoad()

    const server = http.createServer((req, res) => {
        try { handle(req, res) } catch (e) {
            logError('request failed:', e)
            if (!res.headersSent) sendJSON(res, 500, {ok: false, error: 'internal_error'}); else res.destroy()
        }
    })
    server.on('connection', s => { state.sockets.add(s); s.on('close', () => state.sockets.delete(s)) })
    server.on('error', e => {
        if (e.code === 'EADDRINUSE') logError(`HTTP port ${config.http.port} is already in use. Change "http.port" in config.json (and the frame URL in the session), then restart.`)
        else logError('HTTP server error:', e.message)
        if (state.server === server) state.server = null
    })
    state.server = server
    server.listen(config.http.port, config.http.host, () => {
        log(`gallery at http://${config.http.host}:${config.http.port}/ (${patterns.length} pattern(s))`)
        const dest = oscDestination()
        if (dest.missing.length) log(`WARNING: OSC destination not configured (${dest.missing.join(', ')}); selections will be rejected until config.json is filled in`)
        else log(`OSC destination: udp ${dest.host}:${dest.port}`)
    })
}

module.exports = {
    init: start,
    reload: start,
    stop: stopServer,
    unload: stopServer,
}
