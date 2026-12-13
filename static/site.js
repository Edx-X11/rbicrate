// RBI Crate website: the download table from the newest GitHub release, and the theme button.
(function () {
  'use strict';
  var REPO = 'Edx-X11/rbicrate';
  var table = document.getElementById('downloads');
  var line = document.getElementById('release-line');
  if (!table) return;

  // Each row: which asset it shows, matched by name, so the table never claims a file that isn't there.
  var ROWS = [
    ['windows', /^RBI-Crate-.*-windows-x64\.msi$/],
    ['windows-zip', /^RBI-Crate-.*-windows-x64-portable\.zip$/],
    ['mac-arm', /^RBI-Crate-.*-mac-apple-silicon\.dmg$/],
    ['mac-intel', /^RBI-Crate-.*-mac-intel\.dmg$/],
    ['appimage', /^RBI-Crate-.*-x86_64\.AppImage$/],
    ['deb', /^rbicrate_.*_amd64\.deb$/],
    ['flatpak', /^RBI-Crate-.*-x86_64\.flatpak$/],
    ['snap', /^rbicrate_.*_amd64\.snap$/],
    ['targz', /^RBI-Crate-.*-linux-x86_64\.tar\.gz$/],
    ['jar', /^rbicrate-app-.*\.jar$/],
    ['core', /^rbicrate-core-.*\.jar$/],
    ['unity', /^RbiCrateEditorWindow\.cs$/],
    ['sums', /^SHA256SUMS\.txt$/]
  ];

  function fill(release) {
    var assets = (release && release.assets) || [];
    ROWS.forEach(function (r) {
      var cell = table.querySelector('[data-file="' + r[0] + '"]');
      if (!cell) return;
      var a = assets.find(function (x) { return r[1].test(x.name); });
      cell.textContent = '';
      if (a) {
        var link = document.createElement('a');
        link.href = a.browser_download_url;
        link.textContent = a.name;
        cell.appendChild(link);
        var size = document.createElement('span');
        size.className = 'how';
        size.textContent = (a.size / 1048576).toFixed(a.size > 10485760 ? 0 : 1) + ' MB';
        cell.appendChild(size);
      } else {
        var none = document.createElement('span');
        none.className = 'missing';
        none.textContent = release === undefined ? 'see the releases page' : release ? 'not in this release' : 'no release yet';
        cell.appendChild(none);
      }
    });
    if (line && release !== undefined) {
      if (release) {
        line.textContent = '';
        line.append('Newest release: ');
        var l = document.createElement('a');
        l.href = release.html_url;
        l.textContent = release.name || release.tag_name;
        line.appendChild(l);
        if (release.published_at) line.append(', ' + new Date(release.published_at).toLocaleDateString(undefined, { day: 'numeric', month: 'long', year: 'numeric' }) + '.');
      } else {
        line.textContent = 'No release has been published yet. Every file below is built and tested on each change; the first tagged release will list them here.';
      }
    }
  }

  fetch('https://api.github.com/repos/' + REPO + '/releases/latest', { headers: { Accept: 'application/vnd.github+json' } })
    .then(function (r) { return r.status === 404 ? null : r.ok ? r.json() : Promise.reject(new Error(r.status)); })
    .then(fill)
    .catch(function () {
      fill(undefined);
      if (line) line.innerHTML = 'Couldn’t reach GitHub just now: see <a href="https://github.com/' + REPO + '/releases">the releases page</a>.';
    });
})();

// ---------------------------------------------------------------- the theme button: E_DX Rose (dark) or Rose Dawn (light)
// Follows the browser's light/dark setting until the visitor picks; picking the same as the browser goes back to following it.
(function () {
  var root = document.documentElement, KEY = 'edx-theme';
  var media = window.matchMedia ? window.matchMedia('(prefers-color-scheme: light)') : null;
  function system() { return media && media.matches ? 'light' : 'dark'; }
  function current() { return root.dataset.theme || system(); }
  function paint() {
    var light = current() === 'light';
    document.querySelectorAll('.theme-toggle').forEach(function (b) {
      b.classList.toggle('is-light', light);
      b.setAttribute('aria-label', light ? 'Switch to the dark theme' : 'Switch to the light theme');
      b.title = light ? 'Rose Dawn (light). Switch to dark' : 'E_DX Rose (dark). Switch to light';
    });
  }
  document.querySelectorAll('.theme-toggle').forEach(function (b) {
    b.addEventListener('click', function () {
      var next = current() === 'light' ? 'dark' : 'light';
      try {
        if (next === system()) { delete root.dataset.theme; localStorage.removeItem(KEY); }
        else { root.dataset.theme = next; localStorage.setItem(KEY, next); }
      } catch (e) { root.dataset.theme = next; }
      paint();
    });
  });
  if (media && media.addEventListener) media.addEventListener('change', paint);
  paint();
})();
