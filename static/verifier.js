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

  async function sha256(bytes) {
    var d = await crypto.subtle.digest('SHA-256', bytes);
    return Array.from(new Uint8Array(d)).map(function (b) { return b.toString(16).padStart(2, '0'); }).join('');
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

  function legacyToListed(m, errors) {
    if (!m || m.format !== 'rbi-crate') { errors.push(['Not an rbi crate manifest']); return null; }
    var listed = new Map();
    (Array.isArray(m.files) ? m.files : []).forEach(function (f) {
      if (!f || typeof f.path !== 'string' || typeof f.sha256 !== 'string' || !Number.isInteger(f.bytes)) { errors.push(['A legacy files[] item is incomplete']); return; }
      var p = 'files/' + f.path;
      var why = pathProblem(p);
      if (why) { errors.push(['Unsafe path in manifest', p, why]); return; }
      listed.set(p, { path: p, size: f.bytes, sha256: f.sha256.toLowerCase() });
    });
    return listed;
  }

  // ------------------------------------------------------------------------------------------- the audit

  async function verify(file, progress) {
    var report = { file: file.name, errors: [], warnings: [], files: [], manifest: null, legacy: false };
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

    var buf = await file.arrayBuffer();
    var entries = readCentral(buf);
    var byName = new Map();
    entries.forEach(function (e) {
      if (byName.has(e.name)) report.errors.push(['Entry name appears twice', e.name]);
      else byName.set(e.name, e);
    });
    if (!entries.length || entries[0].name !== 'mimetype') {
      if (!report.errors.some(function (x) { return /mimetype/.test(x[0]); })) report.errors.push(['mimetype is not the first entry in the central directory']);
    }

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
          listed = report.legacy ? legacyToListed(parsed, report.errors) : validate(parsed, report.errors);
          if (listed) {
            report.manifest = report.legacy ? {
              name: parsed.label || 'Unlabelled crate', kind: (parsed.packedBy || '').indexOf('EDX Quill') === 0 ? 'quill-doc' : 'project-archive',
              created: parsed.packedAt, createdBy: { tool: parsed.packedBy || 'rbi' }, id: null
            } : parsed;
          }
        }
      }
    }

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
    if (report.legacy) report.warnings.push(['Legacy rbi crate (format 2): made before format v1.0. It opens read-only; re-sealing in the desktop app upgrades it.']);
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
      card.appendChild(el('p', 'facts', listedCount + ' file(s) · ' + human(total) + (m.created ? ' · created ' + m.created : '') + (m.modified ? ' · re-sealed ' + m.modified : '') + by));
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

  if (!('DecompressionStream' in window) || !(window.crypto && crypto.subtle)) {
    out.hidden = false;
    out.textContent = 'This browser can’t verify crates here (it needs DecompressionStream and Web Crypto, in current Chrome, Edge, Firefox and Safari). The desktop app and `rbicrate --verify` work everywhere.';
    return;
  }

  // the result sits below the drop zone, often out of sight: bring it into view
  function reveal(node) {
    var r = node.getBoundingClientRect();
    if (r.top < 70 || r.top > window.innerHeight - 120) {
      node.scrollIntoView({ behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth', block: 'start' });
    }
  }

  async function run(file) {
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
