// The in-browser .rbicrate verifier. Everything happens on this page: the file is read with the File API,
// unzipped with DecompressionStream('deflate-raw') and hashed with crypto.subtle.digest('SHA-256').
// Nothing is uploaded. Implements the checks of spec section 5, like `rbicrate --verify`.
(function () {
  'use strict';

  var MEDIA = 'application/x-rbicrate';
  var LEGACY = 'application/vnd.rbi.crate';
  var KINDS = ['generic', 'quill-doc', 'project-archive', 'mc-backup', 'rice-pack', 'vrc-bundle'];
  var KIND_NAMES = { 'generic': 'Generic', 'quill-doc': 'Quill document', 'project-archive': 'Project archive',
    'mc-backup': 'Minecraft backup', 'rice-pack': 'Rice pack', 'vrc-bundle': 'VRChat bundle' };
  var TOP = ['specVersion', 'kind', 'id', 'name', 'description', 'created', 'modified', 'createdBy', 'tags', 'meta', 'entries'];
  var ENTRY = ['path', 'size', 'sha256', 'mtime', 'mediaType'];
  var MAX_FILE = 1024 * 1024 * 1024; // what one browser tab can comfortably hash: 1 GB per file
  var utf8 = new TextDecoder('utf-8', { fatal: true });

  // ------------------------------------------------------------------------------------------- zip reading

  function u16(v, o) { return v.getUint16(o, true); }
  function u32(v, o) { return v.getUint32(o, true); }

  function readCentral(buf) {
    var v = new DataView(buf);
    var n = buf.byteLength;
    var min = Math.max(0, n - 65557);
    for (var p = n - 22; p >= min; p--) {
      if (u32(v, p) === 0x06054b50) {
        var count = u16(v, p + 10), size = u32(v, p + 12), off = u32(v, p + 16);
        if (count === 0xffff || size === 0xffffffff || off === 0xffffffff) throw new Error('This crate uses ZIP64 (over 4 GB or 65,535 files): check it with the desktop app.');
        var entries = [];
        var q = off;
        for (var i = 0; i < count; i++) {
          if (q + 46 > n || u32(v, q) !== 0x02014b50) throw new Error('The ZIP central directory is damaged.');
          var nameLen = u16(v, q + 28), extraLen = u16(v, q + 30), commentLen = u16(v, q + 32);
          var nameBytes = new Uint8Array(buf, q + 46, nameLen);
          var name;
          try { name = utf8.decode(nameBytes); } catch (e) { name = new TextDecoder('latin1').decode(nameBytes); }
          entries.push({ name: name, flags: u16(v, q + 8), method: u16(v, q + 10), crc: u32(v, q + 16),
            csize: u32(v, q + 20), usize: u32(v, q + 24), local: u32(v, q + 42) });
          q += 46 + nameLen + extraLen + commentLen;
        }
        return entries;
      }
    }
    throw new Error('This is not a ZIP archive, so it cannot be a crate.');
  }

  function dataStart(buf, e) {
    var v = new DataView(buf);
    if (u32(v, e.local) !== 0x04034b50) throw new Error('Damaged local header for ' + e.name);
    return e.local + 30 + u16(v, e.local + 26) + u16(v, e.local + 28);
  }

  // Inflates an entry, stopping once it is longer than `limit` bytes (a zip bomb can't run away with the tab).
  async function inflate(file, buf, e, limit) {
    var start = dataStart(buf, e);
    var raw = file.slice(start, start + e.csize);
    if (e.method === 0) {
      var stored = new Uint8Array(await raw.arrayBuffer());
      return stored.length > limit ? { bytes: stored.subarray(0, limit + 1), cut: true } : { bytes: stored, cut: false };
    }
    if (e.method !== 8) throw new Error('Unsupported compression method ' + e.method + ' for ' + e.name);
    var reader = raw.stream().pipeThrough(new DecompressionStream('deflate-raw')).getReader();
    var chunks = [], total = 0, cut = false;
    while (true) {
      var r;
      try { r = await reader.read(); } catch (err) { throw new Error('The compressed data of ' + e.name + ' is damaged.'); }
      if (r.done) break;
      chunks.push(r.value);
      total += r.value.length;
      if (total > limit) { cut = true; try { reader.cancel(); } catch (x) { /* done */ } break; }
    }
    var out = new Uint8Array(total), o = 0;
    chunks.forEach(function (c) { out.set(c, o); o += c.length; });
    return { bytes: out, cut: cut };
  }

  function hex(bytes) {
    return Array.from(bytes).map(function (b) { return b.toString(16).padStart(2, '0'); }).join('');
  }

  // Web Crypto only exists on https:// pages; on http:// (or an old browser) a plain SHA-256 does the same job
  async function sha256(bytes) {
    if (window.crypto && crypto.subtle) return hex(new Uint8Array(await crypto.subtle.digest('SHA-256', bytes)));
    return hex(sha256js(bytes));
  }

  var K = new Uint32Array([
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
    0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
    0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
    0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
    0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2]);

  function sha256js(data) {
    var h = new Uint32Array([0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19]);
    var len = data.length, total = ((len + 9 + 63) >> 6) << 6;
    var tail = new Uint8Array(total - (len & ~63));
    tail.set(data.subarray(len & ~63));
    tail[len & 63] = 0x80;
    var bits = len * 8, tv = new DataView(tail.buffer);
    tv.setUint32(tail.length - 8, Math.floor(bits / 4294967296));
    tv.setUint32(tail.length - 4, bits >>> 0);
    var w = new Uint32Array(64);
    function block(view, off) {
      for (var i = 0; i < 16; i++) w[i] = view.getUint32(off + i * 4);
      for (i = 16; i < 64; i++) {
        var a = w[i - 15], b = w[i - 2];
        var s0 = ((a >>> 7) | (a << 25)) ^ ((a >>> 18) | (a << 14)) ^ (a >>> 3);
        var s1 = ((b >>> 17) | (b << 15)) ^ ((b >>> 19) | (b << 13)) ^ (b >>> 10);
        w[i] = (w[i - 16] + s0 + w[i - 7] + s1) | 0;
      }
      var A = h[0], B = h[1], C = h[2], D = h[3], E = h[4], F = h[5], G = h[6], H = h[7];
      for (i = 0; i < 64; i++) {
        var S1 = ((E >>> 6) | (E << 26)) ^ ((E >>> 11) | (E << 21)) ^ ((E >>> 25) | (E << 7));
        var t1 = (H + S1 + ((E & F) ^ (~E & G)) + K[i] + w[i]) | 0;
        var S0 = ((A >>> 2) | (A << 30)) ^ ((A >>> 13) | (A << 19)) ^ ((A >>> 22) | (A << 10));
        var t2 = (S0 + ((A & B) ^ (A & C) ^ (B & C))) | 0;
        H = G; G = F; F = E; E = (D + t1) | 0; D = C; C = B; B = A; A = (t1 + t2) | 0;
      }
      h[0] += A; h[1] += B; h[2] += C; h[3] += D; h[4] += E; h[5] += F; h[6] += G; h[7] += H;
    }
    var dv = new DataView(data.buffer, data.byteOffset, data.byteLength);
    for (var off = 0; off + 64 <= len; off += 64) block(dv, off);
    for (off = 0; off < tail.length; off += 64) block(tv, off);
    var out = new Uint8Array(32), ov = new DataView(out.buffer);
    for (var i2 = 0; i2 < 8; i2++) ov.setUint32(i2 * 4, h[i2]);
    return out;
  }

  // ------------------------------------------------------------------------------------------- rules

  function pathProblem(p) {
    if (typeof p !== 'string' || !p) return 'empty path';
    if (p.indexOf('\\') >= 0) return 'backslash in path';
    if (p[0] === '/') return 'absolute path';
    if (/^[A-Za-z]:/.test(p)) return 'drive letter';
    if (/[\u0000-\u001f\u007f]/.test(p)) return 'control character';
    if (p.indexOf('files/') !== 0 || p.length === 6 || p.slice(-1) === '/') return 'not a file under files/';
    var segs = p.split('/');
    for (var i = 0; i < segs.length; i++) {
      if (segs[i] === '') return 'empty segment';
      if (segs[i] === '..') return 'path traversal (..)';
      if (segs[i] === '.') return "'.' segment";
      if (/^[A-Za-z]:/.test(segs[i])) return 'drive letter';
    }
    return null;
  }
  function unsafeName(n) { return n[0] === '/' || n.indexOf('\\') >= 0 || /^[A-Za-z]:/.test(n) || n.split('/').indexOf('..') >= 0; }
  function isDate(s) { return typeof s === 'string' && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2}(\.\d+)?)?(Z|[+-]\d{2}:\d{2})$/.test(s) && !isNaN(Date.parse(s)); }
  var UUID = /^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$/;
  var SHA = /^[0-9a-f]{64}$/;

  // spec 4: every rule of rbi-crate.schema.json
  function validate(m, errors) {
    if (!m || typeof m !== 'object' || Array.isArray(m)) { errors.push(['rbi-crate.json is not a JSON object']); return null; }
    Object.keys(m).forEach(function (k) { if (TOP.indexOf(k) < 0) errors.push(['Unknown manifest field "' + k + '"']); });
    ['specVersion', 'kind', 'id', 'name', 'created', 'entries'].forEach(function (k) { if (!(k in m)) errors.push(['Manifest is missing "' + k + '"']); });
    if ('specVersion' in m && m.specVersion !== '1.0') errors.push(['specVersion must be "1.0"']);
    if ('kind' in m && KINDS.indexOf(m.kind) < 0) errors.push(['Unknown kind "' + m.kind + '"']);
    if ('id' in m && !(typeof m.id === 'string' && UUID.test(m.id))) errors.push(['id must be a UUID']);
    if ('name' in m && !(typeof m.name === 'string' && m.name.length)) errors.push(['name must be a non-empty string']);
    if ('created' in m && !isDate(m.created)) errors.push(['created must be an ISO-8601 date-time']);
    if ('modified' in m && !isDate(m.modified)) errors.push(['modified must be an ISO-8601 date-time']);
    if ('tags' in m && !(Array.isArray(m.tags) && m.tags.every(function (t) { return typeof t === 'string'; }) && new Set(m.tags).size === m.tags.length)) errors.push(['tags must be unique strings']);
    if ('meta' in m && (typeof m.meta !== 'object' || m.meta === null || Array.isArray(m.meta))) errors.push(['meta must be an object']);
    var listed = new Map();
    if (Array.isArray(m.entries)) {
      m.entries.forEach(function (e, i) {
        var w = 'entries[' + i + ']';
        if (!e || typeof e !== 'object') { errors.push([w + ' is not an object']); return; }
        Object.keys(e).forEach(function (k) { if (ENTRY.indexOf(k) < 0) errors.push([w + ': unknown field "' + k + '"']); });
        var why = pathProblem(e.path);
        if (why) { errors.push(['Unsafe path in manifest', e.path, why]); return; }
        if (!Number.isInteger(e.size) || e.size < 0) { errors.push([w + ': size must be a whole number, 0 or more', e.path]); return; }
        if (typeof e.sha256 !== 'string' || !SHA.test(e.sha256)) { errors.push([w + ': sha256 must be 64 lowercase hex digits', e.path]); return; }
        if ('mtime' in e && !isDate(e.mtime)) errors.push([w + ': mtime must be an ISO-8601 date-time', e.path]);
        if (listed.has(e.path)) { errors.push(['Path listed twice', e.path]); return; }
        listed.set(e.path, e);
      });
    } else if ('entries' in m) {
      errors.push(['entries must be an array']);
    }
    return listed;
  }

  // rbi's earlier format 2 (and the unsigned crates of rbi 2.1, which can leave sizes out: the ZIP's size is used)
  function legacyToListed(m, errors, byName) {
    if (!m || m.format !== 'rbi-crate') { errors.push(['Not an rbi crate manifest']); return null; }
    var listed = new Map();
    (Array.isArray(m.files) ? m.files : []).forEach(function (f) {
      if (!f || typeof f.path !== 'string' || typeof f.sha256 !== 'string') { errors.push(['A legacy files[] item is incomplete']); return; }
      var p = 'files/' + f.path;
      var why = pathProblem(p);
      if (why) { if (!byName.has(p)) errors.push(['Unsafe path in manifest (never extracted)', p, why]); return; }
      var z = byName.get(p);
      var size = Number.isInteger(f.bytes) ? f.bytes : (z ? z.usize : 0);
      listed.set(p, { path: p, size: size, sha256: f.sha256.toLowerCase() });
    });
    return listed;
  }

  // ------------------------------------------------------------------------------------------- the audit

  async function verify(file, progress) {
    var report = { file: file.name, errors: [], warnings: [], files: [], manifest: null, legacy: false };
    var headerErrors = report.errors; // header problems collect here first: an unsigned old rbi crate has no header
    var head = new Uint8Array(await file.slice(0, 128).arrayBuffer());
    var hv = new DataView(head.buffer);
    var latin = function (a, b) { return String.fromCharCode.apply(null, head.subarray(a, b)); };
    if (head.length < 30 || hv.getUint32(0, true) !== 0x04034b50) {
      report.errors.push(['The file does not start with a ZIP local file header']);
    } else {
      var nameLen = hv.getUint16(26, true), extraLen = hv.getUint16(28, true), method = hv.getUint16(8, true);
      var name = latin(30, 30 + nameLen);
      if (name !== 'mimetype') report.errors.push(['mimetype is not the first entry', null, 'the first entry is "' + name + '"']);
      else {
        if (method !== 0) report.errors.push(['mimetype is compressed (must be STORED)']);
        if (extraLen !== 0) report.errors.push(['mimetype header has extra field bytes', null, 'the media type must sit at byte 38']);
        var at = 30 + nameLen + extraLen;
        if (method === 0 && extraLen === 0 && latin(at, at + LEGACY.length) === LEGACY) report.legacy = true;
        else if (latin(at, at + MEDIA.length) !== MEDIA || hv.getUint32(22, true) !== MEDIA.length) report.errors.push(['mimetype does not say ' + MEDIA]);
      }
    }

    report.errors = [];
    var buf = await file.arrayBuffer();
    var entries = readCentral(buf);
    var byName = new Map();
    entries.forEach(function (e) {
      if (byName.has(e.name)) report.errors.push(['Entry name appears twice', e.name]);
      else byName.set(e.name, e);
    });
    if (!entries.length || entries[0].name !== 'mimetype') {
      if (!headerErrors.length) headerErrors.push(['mimetype is not the first entry in the central directory']);
    }
    var unsigned = !byName.has('mimetype');

    var me = byName.get('rbi-crate.json');
    var listed = null;
    if (!me) {
      report.errors.push(['No rbi-crate.json']);
    } else {
      var mf = await inflate(file, buf, me, 32 * 1024 * 1024);
      if (mf.cut) report.errors.push(['rbi-crate.json is larger than 32 MB']);
      else if (mf.bytes[0] === 0xef && mf.bytes[1] === 0xbb && mf.bytes[2] === 0xbf) report.errors.push(['rbi-crate.json starts with a byte order mark']);
      else {
        var parsed;
        try { parsed = JSON.parse(utf8.decode(mf.bytes)); } catch (err) { report.errors.push(['rbi-crate.json is not valid UTF-8 JSON', null, err.message]); }
        if (parsed !== undefined) {
          if (!report.legacy && unsigned && parsed && parsed.format === 'rbi-crate') {
            report.legacy = true;   // rbi 2.1 and earlier made crates without a mimetype entry
            headerErrors = [];
          }
          listed = report.legacy ? legacyToListed(parsed, report.errors, byName) : validate(parsed, report.errors);
          if (listed) {
            report.manifest = report.legacy ? {
              name: parsed.label || 'Unlabelled crate', kind: (parsed.packedBy || '').indexOf('EDX Quill') === 0 ? 'quill-doc' : 'project-archive',
              created: parsed.packedAt, createdBy: { tool: parsed.packedBy || 'rbi' }, id: null
            } : parsed;
          }
        }
      }
    }

    report.errors = headerErrors.concat(report.errors);
    var placement = [];
    entries.forEach(function (e) {
      var n = e.name;
      if (n === 'mimetype' || n === 'rbi-crate.json' || (listed && listed.has(n))) return;
      if (unsafeName(n)) { placement.push(['Unsafe path (never extracted)', n]); report.files.push({ path: n, status: 'UNSAFE_PATH' }); }
      else if (n.slice(-1) === '/') { if (n.indexOf('files/') !== 0) placement.push(['Entry outside files/', n]); }
      else if (n.indexOf('files/') !== 0) placement.push(['Entry outside files/', n]);
      else { placement.push(['File is not listed in the manifest', n]); report.files.push({ path: n, status: 'UNTRACKED_ENTRY', size: e.usize }); }
    });

    if (listed) {
      var all = Array.from(listed.values());
      var done = 0;
      for (var i = 0; i < all.length; i++) {
        var le = all[i];
        progress(done, all.length, le.path);
        var z = byName.get(le.path);
        var row = { path: le.path, size: le.size, expected: le.sha256 };
        if (!z) {
          row.status = 'MISSING_ENTRY';
          report.errors.push(['Listed file is missing', le.path]);
        } else if (le.size > MAX_FILE) {
          row.status = 'NOT_CHECKED';
          report.errors.push(['Too big to check in a browser (over 1 GB): use the desktop app', le.path]);
        } else {
          try {
            var got = await inflate(file, buf, z, le.size);
            if (got.cut || got.bytes.length !== le.size) {
              row.status = 'SIZE_MISMATCH';
              report.errors.push(['Size does not match', le.path, 'expected ' + le.size + ' bytes, found ' + (got.cut ? 'more' : got.bytes.length)]);
            } else {
              row.actual = await sha256(got.bytes);
              row.status = row.actual === le.sha256 ? 'OK' : 'HASH_MISMATCH';
              if (row.status !== 'OK') report.errors.push(['SHA-256 does not match', le.path]);
            }
          } catch (err) {
            row.status = 'HASH_MISMATCH';
            report.errors.push([err.message, le.path]);
          }
        }
        report.files.unshift(row);
        done++;
      }
      progress(all.length, all.length, null);
      report.files.sort(function (a, b) { return order(a) - order(b) || (a.path < b.path ? -1 : 1); });
    }
    report.errors = report.errors.concat(placement);
    if (report.legacy) report.warnings.push(['Legacy rbi crate: made by rbi or EDX Quill before format v1.0. It opens read-only; re-sealing in the desktop app upgrades it.']);
    if (report.manifest && !report.legacy) kindNotes(report.manifest, listed, report.warnings);
    return report;
  }

  function order(r) { return r.status === 'OK' ? 1 : r.status === 'UNTRACKED_ENTRY' || r.status === 'UNSAFE_PATH' ? 2 : 0; }

  function kindNotes(m, listed, w) {
    var meta = m.meta || {};
    if (m.kind === 'quill-doc') {
      if (!meta.primaryFile) w.push(['quill-doc crates should name meta.primaryFile']);
      else if (!listed.has(meta.primaryFile)) w.push(['meta.primaryFile is not in the crate', meta.primaryFile]);
    } else if (m.kind === 'mc-backup') {
      ['mcVersion', 'serverSoftware', 'backupType'].forEach(function (k) { if (!meta[k]) w.push(['mc-backup crates should give meta.' + k]); });
    } else if (m.kind === 'rice-pack' && !meta.targetOs) {
      w.push(['rice-pack crates should give meta.targetOs']);
    } else if (m.kind === 'vrc-bundle') {
      var paths = Array.from(listed.keys());
      if (!paths.some(function (p) { return /\.meta$/.test(p); })) w.push(['No .meta files: Unity will give every asset a new GUID on import']);
      else {
        var missing = paths.filter(function (p) { return !/\.meta$/.test(p) && !listed.has(p + '.meta'); });
        if (missing.length) w.push([missing.length + ' asset(s) without a .meta file', missing[0]]);
      }
    }
  }

  // ------------------------------------------------------------------------------------------- showing it

  function el(tag, cls, text) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text !== undefined) e.textContent = text;
    return e;
  }
  // "2026-12-11T15:29:17.676754600Z" -> "11 Dec 2026, 15:29 UTC"
  function when(s) {
    var d = new Date(s);
    if (typeof s !== 'string' || isNaN(d)) return s;
    return d.toLocaleString('en-GB', { day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit', timeZone: 'UTC' }) + ' UTC';
  }
  function human(b) {
    if (b === undefined || b === null) return '';
    if (b < 1024) return b + ' B';
    var u = ['KB', 'MB', 'GB', 'TB'], i = -1;
    do { b /= 1024; i++; } while (b >= 1024 && i < u.length - 1);
    return (b >= 100 ? b.toFixed(0) : b.toFixed(1)) + ' ' + u[i];
  }
  var STATUS = { OK: ['✓ verified', 'st-ok'], HASH_MISMATCH: ['✗ hash mismatch', 'st-bad'], SIZE_MISMATCH: ['✗ size mismatch', 'st-bad'],
    MISSING_ENTRY: ['✗ missing', 'st-bad'], UNTRACKED_ENTRY: ['! untracked', 'st-warn'], UNSAFE_PATH: ['✗ unsafe path', 'st-bad'], NOT_CHECKED: ['! not checked', 'st-warn'] };

  function render(out, r) {
    out.textContent = '';
    var ok = r.errors.length === 0;
    var banner = el('div', 'banner ' + (ok ? (r.legacy ? 'legacy' : 'ok') : 'bad'));
    banner.setAttribute('role', 'status');
    banner.appendChild(el('span', 'mark', ok ? '✓' : '✗'));
    banner.appendChild(el('b', null, ok ? (r.legacy ? 'VERIFIED · LEGACY CRATE' : 'VERIFIED') : 'TAMPERED'));
    var listedCount = r.files.filter(function (f) { return f.expected; }).length;
    var okCount = r.files.filter(function (f) { return f.status === 'OK'; }).length;
    banner.appendChild(el('span', null, ok
      ? okCount + ' of ' + listedCount + ' files match their SHA-256 · header and manifest check out'
      : r.errors.length + ' problem(s): ' + r.errors[0][0] + (r.errors[0][1] ? ' · ' + r.errors[0][1] : '')));
    out.appendChild(banner);

    if (r.manifest) {
      var m = r.manifest;
      var card = el('div', 'card meta');
      var h = el('h3', null, m.name);
      var kind = typeof m.kind === 'string' ? m.kind : 'generic';
      h.appendChild(el('span', 'badge k-' + (KINDS.indexOf(kind) >= 0 ? kind : 'generic'), (KIND_NAMES[kind] || kind) + ' · ' + kind));
      card.appendChild(h);
      if (m.description) card.appendChild(el('p', null, m.description));
      var by = m.createdBy && m.createdBy.tool ? ' · by ' + m.createdBy.tool + (m.createdBy.version ? ' ' + m.createdBy.version : '') + (m.createdBy.author ? ' (' + m.createdBy.author + ')' : '') : '';
      var total = r.files.reduce(function (s, f) { return s + (f.expected ? f.size : 0); }, 0);
      card.appendChild(el('p', 'facts', listedCount + ' file(s) · ' + human(total) + (m.created ? ' · created ' + when(m.created) : '') + (m.modified ? ' · re-sealed ' + when(m.modified) : '') + by));
      if (m.tags && m.tags.length) card.appendChild(el('p', 'facts', '#' + m.tags.join('  #')));
      if (m.meta && typeof m.meta === 'object') {
        var keys = Object.keys(m.meta);
        if (keys.length) card.appendChild(el('p', 'facts', keys.slice(0, 6).map(function (k) { var v = m.meta[k]; return k + ': ' + (typeof v === 'string' ? v : JSON.stringify(v)); }).join(' · ')));
      }
      if (m.id) card.appendChild(el('p', 'id', 'id ' + m.id));
      out.appendChild(card);
    }

    if (r.errors.length || r.warnings.length) {
      var ul = el('ul', 'issues');
      r.errors.forEach(function (x) { var li = el('li', null, x[0] + (x[1] ? ': ' : '')); if (x[1]) li.appendChild(el('code', null, x[1])); if (x[2]) li.appendChild(el('small', null, ' (' + x[2] + ')')); ul.appendChild(li); });
      r.warnings.forEach(function (x) { var li = el('li', 'warn', x[0] + (x[1] ? ': ' : '')); if (x[1]) li.appendChild(el('code', null, x[1])); ul.appendChild(li); });
      out.appendChild(ul);
    }

    if (r.files.length) {
      var wrap = el('div', 'table-wrap');
      var t = el('table', 'filelist');
      var thead = el('thead');
      var tr = el('tr');
      ['Status', 'File', 'Size', 'SHA-256'].forEach(function (c) { tr.appendChild(el('th', null, c)); });
      thead.appendChild(tr);
      t.appendChild(thead);
      var tb = el('tbody');
      r.files.forEach(function (f) {
        var row = el('tr');
        var s = STATUS[f.status] || [f.status, 'st-warn'];
        row.appendChild(el('td', 'st ' + s[1], s[0]));
        row.appendChild(el('td', 'path', f.path.indexOf('files/') === 0 ? f.path.slice(6) : f.path));
        row.appendChild(el('td', 'size', human(f.size)));
        var hc = el('td', 'hash', f.status === 'HASH_MISMATCH' && f.actual ? 'listed ' + f.expected + '\nfound ' + f.actual : (f.expected || '—'));
        hc.style.whiteSpace = 'pre-wrap';
        row.appendChild(hc);
        tb.appendChild(row);
      });
      t.appendChild(tb);
      wrap.appendChild(t);
      out.appendChild(wrap);
    }
  }

  // ------------------------------------------------------------------------------------------- wiring

  var drop = document.getElementById('drop');
  var input = document.getElementById('crate-file');
  var out = document.getElementById('result');
  var bar = document.getElementById('progress');
  if (!drop || !input || !out) return;

  // only unzipping needs the browser's help now; SHA-256 works everywhere (see sha256 above)
  var unsupported = !('DecompressionStream' in window);
  function explainUnsupported() {
    out.hidden = false;
    out.textContent = 'This browser can’t unzip crates here (it needs DecompressionStream, in current Chrome, Edge, Firefox and Safari). The desktop app and rbicrate --verify work everywhere.';
    reveal(out);
  }

  // the result sits below the drop zone, often out of sight: bring it into view
  function reveal(node) {
    var r = node.getBoundingClientRect();
    if (r.top < 70 || r.top > window.innerHeight - 120) {
      node.scrollIntoView({ behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth', block: 'start' });
    }
  }

  async function run(file) {
    if (unsupported) { explainUnsupported(); return; }
    out.hidden = false;
    out.textContent = '';
    var status = el('p', 'note', 'Checking ' + file.name + '…');
    out.appendChild(status);
    bar.hidden = false;
    reveal(bar);
    try {
      var r = await verify(file, function (done, total, path) {
        bar.firstElementChild.style.width = (total ? Math.round(done / total * 100) : 100) + '%';
        if (path) status.textContent = 'Hashing ' + (done + 1) + ' of ' + total + ': ' + path.replace(/^files\//, '');
      });
      render(out, r);
      reveal(out);
    } catch (err) {
      out.textContent = '';
      var b = el('div', 'banner bad');
      b.appendChild(el('span', 'mark', '✗'));
      b.appendChild(el('b', null, 'NOT A CRATE'));
      b.appendChild(el('span', null, err.message));
      out.appendChild(b);
      reveal(out);
    } finally {
      bar.hidden = true;
      bar.firstElementChild.style.width = '0';
    }
  }

  drop.addEventListener('click', function (e) { if (!e.target.closest('button')) input.click(); });
  drop.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); input.click(); } });
  input.addEventListener('change', function () { if (input.files[0]) run(input.files[0]); input.value = ''; });
  ['dragenter', 'dragover'].forEach(function (t) { drop.addEventListener(t, function (e) { e.preventDefault(); drop.classList.add('over'); }); });
  ['dragleave', 'drop'].forEach(function (t) { drop.addEventListener(t, function (e) { e.preventDefault(); drop.classList.remove('over'); }); });
  drop.addEventListener('drop', function (e) { var f = e.dataTransfer.files[0]; if (f) run(f); });
  document.querySelectorAll('[data-sample]').forEach(function (b) {
    b.addEventListener('click', async function (e) {
      e.stopPropagation();
      if (b.disabled) return;
      var url = b.getAttribute('data-sample');
      var label = b.textContent;
      b.disabled = true;
      b.textContent = 'Loading…';
      try {
        var res = await fetch(url, { cache: 'no-cache' });
        if (!res.ok) throw new Error(res.status + ' ' + res.statusText);
        var blob = await res.blob();
        await run(new File([blob], url.split('/').pop()));
      } catch (err) {
        out.hidden = false;
        out.textContent = 'Couldn’t load the sample: ' + err.message;
        reveal(out);
      } finally {
        b.disabled = false;
        b.textContent = label;
      }
    });
  });

  // for tests: window.rbicrateVerify(file) gives the report object
  window.rbicrateVerify = function (file) { return verify(file, function () {}); };
})();
