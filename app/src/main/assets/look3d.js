// Kindroid+ "3D look": Kindroid's pages with rendered 3D letters, message boxes, buttons, icons
// and emoji. Everything you see is a picture (made in Blender, see tools/3d), no drawn shapes.
//
// The app runs this on Kindroid's pages wrapped as (function (KP_BRIDGE, KP_VERSION) { ... })(…).
// It reads the same settings() as slides.js ("look3d" on or off, "bubbles") and only adds styles
// and data-kp3… marks, so switching it off takes everything off again. Nothing of Kindroid's is
// moved, replaced or rewritten: React keeps its page.
//
// - Letters are fonts whose letters are pictures (the kind colour emoji use), so messages stay
//   normal text: they wrap, can be copied, and words with other letters (日本…) use the phone's own.
//   Mint for the owner's messages, pink for the Kin's, white and grey for the rest (dark on light pages).
// - Emoji: Microsoft's Fluent Emoji 3D, the same way.
// - Boxes and buttons keep Kindroid's colours: a picture of only light and shade (a thick, glossy
//   slab) is laid over them with border-image.
// - Kindroid's line icons are turned into shaded pictures here, lit by a photo of a 3D pearl.
(function () {
  if (window.__kpLook3d) return;
  window.__kpLook3d = true;

  var bridge = window[KP_BRIDGE];
  var TICK_MS = 250;
  var SCAN_MS = 1000;      // looks over the page's buttons and words this often, if it changed
  var HOME = '/__kindroidplus/3d/';
  var last = {css: '', scan: 0, dirty: true, on: false};

  function config() {
    try { return JSON.parse(bridge.settings()); } catch (e) { return {}; }
  }

  function file(name) {
    return 'url("' + HOME + name + '?v=' + KP_VERSION + '")';
  }

  // ---- Styles ----

  // Which emoji are in which of the three fonts (printed by tools/3d/fonts.py).
  var EMOJI = {
    things: 'U+203C,U+2049,U+2139,U+2194-2199,U+21A9-21AA,U+231A-231B,U+2328,U+23CF,U+23E9-23F3,U+23F8-23FA,U+24C2,U+25AA-25AB,U+25B6,U+25C0,U+25FB-25FE,U+2600-2604,U+260E,U+2611,U+2614-2615,U+2618,U+2620,U+2622-2623,U+2626,U+262A,U+262E-262F,U+2638-263A,U+2640,U+2642,U+2648-2653,U+265F-2660,U+2663,U+2665-2666,U+2668,U+267B,U+267E-267F,U+2692-2697,U+2699,U+269B-269C,U+26A0-26A1,U+26A7,U+26AA-26AB,U+26B0-26B1,U+26BD-26BE,U+26C4-26C5,U+26C8,U+26CE-26CF,U+26D1,U+26D3-26D4,U+26E9-26EA,U+26F0-26F5,U+26F7-26F8,U+26FA,U+26FD,U+2702,U+2705,U+2708-2709,U+270F,U+2712,U+2714,U+2716,U+271D,U+2721,U+2728,U+2733-2734,U+2744,U+2747,U+274C,U+274E,U+2753-2755,U+2757,U+2763-2764,U+2795-2797,U+27A1,U+27B0,U+27BF,U+2934-2935,U+2B05-2B07,U+2B1B-2B1C,U+2B50,U+2B55,U+3030,U+303D,U+3297,U+3299,U+1F004,U+1F0CF,U+1F170-1F171,U+1F17E-1F17F,U+1F18E,U+1F191-1F19A,U+1F201-1F202,U+1F21A,U+1F22F,U+1F232-1F23A,U+1F250-1F251,U+1F300-1F321,U+1F324-1F384,U+1F386-1F393,U+1F396-1F397,U+1F399-1F39B,U+1F39E-1F3C1,U+1F3C5-1F3C6,U+1F3C8-1F3C9,U+1F3CD-1F3F0,U+1F3F3-1F3F5,U+1F3F7-1F3FA,U+1F400-1F441,U+1F444-1F445,U+1F451-1F465,U+1F46A,U+1F46F,U+1F479-1F47B,U+1F47D-1F480,U+1F484,U+1F488-1F48E,U+1F490,U+1F492-1F4A9,U+1F4AB-1F4FD,U+1F4FF-1F53D,U+1F549-1F54E,U+1F550-1F567,U+1F56F-1F570,U+1F573,U+1F576-1F579,U+1F587,U+1F58A-1F58D,U+1F5A4-1F5A5,U+1F5A8,U+1F5B1-1F5B2,U+1F5BC,U+1F5C2-1F5C4,U+1F5D1-1F5D3,U+1F5DC-1F5DE,U+1F5E1,U+1F5E3,U+1F5E8,U+1F5EF,U+1F5F3,U+1F5FA-1F644,U+1F648-1F64A,U+1F680-1F6A2,U+1F6A4-1F6B3,U+1F6B7-1F6BF,U+1F6C1-1F6C5,U+1F6CB,U+1F6CD-1F6D2,U+1F6D5-1F6D7,U+1F6DC-1F6E5,U+1F6E9,U+1F6EB-1F6EC,U+1F6F0,U+1F6F3-1F6FC,U+1F7E0-1F7EB,U+1F7F0,U+1F90D-1F90E,U+1F910-1F917,U+1F91D,U+1F920-1F925,U+1F927-1F92F,U+1F93A,U+1F93C,U+1F93F-1F945,U+1F947-1F976,U+1F978-1F9AF,U+1F9B4,U+1F9B7,U+1F9BA,U+1F9BC-1F9CC,U+1F9D0,U+1F9DE-1F9FF,U+1FA70-1FA7C,U+1FA80-1FA88,U+1FA90-1FABD,U+1FABF-1FAC2,U+1FACE-1FADB,U+1FAE0-1FAE8',
    people: 'U+261D,U+26F9,U+270A-270D,U+1F385,U+1F3C2-1F3C4,U+1F3C7,U+1F3CA-1F3CC,U+1F442-1F443,U+1F446-1F450,U+1F466-1F469,U+1F46B-1F46E,U+1F470-1F478,U+1F47C,U+1F481-1F483,U+1F485-1F487,U+1F48F,U+1F491,U+1F4AA,U+1F574-1F575,U+1F57A,U+1F590,U+1F595-1F596,U+1F645-1F647,U+1F64B-1F64F,U+1F6A3,U+1F6B4-1F6B6,U+1F6C0,U+1F6CC,U+1F90C,U+1F90F,U+1F918-1F91C,U+1F91E-1F91F,U+1F926,U+1F930-1F939,U+1F93D-1F93E,U+1F977,U+1F9B5-1F9B6,U+1F9B8-1F9B9,U+1F9BB,U+1F9CD-1F9CF,U+1F9D1-1F9DD,U+1FAC3-1FAC5,U+1FAF0-1FAF8',
    flags: 'U+1F1E6-1F1FF,U+1F3F4'
  };

  var LETTERS = {mint: 'KP Mint', pink: 'KP Pink', white: 'KP White', grey: 'KP Grey', deep: 'KP Dark'};
  var FILE = {mint: 'mint', pink: 'pink', white: 'white', grey: 'grey', deep: 'dark'};

  function family(ink) {
    return 'font-family:"' + LETTERS[ink] + '","KP Emoji",system-ui,sans-serif !important;';
  }

  function fontsCss() {
    var css = '';
    Object.keys(LETTERS).forEach(function (ink) {
      // One weight for all, so the phone doesn't fatten the pictures for bold words.
      css += '@font-face{font-family:"' + LETTERS[ink] + '";src:' + file(FILE[ink] + '.ttf') + ';font-weight:100 900;font-display:swap;}';
    });
    Object.keys(EMOJI).forEach(function (part) {
      css += '@font-face{font-family:"KP Emoji";src:' + file('emoji-' + part + '.ttf') + ';font-weight:100 900;font-display:swap;unicode-range:' + EMOJI[part] + ';}';
    });
    return css;
  }

  /**
   * A slab's light and shade over whatever colour is there. The pictures are 4 times bigger than
   * shown, with 12 px of room for the shadow; [r]: how round the corner is in the picture,
   * [lip]: the slab's lower side, [k]: shown this much bigger or smaller.
   */
  function slab(name, r, lip, k) {
    var side = 12 + r, low = side + lip;
    return 'border-image:' + file(name + '.webp') + ' ' + [side * 4, side * 4, Math.round(low * 4), side * 4].join(' ') + ' fill / ' +
      [side * k, side * k, low * k, side * k].map(function (v) { return v.toFixed(1) + 'px'; }).join(' ') + ' / ' + (12 * k).toFixed(1) + 'px stretch !important;';
  }

  /**
   * A round or pill-shaped button [h] high. The picture is one round button, halves apart; asking
   * for far too wide an edge makes the browser shrink it to half the height on every side, and
   * the shadow's room shrinks along with it.
   */
  function pill(h) {
    return 'border-image:' + file('pill.webp') + ' 167 fill / 200px / ' + (h * 0.2).toFixed(1) + 'px stretch !important;';
  }

  function well(r) {
    var k = r / 17;
    return 'border-image:' + file('well.webp') + ' 76 fill / ' + (19 * k).toFixed(1) + 'px / 0 stretch !important;';
  }

  function bubble(side) {
    return '[class*="_bubble-' + side + '"]:not([class*="_bubble-bare"]):not([class*="_bubble-wrap"])';
  }

  var RADII = [6, 8, 10, 12, 14, 16, 20, 24, 28];

  function lookCss(cfg) {
    var css = fontsCss();
    var see = cfg.bubbles !== 'solid';  // the owner's colours go with the see-through boxes
    ['self', 'other'].forEach(function (side) {
      var b = bubble(side), ink = see ? (side === 'self' ? 'mint' : 'pink') : 'white';
      // (Solid boxes keep Kindroid's own ink: white picture letters when that's a light one, else dark.)
      var words = function (root, ink) {
        css += root + b + ',' + [' p', ' span', ' em', ' i', ' strong', ' b', ' a', ' li', ' div', ' h1', ' h2', ' h3', ' blockquote']
          .map(function (t) { return root + b + t; }).join(',') + '{' + family(ink) + '}';
      };
      if (see) words('', ink);
      else {
        words('html[data-kp3-light~="' + side + '"] ', ink);
        words('html[data-kp3-light~="' + side + '-dark"] ', 'deep');
      }
      if (cfg.bubbles !== 'none') {
        css += b + '{border:0 solid transparent !important;border-bottom-width:4px !important;border-radius:20px !important;' +
          'box-shadow:none !important;' + slab('bubble', 20, 4.2, 1) + '}';
      }
    });
    // Buttons, by how round they are (marked by [scanButtons]).
    for (var h = 24; h <= 92; h += 4) css += '[data-kp3="pill-' + h + '"]{' + pill(h) + '}';
    RADII.forEach(function (r) {
      css += '[data-kp3="card-' + r + '"]{' + slab('card', 16, 2.8, r / 16) + '}';
      css += '[data-kp3="well-' + r + '"]{' + well(r) + '}';
    });
    css += '[data-kp3^="pill"]:active,[data-kp3^="card"]:active{translate:0 1px;filter:brightness(.88);}';
    // Words (marked by [scanWords]).
    // (Kindroid's grey is often see-through white, which would make the pictures see-through too:
    // the fill colour goes over it, and "color" stays as it was for [ink] to read.)
    css += '[data-kp3w="white"]{' + family('white') + '-webkit-text-fill-color:#fbf6fb;}[data-kp3w="grey"]{' + family('grey') + '-webkit-text-fill-color:#cbc0d0;}' +
      '[data-kp3w="deep"]{' + family('deep') + '-webkit-text-fill-color:#54463f;}' +
      '[data-kp3w="light"],[data-kp3w="dark"]{-webkit-text-fill-color:currentcolor;}' +
      '[data-kp3w="white"]::placeholder,[data-kp3w="grey"]::placeholder{' + family('grey') + '}' +
      '[data-kp3w="deep"]::placeholder{' + family('deep') + 'opacity:.6;}' +
      (cfg.barsClear ? BARS.replace(/\]/g, '] [data-kp3w]::placeholder') + '{' + family('white') + 'opacity:.85;}' : '');
    // Words in a colour of their own (a red "Delete"): raised letters in that colour.
    var side = 'color-mix(in srgb, currentColor 42%, #000)';
    css += '[data-kp3w="light"]{font-weight:800 !important;text-shadow:0 1px 0 ' + side + ',0 2px 0 ' + side + ',0 3px 4px rgba(0,0,0,.55) !important;}' +
      '[data-kp3w="dark"]{font-weight:800 !important;text-shadow:0 1px 0 rgba(255,255,255,.35),0 2px 3px rgba(0,0,0,.25) !important;}';
    // Kindroid's line icons: the lines go, the shaded picture shows in their place (see [scanIcons]).
    css += 'svg[data-kp3i]{background-position:center !important;background-size:100% 100% !important;background-repeat:no-repeat !important;}' +
      'svg[data-kp3i]>*{visibility:hidden !important;}';
    // The app's own pieces on the page.
    css += '#kp-new-kin{background:#ff5f98 !important;border:0 !important;padding:6px 14px 8px !important;box-shadow:none !important;' +
      family('white') + pill(30) + '}';
    css += '#kp-favorites,#kp-favorites *{' + family('white') + '}' +
      '#kp-favorites{background:#150c18 ' + file('wall.webp') + ' center/cover fixed !important;}' +
      '#kp-favorites>div:first-child{background:rgba(24,13,28,.92) !important;}' +
      '#kp-favorites>div:first-child button{background:#ff5f98 !important;border:0 !important;padding:9px 20px 11px !important;' + pill(38) + '}' +
      '#kp-favorites [data-kp-cell]{overflow:visible !important;border-radius:14px !important;}' +
      '#kp-favorites [data-kp-cell] img{border-radius:14px !important;}' +
      '#kp-favorites [data-kp-cell]::after{content:"";position:absolute;inset:0;pointer-events:none;' + slab('card', 16, 2.8, 14 / 16) + '}' +
      '#kp-favorites [data-kp-star]{font-size:0 !important;z-index:1;}' +
      '#kp-favorites [data-kp-star]::before{content:"⭐";font-size:26px;text-shadow:none;}' +
      '#kp-favorites [data-kp-star="0"]::before{filter:grayscale(1) brightness(.7);opacity:.75;display:inline-block;}' +
      '#kp-favorites [data-key]{border:0 !important;z-index:1;' + pill(34) + '}';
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
    return el;
  }

  // ---- Colours ----

  /** "rgb(…)" / "rgba(…)" as [r, g, b, a] (0-255, a 0-1), or null for anything else. */
  function rgba(c) {
    var m = /^rgba?\(([^)]+)\)$/.exec(c || '');
    if (!m) return null;
    var p = m[1].split(/[ ,\/]+/).filter(Boolean).map(parseFloat);
    return [p[0], p[1], p[2], p.length > 3 ? p[3] : 1];
  }

  function light(c) {
    return (0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]) / 255;
  }

  function painted(cs) {
    var c = rgba(cs.backgroundColor);
    // (A colour written another way, like color(srgb …), is a real one.)
    return (c ? c[3] > 0.05 : !!cs.backgroundColor && cs.backgroundColor !== 'transparent') || /gradient/.test(cs.backgroundImage || '');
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

  // ---- Buttons and boxes to type in ----

  var BUTTONS = 'button, [role="button"], [role="menuitem"], [role="tab"], a, li, input[type="submit"]';

  function buttonKind(el) {
    if (ours(el) || el.closest('svg') || el.closest('[class*="_bubble-wrap"] [class*="_bubble-bare"]')) return '';
    var w = el.offsetWidth, h = el.offsetHeight;
    if (w < 24 || h < 24 || h > 220 || (h > 120 && w > innerWidth * 0.95)) return '';
    var cs = getComputedStyle(el);
    if (!painted(cs) || cs.display === 'inline') return '';
    // A picture with its own frame (a selfie, an avatar) stays a picture.
    if (/url\(/.test(cs.backgroundImage || '')) return '';
    var media = el.querySelector('img, video, canvas');
    if (media && media.offsetWidth > w * 0.7 && media.offsetHeight > h * 0.7) return '';
    var r = parseFloat(cs.borderTopLeftRadius) || 0;
    if (/%$/.test(cs.borderTopLeftRadius)) r = r / 100 * Math.min(w, h);
    if (r >= Math.min(w, h) / 2 - 2) return h <= 92 ? 'pill-' + Math.round(h / 4) * 4 : '';
    return r >= 4 ? 'card-' + nearest(Math.min(r, h / 2)) : '';
  }

  /** The box round a place to type (the field itself, or the painted box that hugs it). */
  function typingBox(field) {
    for (var el = field, up = 0; el && up < 3; el = el.parentElement, up++) {
      if (el.offsetHeight > field.offsetHeight + 90 || el.offsetWidth < 60) return null;
      var cs = getComputedStyle(el), r = parseFloat(cs.borderTopLeftRadius) || 0;
      var edged = parseFloat(cs.borderTopWidth) > 0 && cs.borderTopStyle !== 'none';
      if ((painted(cs) || edged) && r >= 4) return {el: el, kind: 'well-' + nearest(Math.min(r, el.offsetHeight / 2, 28))};
    }
    return null;
  }

  function scanButtons() {
    var found = [], seen = new Set();
    Array.prototype.forEach.call(document.querySelectorAll('textarea, input:not([type]), input[type="text"], input[type="search"], input[type="email"], input[type="password"], input[type="number"]'), function (f) {
      // (In the chat's bar the buttons are what's 3D; its box stays see-through if the bars are.)
      if (!f.offsetWidth || ours(f) || f.closest('[data-kp-clear]')) return;
      var box = typingBox(f);
      if (box && !seen.has(box.el)) { seen.add(box.el); found.push([box.el, box.kind]); }
    });
    Array.prototype.forEach.call(document.querySelectorAll(BUTTONS), function (el) {
      if (seen.has(el)) return;
      seen.add(el);
      found.push([el, el.offsetWidth ? buttonKind(el) : '']);
    });
    Array.prototype.forEach.call(document.querySelectorAll('[data-kp3]'), function (el) {
      if (!seen.has(el)) found.push([el, '']);
    });
    found.forEach(function (f) { mark(f[0], 'data-kp3', f[1]); });
  }

  // ---- Words ----

  var MOST_WORDS = 3000;
  var BARS = '[class*="_header-overlay"], [class*="_input-overlay"], [data-kp-clear]';

  var grounds = new Map();  // (while one look over the page lasts)

  /** Whether [el] sits on something light (Kindroid's login page, or its light theme). */
  function onLight(el) {
    if (!el || el === document) return light(rgba(getComputedStyle(document.body).color) || [255, 255, 255, 1]) < 0.5;
    if (grounds.has(el)) return grounds.get(el);
    var c = rgba(getComputedStyle(el).backgroundColor);
    var is = c && c[3] > 0.5 ? light(c) > 0.55 : onLight(el.parentElement);
    grounds.set(el, is);
    return is;
  }

  /** White, grey or dark ("deep") picture letters; words in a colour of their own keep it and get a raised edge. */
  function ink(el) {
    var c = rgba(getComputedStyle(el).color);
    if (!c) return 'light';
    var most = Math.max(c[0], c[1], c[2]), least = Math.min(c[0], c[1], c[2]);
    var l = light(c) * c[3];
    if (most - least > 50) return l > 0.25 ? 'light' : 'dark';
    // (Right over the slideshow, with the see-through bars, grey gets lost.)
    if (l >= 0.72) return 'white';
    if (l >= 0.38 && last.clear && el.closest(BARS)) return 'white';
    if (light(c) < 0.6 && onLight(el)) return 'deep';
    return l >= 0.38 ? 'grey' : light(c) > 0.6 ? 'light' : 'dark';
  }

  function scanWords() {
    grounds.clear();
    var walk = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT), seen = new Set(), found = [], n = 0;
    while (walk.nextNode() && n < MOST_WORDS) {
      if (!/\S/.test(walk.currentNode.data)) continue;
      var el = walk.currentNode.parentElement;
      n++;
      if (!el || seen.has(el) || el.tagName === 'TEXTAREA') continue;  // (places to type come after this)
      seen.add(el);
      if (/^(SCRIPT|STYLE|NOSCRIPT|CODE|PRE|OPTION|TITLE)$/.test(el.tagName) || !el.offsetWidth || el.closest('svg') || ours(el) ||
          el.closest('[class*="_bubble-self"], [class*="_bubble-other"]')) continue;
      found.push([el, ink(el)]);
    }
    Array.prototype.forEach.call(document.querySelectorAll('textarea, input'), function (el) {
      if (!el.offsetWidth || seen.has(el) || ours(el)) return;
      seen.add(el);
      // (Password dots are best left to the phone.)
      found.push([el, el.type === 'password' ? '' : ink(el)]);
    });
    Array.prototype.forEach.call(document.querySelectorAll('[data-kp3w]'), function (el) {
      if (!seen.has(el)) found.push([el, '']);
    });
    found.forEach(function (f) { mark(f[0], 'data-kp3w', f[1]); });
    // Solid boxes keep Kindroid's own ink: note which side's is a light one.
    var sides = ['self', 'other'].map(function (side) {
      var b = document.querySelector(bubble(side)), c = b && rgba(getComputedStyle(b).color);
      return !c ? '' : light(c) * c[3] > 0.6 ? side : light(c) < 0.45 ? side + '-dark' : '';
    }).filter(Boolean);
    mark(document.documentElement, 'data-kp3-light', sides.join(' '));
  }

  // ---- Kindroid's line icons as 3D pictures ----
  // Each icon is drawn once on a small canvas (its own lines and colours), puffed up from the
  // distance to its edge, lit with the rendered pearl, given a side and a shadow, and kept as a
  // PNG that shows as the <svg>'s background. Ones it can't draw faithfully stay as they are.

  var iconOf = new Map(), iconReady = {}, iconRules = '', iconLeft = 0;
  var pearl = null;     // 128 x 128 brightness, 1 = straight towards you
  var holds = null;     // how pictures can be kept: 'data' or 'blob' (whichever the page allows), '' for neither
  var CANT = 'text, image, use, mask, clipPath, linearGradient, radialGradient, pattern, filter, foreignObject, animate, animateTransform, animateMotion, set';
  var PARTS = 'path, circle, ellipse, rect, line, polyline, polygon';

  function readPearl() {
    var img = new Image();
    img.onload = function () {
      try {
        var c = document.createElement('canvas');
        c.width = c.height = 128;
        var x = c.getContext('2d', {willReadFrequently: true});
        x.drawImage(img, 0, 0, 128, 128);
        var d = x.getImageData(0, 0, 128, 128).data, out = new Float32Array(128 * 128);
        for (var i = 0; i < out.length; i++) out[i] = (d[i * 4] + d[i * 4 + 1] + d[i * 4 + 2]) / 765;
        var face = out[64 * 128 + 64];
        for (i = 0; i < out.length; i++) out[i] /= face;
        pearl = out;
        last.dirty = true;
      } catch (e) {}
    };
    img.src = HOME + 'light.webp?v=' + KP_VERSION;
    // A page can forbid pictures kept in the page itself: try both ways.
    var dot = document.createElement('canvas');
    dot.width = dot.height = 1;
    var tryOne = function (src, yes, no) {
      var t = new Image();
      t.onload = function () { holds = yes; last.dirty = true; };
      t.onerror = no;
      t.src = src;
    };
    tryOne(dot.toDataURL(), 'data', function () {
      dot.toBlob(function (b) {
        tryOne(URL.createObjectURL(b), 'blob', function () { holds = ''; });
      });
    });
  }

  /** One of the icon's pieces as a canvas path, or null. */
  function pieceOf(el) {
    var n = function (a) { return parseFloat(el.getAttribute(a)) || 0; };
    var p = new Path2D(), pts;
    switch (el.tagName.toLowerCase()) {
      case 'path':
        return el.getAttribute('d') ? new Path2D(el.getAttribute('d')) : null;
      case 'circle':
        p.arc(n('cx'), n('cy'), n('r'), 0, 2 * Math.PI);
        return p;
      case 'ellipse':
        p.ellipse(n('cx'), n('cy'), n('rx'), n('ry'), 0, 0, 2 * Math.PI);
        return p;
      case 'rect':
        p.roundRect(n('x'), n('y'), n('width'), n('height'), Math.min(n('rx') || n('ry'), n('width') / 2, n('height') / 2));
        return p;
      case 'line':
        p.moveTo(n('x1'), n('y1'));
        p.lineTo(n('x2'), n('y2'));
        return p;
      default:
        pts = (el.getAttribute('points') || '').trim().split(/[\s,]+/).map(Number);
        if (pts.length < 4) return null;
        for (var i = 0; i + 1 < pts.length; i += 2) p[i ? 'lineTo' : 'moveTo'](pts[i], pts[i + 1]);
        if (el.tagName.toLowerCase() === 'polygon') p.closePath();
        return p;
    }
  }

  /** The flat icon on a canvas of [size] by [size] pixels, or null if it can't be drawn faithfully. */
  function flat(svg, size) {
    if (svg.querySelector(CANT)) return null;
    var vb = svg.viewBox && svg.viewBox.baseVal, vw = vb && vb.width || svg.clientWidth, vh = vb && vb.height || svg.clientHeight;
    if (!vw || !vh) return null;
    var pieces = svg.querySelectorAll(PARTS);
    if (!pieces.length || pieces.length > 40) return null;
    var c = document.createElement('canvas'), k = size / Math.max(vw, vh);
    c.width = c.height = size;
    var x = c.getContext('2d', {willReadFrequently: true});
    var ox = (size - vw * k) / 2 - (vb ? vb.x * k : 0), oy = (size - vh * k) / 2 - (vb ? vb.y * k : 0);
    for (var i = 0; i < pieces.length; i++) {
      var el = pieces[i], cs = getComputedStyle(el), path = pieceOf(el);
      if (!path || cs.display === 'none') continue;
      var m = null;
      for (var up = el; up && up !== svg; up = up.parentElement) {
        var t = up.transform && up.transform.baseVal && up.transform.baseVal.consolidate();
        if (t) m = m ? new DOMMatrix([t.matrix.a, t.matrix.b, t.matrix.c, t.matrix.d, t.matrix.e, t.matrix.f]).multiply(m)
          : new DOMMatrix([t.matrix.a, t.matrix.b, t.matrix.c, t.matrix.d, t.matrix.e, t.matrix.f]);
      }
      x.setTransform(k, 0, 0, k, ox, oy);
      if (m) x.transform(m.a, m.b, m.c, m.d, m.e, m.f);
      var see = parseFloat(cs.opacity);
      if (isNaN(see)) see = 1;
      if (cs.fill && cs.fill !== 'none') {
        if (/url\(/.test(cs.fill)) return null;
        x.globalAlpha = see * (parseFloat(cs.fillOpacity) || 0);
        x.fillStyle = cs.fill;
        x.fill(path, cs.fillRule === 'evenodd' ? 'evenodd' : 'nonzero');
      }
      if (cs.stroke && cs.stroke !== 'none') {
        if (/url\(/.test(cs.stroke)) return null;
        x.globalAlpha = see * (parseFloat(cs.strokeOpacity) || 0);
        x.strokeStyle = cs.stroke;
        // A little fatter than Kindroid's thin lines, so there's something to light.
        x.lineWidth = (parseFloat(cs.strokeWidth) || 0) * 1.22;
        x.lineCap = cs.strokeLinecap || 'round';
        x.lineJoin = cs.strokeLinejoin || 'round';
        if (cs.strokeDasharray && cs.strokeDasharray !== 'none') return null;
        x.stroke(path);
      }
    }
    return c;
  }

  /** How far each pixel is from the outside of the icon (squared-distance sweeps, both ways). */
  function depths(alpha, size) {
    var FAR = 1e9, f = new Float32Array(size), v = new Int16Array(size), z = new Float32Array(size + 1), g = new Float32Array(size * size), i, x, y;
    for (i = 0; i < g.length; i++) g[i] = alpha[i] > 0.5 ? FAR : 0;
    var sweep = function (at, step) {
      var k = 0, q, s;
      for (q = 0; q < size; q++) f[q] = g[at + q * step];
      v[0] = 0;
      z[0] = -FAR;
      z[1] = FAR;
      for (q = 1; q < size; q++) {
        do {
          s = ((f[q] + q * q) - (f[v[k]] + v[k] * v[k])) / (2 * q - 2 * v[k]);
        } while (s <= z[k] && --k >= 0);
        k++;
        v[k] = q;
        z[k] = s;
        z[k + 1] = FAR;
      }
      k = 0;
      for (q = 0; q < size; q++) {
        while (z[k + 1] < q) k++;
        g[at + q * step] = (q - v[k]) * (q - v[k]) + f[v[k]];
      }
    };
    for (x = 0; x < size; x++) sweep(x, size);
    for (y = 0; y < size; y++) sweep(y * size, 1);
    // Half-covered edge pixels place the edge between two pixels, so slopes don't get steps.
    for (i = 0; i < g.length; i++) g[i] = alpha[i] > 0.5 ? Math.max(0, Math.sqrt(g[i]) - 1 + alpha[i]) : 0;
    return g;
  }

  function soften(a, size, times) {
    for (var t = 0; t < times; t++) {
      var b = new Float32Array(a.length);
      for (var y = 1; y < size - 1; y++) {
        for (var x = 1; x < size - 1; x++) {
          var i = y * size + x;
          b[i] = (a[i] * 4 + (a[i - 1] + a[i + 1] + a[i - size] + a[i + size]) * 2 + a[i - size - 1] + a[i - size + 1] + a[i + size - 1] + a[i + size + 1]) / 16;
        }
      }
      a = b;
    }
    return a;
  }

  /** The finished picture: a canvas, or null. */
  function sculpt(svg, size) {
    var c = flat(svg, size);
    if (!c) return null;
    var x = c.getContext('2d'), img = x.getImageData(0, 0, size, size), d = img.data, n = size * size, i;
    var alpha = new Float32Array(n), any = false;
    for (i = 0; i < n; i++) {
      alpha[i] = d[i * 4 + 3] / 255;
      if (alpha[i] > 0.5) any = true;
    }
    if (!any) return null;
    var round = size * 1.5 / 24, far = depths(alpha, size), up = new Float32Array(n);
    for (i = 0; i < n; i++) {
      var t = 1 - Math.min(far[i], round) / round;
      up[i] = round * Math.sqrt(1 - t * t);
    }
    up = soften(up, size, 2);
    var side = new Uint8ClampedArray(n * 4);
    for (var py = 1; py < size - 1; py++) {
      for (var px = 1; px < size - 1; px++) {
        i = py * size + px;
        if (!d[i * 4 + 3]) continue;
        var nx = (up[i - 1] - up[i + 1]) / 2, ny = (up[i - size] - up[i + size]) / 2, len = Math.sqrt(nx * nx + ny * ny + 1);
        // The pearl, looked up where it faces the same way as this spot.
        var l = pearl[Math.round(63.5 + ny / len * 60) * 128 + Math.round(63.5 + nx / len * 60)];
        var low = Math.max(0, Math.min(1, (l - 0.30) / 0.68)), high = Math.max(0, Math.min(1, (l - 1.03) / 0.25)) * 0.9;
        for (var ch = 0; ch < 3; ch++) {
          var base = d[i * 4 + ch] / 255, deep = base * base * 0.26, v = deep + (base - deep) * low;
          side[i * 4 + ch] = deep * 255;
          d[i * 4 + ch] = (v + (1 - v) * high) * 255;
        }
        side[i * 4 + 3] = d[i * 4 + 3];
      }
    }
    x.putImageData(img, 0, 0);
    var s = document.createElement('canvas'), out = document.createElement('canvas');
    s.width = s.height = out.width = out.height = size;
    s.getContext('2d').putImageData(new ImageData(side, size, size), 0, 0);
    var o = out.getContext('2d'), thick = Math.max(2, Math.round(size * 1.3 / 24));
    o.shadowColor = 'rgba(0,0,0,.6)';
    o.shadowBlur = size * 1.6 / 24;
    o.shadowOffsetY = size * 0.7 / 24;
    o.drawImage(s, thick * 0.15, thick);
    o.shadowColor = 'transparent';
    for (i = thick; i > 0; i--) o.drawImage(s, i * 0.15, i);
    o.drawImage(c, 0, 0);
    return out;
  }

  /** Keeps an icon's picture; its lines stay until the picture is there ([iconReady]). */
  function keep(number, canvas) {
    var rule = function (address) {
      iconRules += 'svg[data-kp3i="' + number + '"]{background-image:url("' + address + '") !important;}';
      iconReady[number] = true;
      last.iconsChanged = last.dirty = true;
    };
    if (holds === 'data') rule(canvas.toDataURL());
    else canvas.toBlob(function (b) { if (b) rule(URL.createObjectURL(b)); });
  }

  function scanIcons() {
    if (!pearl || !holds) return;
    var made = 0, marks = [];
    iconLeft = 0;
    Array.prototype.forEach.call(document.querySelectorAll('svg'), function (svg) {
      var w = svg.clientWidth || svg.getBoundingClientRect().width, h = svg.clientHeight || svg.getBoundingClientRect().height;
      if (!w || !h) return;
      // Small, roughly square ones are icons; waveforms, charts and big drawings are left alone.
      if (w < 9 || h < 9 || w > 72 || h > 72 || w / h > 1.8 || h / w > 1.8 || svg.parentElement.closest('svg') || svg.closest('[role="slider"]')) {
        marks.push([svg, '']);
        return;
      }
      var cs = getComputedStyle(svg);
      var size = Math.max(w, h) * (window.devicePixelRatio || 1) > 84 ? 192 : 120;
      var key = [size, cs.color, cs.fill, cs.stroke, cs.strokeWidth, svg.getAttribute('viewBox'), svg.innerHTML].join('|');
      var number = iconOf.get(key);
      if (number === undefined) {
        // A few at a time, so a page full of new icons doesn't hold up the chat.
        if (iconOf.size > 600) return;
        if (made >= 12) { iconLeft++; return; }
        made++;
        var canvas = null;
        try { canvas = sculpt(svg, size); } catch (e) {}
        number = canvas ? iconOf.size + 1 : 0;
        iconOf.set(key, number);
        if (canvas) keep(number, canvas);
      }
      marks.push([svg, iconReady[number] ? String(number) : '']);
    });
    marks.forEach(function (m) { mark(m[0], 'data-kp3i', m[1]); });
    if (last.iconsChanged) {
      last.iconsChanged = false;
      style('kp-3d-icons', iconRules);
    }
    if (iconLeft) last.dirty = true;
  }

  // ---- On and off ----

  function takeOff() {
    ['kp-3d', 'kp-3d-icons'].forEach(function (id) {
      var el = document.getElementById(id);
      if (el) el.parentNode.removeChild(el);
    });
    ['data-kp3', 'data-kp3w', 'data-kp3i', 'data-kp3-light'].forEach(function (a) {
      Array.prototype.forEach.call(document.querySelectorAll('[' + a + ']'), function (el) { el.removeAttribute(a); });
    });
    last.on = false;
    last.css = '';
  }

  function tick() {
    if (document.visibilityState === 'hidden' || !document.body) return;
    var cfg = config();
    if (cfg.look3d === false) {
      if (last.on) takeOff();
      return;
    }
    if (!last.on) {
      last.on = true;
      last.dirty = true;
      if (!pearl) readPearl();
      if (iconRules) style('kp-3d-icons', iconRules);
    }
    last.clear = !!cfg.barsClear;
    if (last.css !== cfg.bubbles + last.clear || !document.getElementById('kp-3d')) {
      last.css = cfg.bubbles + last.clear;
      style('kp-3d', lookCss(cfg));
      last.dirty = true;
    }
    // Looks the page over when something on it changed, and every few seconds anyway (colours
    // can change without the page's pieces changing).
    var since = Date.now() - last.scan;
    if ((last.dirty && since >= SCAN_MS) || since >= 4000) {
      last.scan = Date.now();
      last.dirty = false;
      scanIcons();
      scanButtons();
      scanWords();
    }
  }

  new MutationObserver(function (changes) {
    // Our own marks and the slideshow's pictures don't count.
    for (var i = 0; i < changes.length && !last.dirty; i++) {
      var t = changes[i].target;
      if (!(t.nodeType === 1 && t.closest && t.closest('[data-kp-slides], head'))) last.dirty = true;
    }
  }).observe(document.documentElement, {childList: true, subtree: true, characterData: true, attributes: true, attributeFilter: ['class', 'd', 'aria-expanded', 'data-kp-clear']});
  setInterval(tick, TICK_MS);
  tick();
})();
