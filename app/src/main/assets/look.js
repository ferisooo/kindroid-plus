// Kindroid+ themes: Kindroid's pages in warm colours, with ready-made, hand-drawn art (soft and
// layered, neither flat nor 3D): glossy message boxes and buttons, painted forests behind the
// pages, Noto's pictures for icons and emoji, rounded letters. Nothing is drawn here: every
// picture is a file from assets/art (cut and coloured by tools/art/make.py).
//
// The app runs this on Kindroid's pages wrapped as (function (KP_BRIDGE, KP_VERSION) { ... })(…).
// It reads the same settings() as slides.js ("look": the theme's name and colours, empty for the
// plain look; "bubbles") and only adds styles and data-kpl… marks, so the plain look takes
// everything off again. Nothing of Kindroid's is moved, replaced or rewritten: React keeps its page.
(function () {
  if (window.__kpLook) return;
  window.__kpLook = true;

  var bridge = window[KP_BRIDGE];
  var TICK_MS = 250;
  var SCAN_MS = 1000;      // looks over the page's buttons and icons this often, if it changed
  var HOME = '/__kindroidplus/art/';
  var last = {css: '', scan: 0, dirty: true, on: false, look: null, pictures: null};

  function config() {
    try { return JSON.parse(bridge.settings()); } catch (e) { return {}; }
  }

  function address(name) {
    return HOME + name + '?v=' + KP_VERSION;
  }

  function file(name) {
    return 'url("' + address(name) + '")';
  }

  /** A piece of the theme's own art. */
  function art(name) {
    return file(last.look.name + '/' + name + '.webp');
  }

  // ---- Styles ----

  /**
   * How much of each picture's edges are corners (top, right, bottom, left, in its own pixels:
   * the same numbers as in make.py and Look.kt), and how round its corner is when shown at a
   * quarter of its size.
   */
  var CUTS = {
    card: [70, 78, 78, 78, 19], me: [70, 78, 78, 78, 19], kin: [70, 78, 78, 78, 19], pill: [64, 80, 72, 80, 19],
    well: [48, 44, 40, 44, 11], tile: [76, 85, 85, 85, 12]
  };

  /**
   * A box of any size from one picture: the corners keep their look, only the middle stretches.
   * [r]: how round the corners should be; 0: fully round ends (the browser shrinks edges that are
   * too wide for the box until they fit). [low]: how far the shadow hangs out at the bottom.
   */
  function slab(name, r, low) {
    var c = CUTS[name.split('-')[0]], k = r ? r / c[4] / 4 : 2;
    var edges = c.slice(0, 4).map(function (v) { return (v * k).toFixed(1) + 'px'; }).join(' ');
    return 'border-image:' + art(name) + ' ' + c.slice(0, 4).join(' ') + ' fill / ' + edges + ' / 0 0 ' + (low === undefined ? 2 : low) + 'px 0 stretch !important;';
  }

  function bubble(side) {
    return '[class*="_bubble-' + side + '"]:not([class*="_bubble-bare"]):not([class*="_bubble-wrap"])';
  }

  var RADII = [6, 8, 10, 12, 14, 16, 20, 24, 28];
  // The kinds of buttons: in the theme's colour, dark, or light (see [buttonKind]).
  var PILLS = {main: 'pill', night: 'pill-night', paper: 'pill-off'};
  var CARDS = {main: 'card', night: 'card-night', paper: 'card-paper'};
  var WELLS = {night: 'well-night', paper: 'well'};
  var WORDS = '"KP Words","KP Emoji",system-ui,sans-serif';
  var TITLE = '"KP Title","KP Emoji",system-ui,sans-serif';

  function mix(a, part, b) {
    return 'color-mix(in oklab,' + a + ' ' + part + '%,' + b + ')';
  }

  function tokens(selector, list) {
    return selector + '{' + Object.keys(list).map(function (k) { return '--' + k + ':' + list[k] + ' !important;'; }).join('') + '}';
  }

  function loggingIn() {
    return /^\/login/.test(location.pathname);
  }

  /** Letters, and the colours Kindroid's pages are made of (they're all named values on <html>). */
  function pageCss(t) {
    var css = '';
    [['KP Words', 'words', '100 650'], ['KP Words', 'words-bold', '651 1000'], ['KP Title', 'title', '100 1000'], ['KP Emoji', 'emoji', '100 1000']].forEach(function (f) {
      css += '@font-face{font-family:"' + f[0] + '";src:' + file('fonts/' + f[1] + '.ttf') + ';font-weight:' + f[2] + ';font-display:swap;}';
    });
    css += tokens('html', {
      'v2-font-sans': WORDS, 'v2-font-default': WORDS, 'v2-font-mono': WORDS,
      'v2-type-title-family': TITLE, 'v2-type-page-title-family': TITLE, 'v2-type-section-title-family': TITLE, 'v2-type-display-family': TITLE,
      'color-cta': t.main, 'landing-cta': t.main, 'v2-on-accent': t.bright
    }) + 'body{font-family:' + WORDS + ' !important;}';
    // The painted forest behind the pages, with a veil of [colour] over it so words stand out.
    var forest = function (name, colour, from, to) {
      var c = function (part) { return 'color-mix(in srgb,' + colour + ' ' + part + '%,transparent)'; };
      return 'linear-gradient(' + c(from) + ',' + c(to) + '),' + art(name) + ' center bottom/cover no-repeat';
    };
    var grey = mix(t.cream, 66, t.night), soft = mix(t.main, 60, t.cream), band = mix(t.main, 15, t.night);
    css += tokens('html.v2-dark', {
      'v2-background': t.night, 'v2-text-primary': t.cream, 'v2-text-secondary': grey, 'v2-placeholder': grey,
      'v2-warm-text-secondary': grey, 'v2-warm-placeholder': grey, 'chat-bubble-text-other': t.cream, 'chat-text-muted': grey,
      'v2-surface': mix(t.main, 9, t.night), 'v2-surface-secondary': mix(t.main, 16, t.night), 'v2-sheet-bg': mix(t.main, 9, t.night),
      'color-coral': mix(t.main, 78, t.cream), 'v2-accent-text': soft, 'chat-bubble-self': t.main, 'chat-thought-pill-bg': mix(t.main, 26, t.night),
      'v2-cta-strong-bg': t.cream, 'v2-cta-strong-text': t.words, 'v2-switch-on-track': t.main, 'v2-switch-thumb-on': t.cream,
      'v2-call-transcript-focus-bg': t.night, 'v2-community-card-bg': mix(t.main, 11, t.night),
      'v2-page-gradient': forest('scene-night', t.night, 20, 45)
    });
    css += tokens('html.v2-dark', ['blue', 'neutral', 'green', 'apricot', 'blush', 'lilac', 'cream', 'stone'].reduce(function (o, n) {
      o['v2-community-card-band-' + n] = band;
      return o;
    }, {}));
    css += tokens('html.v2-route:not(.v2-dark)', {
      'v2-background': mix(t.paper, 60, '#fff'), 'v2-text-primary': t.words, 'color-coral': t.deep, 'v2-accent-text': t.deep,
      'v2-page-gradient': forest('scene', mix(t.paper, 50, '#fff'), 60, 60)
    });
    // The login page has a light page of its own.
    if (loggingIn()) css += tokens('html:not(.v2-dark),html:not(.v2-dark) body', {'v2-auth-background': forest('scene', mix(t.paper, 50, '#fff'), 50, 50)});
    return css;
  }

  function lookCss(cfg) {
    var t = last.look, css = pageCss(t);
    // Message boxes. See-through ones have coloured words, solid ones white.
    var size = {solid: '', glass: '-55', clear: '-25'}[cfg.bubbles];
    [['self', 'me', t.me], ['other', 'kin', t.kin]].forEach(function (s) {
      var b = 'html ' + bubble(s[0]), see = cfg.bubbles !== 'solid';
      css += [''].concat([' p', ' span', ' em', ' i', ' strong', ' b', ' a', ' li', ' h1', ' h2', ' h3', ' blockquote'])
        .map(function (w) { return b + w; }).join(',') + '{color:' + (see ? s[2] : '#fff8f2') + ' !important;}';
      if (size === undefined) return;
      css += b + '{border:0 solid transparent !important;border-radius:20px !important;box-shadow:none !important;background:transparent !important;' +
        'text-shadow:0 1px 2px rgba(0,0,0,' + (see ? '.85),0 0 5px rgba(0,0,0,.45)' : '.45)') + ';' + slab(s[1] + size, 19, 3) + '}';
    });
    // Buttons and places to type, by how round they are (marked by [scanButtons]). The picture
    // covers Kindroid's own colour (kept under it, rounder, so it never peeks out).
    Object.keys(PILLS).forEach(function (kind) {
      css += '[data-kpl="pill-' + kind + '"]{border-radius:999px !important;' + slab(PILLS[kind], 0) + '}';
      RADII.forEach(function (r) {
        css += '[data-kpl="card-' + kind + '-' + r + '"]{border-radius:' + (r + 3) + 'px !important;' + slab(CARDS[kind], Math.max(r, 9)) + '}';
      });
    });
    Object.keys(WELLS).forEach(function (kind) {
      RADII.forEach(function (r) {
        css += '[data-kpl="well-' + kind + '-' + r + '"]{border-radius:' + (r + 3) + 'px !important;' + slab(WELLS[kind], Math.min(r, 16), 0) + '}';
      });
    });
    css += '[data-kpl]{box-shadow:none !important;}[data-kpl^="pill"]:active,[data-kpl^="card"]:active{translate:0 1px;filter:brightness(.9);}';
    css += '[data-kpl^="pill-main"],[data-kpl^="card-main"]{color:' + t.bright + ' !important;' +
      (t.bright === '#ffffff' ? 'text-shadow:0 1px 2px rgba(0,0,0,.45);' : '') + '}';
    css += '[data-kpl*="-paper"]{color:' + t.words + ' !important;}';
    // Kindroid's line icons: the lines go, a picture shows in their place (see [scanIcons]).
    css += 'svg[data-kpl-icon]{background-position:center !important;background-repeat:no-repeat !important;background-size:contain !important;}' +
      'svg[data-kpl-icon^="signs"]{background-size:86% 86% !important;}svg[data-kpl-icon]>*{visibility:hidden !important;}';
    Object.keys(ICONS).forEach(function (n) {
      n = n.replace('?', '');
      (/^[0-9]/.test(n) ? ['icons/' + n] : ['signs/' + n, 'signs/' + n + '-dark']).forEach(function (f) {
        css += 'svg[data-kpl-icon="' + f + '"]{background-image:' + file(f + '.webp') + ' !important;}';
      });
    });
    // The app's own pieces on the page: ✨ Write it for me, and the ⭐ screen.
    var button = 'background:transparent !important;border:0 solid transparent !important;box-shadow:none !important;color:' + t.bright + ' !important;' +
      'font-family:' + TITLE + ' !important;' + slab('pill', 0);
    css += '#kp-new-kin{padding:6px 15px 8px !important;' + button + '}' +
      '#kp-favorites,#kp-favorites *{font-family:' + WORDS + ' !important;}' +
      '#kp-favorites{color:' + t.words + ' !important;background:' + art('scene') + ' center bottom/cover no-repeat fixed ' + t.paper + ' !important;}' +
      '#kp-favorites>div:first-child{background:transparent !important;margin:8px 8px 2px;padding:14px 16px 17px !important;' + slab('tile', 12) + '}' +
      '#kp-favorites>div:first-child>div{font-weight:800 !important;}' +
      '#kp-favorites>div:first-child button{padding:8px 20px 11px !important;' + button + '}' +
      '#kp-favorites>div:last-child{gap:7px !important;padding:7px 10px 20px !important;}' +
      '#kp-favorites [data-kp-cell]{overflow:visible !important;border-radius:15px !important;background:transparent !important;padding:5px 6px 8px 5px;' +
      'outline:0 !important;' + slab('tile', 12, 0) + '}' +
      '#kp-favorites [data-kp-cell]:has([data-kp-star="1"]){' + slab('tile-on', 12, 0) + '}' +
      '#kp-favorites [data-kp-cell] img{border-radius:9px !important;}' +
      '#kp-favorites [data-kp-star]{font-size:0 !important;width:28px;height:28px;right:10px !important;top:9px !important;' +
      'background:' + file('icons/2b50.webp') + ' center/contain no-repeat;filter:drop-shadow(0 1px 2px rgba(0,0,0,.5));}' +
      '#kp-favorites [data-kp-star="0"]{filter:grayscale(1) brightness(1.25) drop-shadow(0 1px 2px rgba(0,0,0,.5));opacity:.75;}' +
      '#kp-favorites [data-kp-tag]{left:12px !important;bottom:14px !important;}' +
      '#kp-favorites [data-key]{right:9px !important;bottom:11px !important;' + button + '}' +
      // (The 📌 of the one that's the wallpaper is in full colour, the others are faded.)
      '#kp-favorites [data-key][data-kp-on="0"]{filter:grayscale(.85);opacity:.7 !important;}';
    return css;
  }

  function style(id, css) {
    var el = document.getElementById(id);
    if (!el) {
      el = document.createElement('style');
      el.id = id;
      // After slides.js's own styles, so these win where both say something.
      (document.head || document.documentElement).appendChild(el);
    }
    if (el.textContent !== css) el.textContent = css;
  }

  // ---- Colours ----

  /** "rgb(…)", "rgba(…)" or "color(srgb …)" as [r, g, b, a] (0-255, a 0-1), or null for anything else. */
  function rgba(c) {
    var m = /^(rgba?|color)\(([^)]+)\)$/.exec(c || '');
    if (!m) return null;
    var p = m[2].replace(/^srgb /, '').split(/[ ,\/]+/).filter(Boolean).map(parseFloat), k = m[1] === 'color' ? 255 : 1;
    return p.length < 3 || p.some(isNaN) ? null : [p[0] * k, p[1] * k, p[2] * k, p.length > 3 ? p[3] : 1];
  }

  function light(c) {
    return (0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]) / 255;
  }

  function painted(cs) {
    var c = rgba(cs.backgroundColor);
    // (A colour written another way, like oklab(…), is a real one.)
    return (c ? c[3] > 0.05 : !!cs.backgroundColor && cs.backgroundColor !== 'transparent') || /gradient/.test(cs.backgroundImage || '');
  }

  function near(c, hex) {
    return [1, 3, 5].every(function (at, i) { return Math.abs(c[i] - parseInt(hex.slice(at, at + 2), 16)) < 26; });
  }

  function ours(el) {
    return !!el.closest('[data-kp-slides], #kp-favorites, #kp-new-kin');
  }

  function mark(el, name, value) {
    if (value) {
      if (el.getAttribute(name) !== value) el.setAttribute(name, value);
    } else if (el.hasAttribute(name)) {
      el.removeAttribute(name);
    }
  }

  function nearest(r) {
    return RADII.reduce(function (a, b) { return Math.abs(b - r) < Math.abs(a - r) ? b : a; });
  }

  /** Whether the page right here is a light one (Kindroid's login page, or its light theme). */
  function onLight() {
    return !document.documentElement.classList.contains('v2-dark') && light(rgba(getComputedStyle(document.body).color) || [255, 255, 255, 1]) < 0.5;
  }

  // ---- Buttons and boxes to type in ----

  var BUTTONS = 'button, [role="button"], [role="menuitem"], [role="tab"], a, li, input[type="submit"]';

  // Kindroid's own colour for its main buttons, where it's written out (its login page, a few others).
  var KINDROIDS = ['#c4422e', '#c04e2e', '#964f43'];

  /** Which art a button gets ("pill-main", "card-night-12"…), or "" to leave it as it is. */
  function buttonKind(el, bright) {
    if (ours(el) || el.closest('svg') || el.closest('[class*="_bubble-wrap"] [class*="_bubble-bare"]')) return '';
    var w = el.offsetWidth, h = el.offsetHeight;
    if (w < 24 || h < 24 || h > 220 || (h > 120 && w > innerWidth * 0.95)) return '';
    var cs = getComputedStyle(el);
    if (!painted(cs) || cs.display === 'inline') return '';
    // A picture with its own frame (a selfie, an avatar) stays a picture.
    if (/url\(/.test(cs.backgroundImage || '')) return '';
    var media = el.querySelector('img, video, canvas');
    if (media && media.offsetWidth > w * 0.7 && media.offsetHeight > h * 0.7) return '';
    // In the theme's colour, dark or light. One in a colour of its own (a red "Delete") keeps it.
    var c = rgba(cs.backgroundColor), kind = bright ? 'paper' : 'night';
    if (c && c[3] > 0.5) {
      if ([last.look.main, last.look.deep].concat(KINDROIDS).some(function (own) { return near(c, own); })) kind = 'main';
      else if (light(c) > 0.7) kind = 'paper';
      else if (Math.max(c[0], c[1], c[2]) - Math.min(c[0], c[1], c[2]) > 90) return '';
    }
    var r = parseFloat(cs.borderTopLeftRadius) || 0;
    if (/%$/.test(cs.borderTopLeftRadius)) r = r / 100 * Math.min(w, h);
    // (Once it has its art, its own corners are rounder than they were: what it was is kept.)
    var had = (el.getAttribute('data-kpl') || '').split('-');
    if (had[0] === 'pill') return 'pill-' + kind;
    if (had[0] === 'card') return 'card-' + kind + '-' + had[2];
    if (r >= Math.min(w, h) / 2 - 2) return h <= 92 ? 'pill-' + kind : '';
    return r >= 4 ? 'card-' + kind + '-' + nearest(Math.min(r, h / 2)) : '';
  }

  /** The box round a place to type (the field itself, or the painted box that hugs it). */
  function typingBox(field, bright) {
    for (var el = field, up = 0; el && up < 3; el = el.parentElement, up++) {
      if (el.offsetHeight > field.offsetHeight + 90 || el.offsetWidth < 60) return null;
      var had = (el.getAttribute('data-kpl') || '').split('-');
      if (had[0] === 'well') return {el: el, kind: 'well-' + (bright ? 'paper' : 'night') + '-' + had[2]};
      var cs = getComputedStyle(el), r = parseFloat(cs.borderTopLeftRadius) || 0;
      var edged = parseFloat(cs.borderTopWidth) > 0 && cs.borderTopStyle !== 'none';
      if ((painted(cs) || edged) && r >= 4) return {el: el, kind: 'well-' + (bright ? 'paper' : 'night') + '-' + nearest(Math.min(r, el.offsetHeight / 2, 28))};
    }
    return null;
  }

  function scanButtons() {
    var found = [], seen = new Set(), bright = onLight();
    Array.prototype.forEach.call(document.querySelectorAll('textarea, input:not([type]), input[type="text"], input[type="search"], input[type="email"], input[type="password"], input[type="number"]'), function (f) {
      // (In the chat's bar only the buttons are dressed; its box stays see-through if the bars are.)
      if (!f.offsetWidth || ours(f) || f.closest('[data-kp-clear]')) return;
      var box = typingBox(f, bright);
      if (box && !seen.has(box.el)) { seen.add(box.el); found.push([box.el, box.kind]); }
    });
    Array.prototype.forEach.call(document.querySelectorAll(BUTTONS), function (el) {
      if (seen.has(el)) return;
      seen.add(el);
      found.push([el, el.offsetWidth ? buttonKind(el, bright) : '']);
    });
    Array.prototype.forEach.call(document.querySelectorAll('[data-kpl]'), function (el) {
      if (!seen.has(el)) found.push([el, '']);
    });
    found.forEach(function (f) { mark(f[0], 'data-kpl', f[1]); });
  }

  // ---- Kindroid's line icons as pictures ----
  // Known by their shape: [shapeOf] makes a short name of an icon's lines. One that isn't here
  // (Kindroid changed or added it) stays as Kindroid draws it. Names with numbers are Noto's
  // pictures, the others the game kit's white signs; "?" ones are things to switch on (a heart, a
  // star): a picture once they're filled in.
  var ICONS = {
    'check': '4kafgv tl8rtv 1ttkmr1', 'cross': '1yjv7ku 5u7kt9 1a0c0dj 1haqzcw', 'down': 'u3db27 1t4thuj', 'left': '1ionptw',
    'right': '1wk2crr 13o08kt', 'up': 'x9g5tc', 'arrow-down': '1npfuf2', 'arrow-left': '1o3ngl', 'arrow-right': 'lrkor8', 'download': 'dyz62g',
    'upload': '1m0n4e1 ikcly5', 'grid': '1h0w9gl', 'question': 'u0vqsn', 'info': 'kioehi', 'list': '8sxzi7', 'dots': '1t2tkeq 1lfphs8',
    'pause': 'togkfs 17clkyl', 'plus': '1r96kg3', 'refresh': '11we3ov 3btft0', 'again': '10iukxk 6avl5j', 'share': '7hf31d', 'bin': '58tasu',
    'person': 'qll9h9 ukxg26 v06yqc 30wlzx 2sgukv 9lbr71', 'people': 'bix74', '26a0': 'wdab5 a441b7', '1f4f8': '16xsem', '1f4ca': 'mp354v',
    '1f514': 'sfnvq5', '1f4d5': 'pqkhoi', '1f4d6': '1424c8n', '1f4e6': 'r6iopd', '1f4bc': 'xqepyu', '1f4c5': '2ld9xz', '1f4f7': '1ly4lb2',
    '1f552': '1fpgm4w xahs9v 1hpgzng', '1f9ed': '1nozhgt 1pe7kd9', '1f4cb': 'zlwuce', '1f4b3': '1ydmx7y', '270f': 'i5i4ok', '1f4dd': '16lrrwu y1pf5g',
    '1f4c4': '1il9z7s', '1f39e': '3j4rwg', '1f6a9': '9e0bpo 1xm259t 1agd9ra', '1f4c1': 'f5zutf', '1f381': 'b06c55', '1f30d': '13qxz2l',
    '1f3e0': '11m19dg', '1f5bc': 'dajd34 1spr4jy', '1f517': '1v26', '1f512': 'dwknt7', '1f6aa': 'j8y3uj', '1f5fa': '10xfm8s', '1f4cd': 'negted',
    '1f4ac': '2idjbu 247tno 1i6yhxi', '1f399': '8odlm5 1kbnhip', '1f319': '1m2v0do', '1f4de': '1mj43yp', '1f50d': 'rtx7i8 1nxi1x5',
    '1f48c': '14qdwnl', '2699': '1kfzc9r', '1f6e1': '8wy3jb 2rkzz4', '1f6ab': 'a6cc3d', '1f39a': '1hxuy7k', '1f4f1': '7oe5bt',
    '1f642': 'q2evcn 1mdhbpx 1xfrex6', '2600': '1cfl8hn', '1f3f7': '1iw6pwo', '1f513': '38bfvw', '1f4f9': '1feupnj', '1f50a': '94b4eh',
    '1f507': 'kgs7xu', '26a1': '1qipy76', '1f58c': 'z0wc6g 1269zh5', '1f4da': 'n1h37r', '1f6df': '1ox4usu', '1f389': '1mbn3mo', '1f4cc': '1czy2e1',
    '1fa84': '6jrf73 lacmkx', '2728': 'cfack5', '2b50': 'yhjgtq', '1f3c0': '1j7x018', '1f3c8': 'iguw75', '1f34e': '1g5d0qf', '1f354': '1fs941a',
    '1f436': 'fkedzw 537zbq', '1f4a1': 'hfqh2q oewwpr', '1f697': 'ix2yoo 83hxc6', '?1f516': 'o8vyh2', '?2764': '1q7dtak', '?2b50': '1skgqwg',
    '?1f44e': '16tu5d', '?1f44d': '1k8ag5t'
  };
  var SHAPES = {path: ['d'], circle: ['cx', 'cy', 'r'], ellipse: ['cx', 'cy', 'rx', 'ry'], rect: ['x', 'y', 'width', 'height'],
    line: ['x1', 'y1', 'x2', 'y2'], polyline: ['points'], polygon: ['points']};
  var iconOf = {};
  Object.keys(ICONS).forEach(function (n) { ICONS[n].split(' ').forEach(function (s) { iconOf[s] = n; }); });

  function shapeOf(svg) {
    var s = '';
    Array.prototype.forEach.call(svg.querySelectorAll(Object.keys(SHAPES).join(',')), function (el) {
      var tag = el.tagName.toLowerCase();
      s += tag[0] + tag[tag.length - 1] + SHAPES[tag].map(function (a) { return el.getAttribute(a) || ''; }).join(',') + ';';
    });
    var h = 0x811c9dc5;
    for (var i = 0; i < s.length; i++) h = Math.imul(h ^ s.charCodeAt(i), 0x01000193) >>> 0;
    return h.toString(36);
  }

  /** The pictures only take over once one has really loaded (a page could forbid them). */
  function checkPictures() {
    if (last.pictures !== null) return;
    last.pictures = false;
    var img = new Image();
    img.onload = function () { last.pictures = last.dirty = true; };
    img.src = address('signs/dots.webp');
  }

  function scanIcons() {
    if (!last.pictures) return;
    var marks = [];
    Array.prototype.forEach.call(document.querySelectorAll('svg'), function (svg) {
      var box = svg.getBoundingClientRect(), w = box.width, h = box.height;
      if (!w || !h) return;
      var name = '';
      // Small, roughly square ones are icons; waveforms, charts and big drawings are left alone.
      if (w >= 9 && h >= 9 && w <= 72 && h <= 72 && w / h <= 1.8 && h / w <= 1.8 && !svg.parentElement.closest('svg') && !svg.closest('[role="slider"]')) {
        name = iconOf[shapeOf(svg)] || '';
      }
      if (name) {
        var first = getComputedStyle(svg.querySelector(Object.keys(SHAPES).join(','))), fill = rgba(first.fill);
        if (name[0] === '?') name = first.fill !== 'none' && (!fill || fill[3] > 0.3) && parseFloat(first.fillOpacity) > 0.3 ? name.slice(1) : '';
      }
      if (name) {
        var c = rgba(getComputedStyle(svg).color);
        name = /^[0-9]/.test(name) ? 'icons/' + name : 'signs/' + name + (c && light(c) < 0.45 ? '-dark' : '');
      }
      marks.push([svg, name]);
    });
    marks.forEach(function (m) { mark(m[0], 'data-kpl-icon', m[1]); });
  }

  // ---- On and off ----

  function takeOff() {
    var el = document.getElementById('kp-look');
    if (el) el.parentNode.removeChild(el);
    ['data-kpl', 'data-kpl-icon'].forEach(function (a) {
      Array.prototype.forEach.call(document.querySelectorAll('[' + a + ']'), function (e) { e.removeAttribute(a); });
    });
    last.on = false;
    last.css = '';
  }

  function tick() {
    if (document.visibilityState === 'hidden' || !document.body) return;
    var cfg = config();
    if (!cfg.look || !cfg.look.name) {
      if (last.on) takeOff();
      return;
    }
    last.on = true;
    last.look = cfg.look;
    checkPictures();
    var now = cfg.look.name + cfg.bubbles + loggingIn();
    if (last.css !== now || !document.getElementById('kp-look')) {
      last.css = now;
      style('kp-look', lookCss(cfg));
      last.dirty = true;
    }
    // Looks the page over when something on it changed, and every few seconds anyway (colours
    // can change without the page's pieces changing).
    var since = Date.now() - last.scan;
    if ((last.dirty && since >= SCAN_MS) || since >= 4000) {
      last.scan = Date.now();
      last.dirty = false;
      scanButtons();
      scanIcons();
    }
  }

  new MutationObserver(function (changes) {
    // Our own marks and the slideshow's pictures don't count.
    for (var i = 0; i < changes.length && !last.dirty; i++) {
      var t = changes[i].target;
      if (!(t.nodeType === 1 && t.closest && t.closest('[data-kp-slides], head'))) last.dirty = true;
    }
  }).observe(document.documentElement, {childList: true, subtree: true, attributes: true, attributeFilter: ['class', 'd', 'fill', 'aria-expanded', 'data-kp-clear']});
  setInterval(tick, TICK_MS);
  tick();
})();
