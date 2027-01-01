// EDX Quill website: the paper switch, the download for your system, and the outline that follows you.
(function () {
  // ---------------------------------------------------------------- paper switch on the working page
  var demo = document.querySelector('.demo');
  var sw = document.querySelector('.paper-switch');
  if (demo && sw) {
    sw.addEventListener('click', function () {
      var white = demo.classList.toggle('white');
      sw.setAttribute('aria-pressed', white ? 'true' : 'false');
      sw.querySelector('.paper-label').textContent = white ? 'Night paper' : 'White paper';
    });
    // Ctrl+B / I / U work on the page, like in the app
    var page = demo.querySelector('.demo-page');
    page.addEventListener('keydown', function (e) {
      if (!(e.ctrlKey || e.metaKey)) return;
      var cmd = { b: 'bold', i: 'italic', u: 'underline' }[e.key.toLowerCase()];
      if (cmd) {
        e.preventDefault();
        document.execCommand(cmd);
      }
    });
    // clicking the hint selects it, so typing replaces it
    function selectHint() {
      var hint = page.querySelector('.type-here');
      if (!hint) return;
      var range = document.createRange();
      range.selectNodeContents(hint);
      var sel = window.getSelection();
      sel.removeAllRanges();
      sel.addRange(range);
    }
    page.addEventListener('click', function (e) {
      if (e.target.closest('.type-here')) selectHint();
    });
    page.addEventListener('keyup', function (e) {
      if (e.key === 'Tab') selectHint();
    });
    page.addEventListener('input', function () {
      var hint = page.querySelector('.type-here');
      if (hint) hint.classList.remove('type-here');
    });
  }

  // ---------------------------------------------------------------- the right download first
  function guess() {
    if (/android/i.test(navigator.userAgent)) return 'android';
    if (/iphone|ipad/i.test(navigator.userAgent)) return 'ios';
    var p = ((navigator.userAgentData && navigator.userAgentData.platform) || navigator.platform || navigator.userAgent || '').toLowerCase();
    if (p.indexOf('win') >= 0) return 'windows';
    if (p.indexOf('mac') >= 0) return 'mac';
    if (p.indexOf('linux aarch64') >= 0 || p.indexOf('linux arm') >= 0) return 'linux-arm';
    if (p.indexOf('linux') >= 0 || p.indexOf('x11') >= 0 || p.indexOf('cros') >= 0) return 'linux';
    return null;
  }
  var os = guess();
  var picks = document.querySelectorAll('.os-pick');
  if (os) {
    picks.forEach(function (p) { p.hidden = p.dataset.for !== os; });
    // a Mac could be either kind until the browser says (below), so both Mac rows count
    var mine = os === 'mac' ? document.querySelectorAll('.files tr[data-os="mac"]') : [document.querySelector('.files tr[data-os="' + os + '"]')];
    Array.prototype.forEach.call(mine, function (tr) { if (tr) tr.classList.add('mine'); });
  }
  // Macs: Chrome and Edge can say which kind (Safari and Firefox can't, so both buttons stay)
  if (os === 'mac' && navigator.userAgentData && navigator.userAgentData.getHighEntropyValues) {
    navigator.userAgentData.getHighEntropyValues(['architecture']).then(function (v) {
      var arch = v.architecture === 'arm' ? 'arm' : v.architecture === 'x86' ? 'intel' : null;
      if (!arch) return;
      document.querySelectorAll('.btn[data-arch]').forEach(function (b) {
        if (b.dataset.arch !== arch) b.hidden = true;
        else b.className = 'btn btn-primary';
      });
      document.querySelectorAll('.files tr[data-os="mac"]').forEach(function (tr) {
        tr.classList.toggle('mine', tr.querySelector('a').textContent.indexOf(arch === 'arm' ? 'apple-silicon' : 'intel') >= 0);
      });
    }).catch(function () {});
  }

  // ---------------------------------------------------------------- outline follows the reader
  var links = Array.prototype.slice.call(document.querySelectorAll('.outline a'));
  if ('IntersectionObserver' in window && links.length) {
    var byId = {};
    links.forEach(function (a) { byId[a.getAttribute('href').slice(1)] = a; });
    var seen = new IntersectionObserver(function (entries) {
      entries.forEach(function (en) {
        if (en.isIntersecting && byId[en.target.id]) {
          links.forEach(function (a) { a.classList.remove('here'); });
          byId[en.target.id].classList.add('here');
        }
      });
    }, { rootMargin: '-30% 0px -60% 0px' });
    Object.keys(byId).forEach(function (id) {
      var el = document.getElementById(id);
      if (el) seen.observe(el);
    });
  }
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
