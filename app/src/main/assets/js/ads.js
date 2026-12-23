(function () {
  if (window.__dzAdsInstalled) return;
  window.__dzAdsInstalled = true;

  // Internal bridge to the native app. Uses an image beacon to a reserved host that
  // shouldInterceptRequest() answers locally. No JavaScript interface is exposed to pages.
  function send(path, params) {
    try {
      var q = [];
      for (var k in params) {
        if (Object.prototype.hasOwnProperty.call(params, k) && params[k] != null) {
          q.push(k + '=' + encodeURIComponent(String(params[k])));
        }
      }
      var beacon = new Image();
      beacon.src = 'https://dzbridge.invalid/' + path + '?' + q.join('&');
    } catch (e) { /* never break the page */ }
  }
  window.__dzSend = send;

  function isSiteHost(host) {
    host = (host || '').toLowerCase();
    return host === 'dizibal.org' || /(^|\.)dizibal\.org$/.test(host);
  }

  // ---------- Ad hiding CSS ----------
  var ADS_CSS = [
    'html.dz-noads [data-tbx-layer], html.dz-noads .tbx { display: none !important; visibility: hidden !important; pointer-events: none !important; width: 0 !important; height: 0 !important; opacity: 0 !important; }',
    'html.dz-noads ins.adsbygoogle,',
    'html.dz-noads [id^="google_ads"],',
    'html.dz-noads [class*="adsbygoogle"],',
    'html.dz-noads [id*="monetag"], html.dz-noads [class*="monetag"],',
    'html.dz-noads [data-ad-slot], html.dz-noads [data-ad-client],',
    'html.dz-noads iframe[src*="llvpn"], html.dz-noads iframe[src*="monetag"],',
    'html.dz-noads iframe[src*="googlesyndication"], html.dz-noads iframe[src*="doubleclick"],',
    'html.dz-noads iframe[src*="adsterra"], html.dz-noads iframe[src*="propellerads"],',
    'html.dz-noads iframe[src*="popads"], html.dz-noads iframe[src*="popcash"],',
    'html.dz-noads iframe[src*="highperformanceformat"], html.dz-noads iframe[src*="clickadu"],',
    'html.dz-noads iframe[src*="onclkds"], html.dz-noads iframe[src*="yllix"],',
    'html.dz-noads a[href*="llvpn.com"], html.dz-noads a[href*="monetag.com"], html.dz-noads a[href*="monetag.org"] { display: none !important; }',
    // White top ad banner and site top bar: hide on every page (search included).
    '.tbx-hd, [data-tbx-hd], header.sticky, .tb-stage > header, body > header, header[x-data*="search"] {',
    '  display: none !important; visibility: hidden !important;',
    '  height: 0 !important; max-height: 0 !important; min-height: 0 !important;',
    '  margin: 0 !important; padding: 0 !important; border: 0 !important;',
    '  overflow: hidden !important; pointer-events: none !important; opacity: 0 !important;',
    '}',
    // Fullscreen feel: no overscroll bounce and no visible scrollbars.
    'html, body { overscroll-behavior: none !important; }',
    'html::-webkit-scrollbar, body::-webkit-scrollbar, *::-webkit-scrollbar { width: 0 !important; height: 0 !important; display: none !important; }'
  ].join('\n');

  function installCss() {
    try {
      if (document.getElementById('dz-ads-style')) return;
      var style = document.createElement('style');
      style.id = 'dz-ads-style';
      style.type = 'text/css';
      style.textContent = ADS_CSS;
      var target = document.head || document.documentElement;
      if (target) target.appendChild(style);
    } catch (e) { /* ignore */ }
  }
  installCss();
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', installCss, { once: true });
  }

  // ---------- Open the real player immediately (skip the ad overlay) ----------
  // The site mounts the embedded player through window.__tbxMat(box), normally
  // after the ad layer is clicked or times out. Calling it directly reveals the
  // real player without waiting and removes the ad layer.
  function revealPlayers() {
    try {
      if (typeof window.__tbxMat !== 'function') return;
      var boxes = document.querySelectorAll('[data-player][data-tbx]');
      for (var i = 0; i < boxes.length; i++) {
        try { window.__tbxMat(boxes[i]); } catch (e) { /* ignore */ }
      }
    } catch (e) { /* ignore */ }
  }
  function revealSchedule() {
    revealPlayers();
    window.setTimeout(revealPlayers, 350);
    window.setTimeout(revealPlayers, 900);
    window.setTimeout(revealPlayers, 1800);
  }
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', revealSchedule, { once: true });
  } else {
    revealSchedule();
  }
  try { window.addEventListener('load', revealPlayers, { once: true }); } catch (e) {}

  // ---------- Ad video neutralization ----------
  function killAdVideos() {
    try {
      var vids = document.querySelectorAll('[data-tbx-layer] video, .tbx video');
      for (var i = 0; i < vids.length; i++) {
        var v = vids[i];
        try { v.pause(); } catch (e) {}
        try { if (v.src && v.src.indexOf('blob:') === 0) v.removeAttribute('src'); } catch (e) {}
      }
    } catch (e) { /* ignore */ }
  }

  var AD_SELECTOR = '[data-tbx-layer], .tbx, ins.adsbygoogle, [id*="monetag"], [class*="monetag"], [data-ad-slot], [data-ad-client], iframe[src*="llvpn"], iframe[src*="monetag"], iframe[src*="googlesyndication"], iframe[src*="doubleclick"]';

  window.__dzSetAdBlock = function (on) {
    window.__dzAdBlock = !!on;
    try {
      document.documentElement.classList.toggle('dz-noads', !!on);
    } catch (e) {}
    installCss();
    if (on) killAdVideos();
  };

  // ---------- Click / popup / redirect control ----------
  try {
    window.open = function (url) {
      // All popups are cancelled at the WebView level. Site-internal links are
      // loaded in the same WebView; external links are confirmed with the user.
      try {
        if (url) {
          var u = new URL(String(url), location.href);
          if (u.protocol === 'http:' || u.protocol === 'https:') {
            if (isSiteHost(u.hostname)) { location.href = u.href; }
            else { send('open', { u: u.href }); }
          }
        }
      } catch (e) {}
      return null;
    };
  } catch (e) { /* ignore */ }

  document.addEventListener('click', function (e) {
    var target = e.target;
    if (!target || !target.closest) return;

    // Always block clicks on ad containers (both enabled and disabled states)
    // only when ad blocking is enabled.
    if (window.__dzAdBlock) {
      var adEl = target.closest(AD_SELECTOR);
      if (adEl) {
        e.preventDefault();
        e.stopPropagation();
        return;
      }
    }

    var a = target.closest('a[href]');
    if (!a) return;
    var rawHref = a.getAttribute('href') || '';
    if (rawHref.indexOf('javascript:') === 0) {
      return;
    }
    var u;
    try { u = new URL(a.href, location.href); } catch (err) { return; }
    if (u.protocol !== 'http:' && u.protocol !== 'https:') return;

    var sameSite = isSiteHost(u.hostname);
    var opensNew = a.target === '_blank' || a.target === '_new';

    if (opensNew) {
      e.preventDefault();
      if (sameSite) {
        location.href = u.href;
      } else {
        send('open', { u: u.href });
      }
      return;
    }
    if (!sameSite && !e.isTrusted) {
      // Synthetic (script generated) clicks to external sites are blocked.
      e.preventDefault();
      return;
    }
    if (!sameSite) {
      e.preventDefault();
      send('open', { u: u.href });
    }
  }, true);

  // ---------- Dynamic ad element cleanup ----------
  // Batched with requestAnimationFrame so busy pages do not cause layout jank.
  try {
    var pendingNodes = [];
    var cleanupScheduled = false;
    function flushAdNodes() {
      cleanupScheduled = false;
      var nodes = pendingNodes;
      pendingNodes = [];
      if (!window.__dzAdBlock) return;
      for (var i = 0; i < nodes.length; i++) {
        var node = nodes[i];
        if (!node || !node.isConnected) continue;
        try {
          if (node.matches && node.matches(AD_SELECTOR)) {
            node.style.setProperty('display', 'none', 'important');
            if (node.querySelectorAll) {
              var inner = node.querySelectorAll('video');
              for (var k = 0; k < inner.length; k++) { try { inner[k].pause(); } catch (e) { /* ignore */ } }
            }
          }
        } catch (e) { /* ignore */ }
      }
    }
    var observer = new MutationObserver(function (mutations) {
      if (!window.__dzAdBlock) return;
      var addedAny = false;
      for (var i = 0; i < mutations.length; i++) {
        var added = mutations[i].addedNodes;
        for (var j = 0; j < added.length; j++) {
          var n = added[j];
          if (n && n.nodeType === 1) { pendingNodes.push(n); addedAny = true; }
        }
      }
      if (!addedAny) return;
      if (pendingNodes.length > 200) pendingNodes.splice(0, pendingNodes.length - 200);
      if (!cleanupScheduled) {
        cleanupScheduled = true;
        (window.requestAnimationFrame || window.setTimeout)(flushAdNodes, 16);
      }
    });
    observer.observe(document.documentElement, { childList: true, subtree: true });
  } catch (e) { /* ignore */ }

  // Default state: ad blocking is enabled until the app says otherwise.
  window.__dzSetAdBlock(true);
})();
