#!/usr/bin/env python3
"""Cuts and recolours the downloaded art into app/src/main/assets/art (not part of the build).

All of it is ready-made, hand-drawn art from the internet (see assets/art/LICENSES.txt); this only
cuts pieces out, gives them the seven themes' colours and saves them small. Nothing is drawn here.

  pip install numpy pillow
  python3 tools/art/make.py <folder with the downloads> [theme ...]

The folder holds (all CC0, from opengameart.org; Hugging Face's OpenGameArt-CC0 dataset has them too):
  gui/Window.png, gui/Button.png      "Free Game GUI" by pzUH
  pills/Button.png                    "Casual Game Button Pack" by pzUH
  trees/background_1_00.png, _01.png  "Cartoon backgrounds" by DeadKir
  dots.png                            b_More1.png ("Light Grey") of "Cartoon Mobile Rounded Icon Buttons" by GDquest
and noto/emoji_u<code>.png: github.com/googlefonts/noto-emoji, 2D/png/512 (Apache 2.0).
The theme "shared" makes what all themes use: icons, the white signs, the app's own icon.
"""
import os
import sys

import numpy as np
from PIL import Image, ImageFilter, ImageOps

Image.MAX_IMAGE_PIXELS = None
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, '..', '..', 'app', 'src', 'main', 'assets', 'art')
RES = os.path.join(HERE, '..', '..', 'app', 'src', 'main', 'res', 'drawable-xxxhdpi')

# main / deep: buttons and ribbon; paper: the pop-ups; night: the Kin's boxes and Kindroid's page;
# leaves: the trees (from, to); sky: top, middle, low; far: the mountains. Colours as hex.
# side: which painting, where it's cut (0 = left, 1 = right) and whether it's mirrored.
# me / kin: the words in the see-through message boxes (the same as in Look.kt).
THEMES = {
    'red':     dict(me='ffd28f', kin='ffa89c', main='d9342f', deep='b3201f', paper='ffe4d0', night='32120f', leaves=('b3201a', 'f2603c'), sky=('ffd9a8', 'ffb07f', 'f2796a'), far='b4505a', side=(0, 0.02, False)),
    'yellow':  dict(me='fff08a', kin='ffcf8f', main='f2a50c', deep='d07c00', paper='fff0c4', night='30200a', leaves=('d98a06', 'ffd23e'), sky=('fff3c9', 'ffe09a', 'ffc477'), far='d39a5c', side=(0, 0.95, False)),
    'blue':    dict(me='a9dcff', kin='ffcdb5', main='3d84d9', deep='2a62b4', paper='fdeee0', night='121d33', leaves=('2c5fa8', '6fb4ee'), sky=('ffe0c2', 'ffc3a6', 'c9a2c4'), far='6d78b8', tile='dfeaf9', side=(1, 0.30, False)),
    'pink':    dict(me='7dff9b', kin='ff9fd0', main='f0608f', deep='cf3f70', paper='ffe6e6', night='33121f', leaves=('e0527f', 'ffb3c8'), sky=('ffe9d6', 'ffcfc9', 'f9a8b8'), far='c77f9f', side=(0, 0.02, True)),
    'green':   dict(me='c4f58c', kin='ffe2a0', main='62a632', deep='43801f', paper='f8f2cf', night='18240f', leaves=('3f7a1c', 'a8d247'), sky=('fff2c6', 'f0e6a4', 'c2d792'), far='7fa36a', side=(0, 0.95, True)),
    'orange':  dict(me='ffe08a', kin='ffb98a', main='f27d22', deep='cd5a0c', paper='ffeacb', night='33190a', leaves=('cf5410', 'ffb04a'), sky=('ffe6ae', 'ffc27a', 'ff9a62'), far='c9705a', side=(1, 0.98, True)),
    'rainbow': dict(me='7dff9b', kin='ff9fd0', main='f0608f', deep='cf3f70', paper='fff2e2', night='2a1630', leaves=('', ''), sky=('ffd0dc', 'ffe6b8', 'cfe8d0'), far='b79cd0', side=(0, 0.06, False)),
}
# The rainbow's colours from left to right.
RAINBOW = ['ef5350', 'f98a3c', 'f7c531', '74bf4b', '43a5dc', 'a877d8']


# ---- Colours (OKLab: changing the colour keeps how light it looks) ----

def rgb(hexes):
    return np.array([int(hexes[i:i + 2], 16) / 255 for i in (0, 2, 4)], np.float32)


def to_lab(c):
    c = np.where(c <= 0.04045, c / 12.92, ((np.maximum(c, 0) + 0.055) / 1.055) ** 2.4)
    l = np.cbrt(0.4122214708 * c[..., 0] + 0.5363325363 * c[..., 1] + 0.0514459929 * c[..., 2])
    m = np.cbrt(0.2119034982 * c[..., 0] + 0.6806995451 * c[..., 1] + 0.1073969566 * c[..., 2])
    s = np.cbrt(0.0883024619 * c[..., 0] + 0.2817188376 * c[..., 1] + 0.6299787005 * c[..., 2])
    return np.stack([0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                     1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                     0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s], -1)


def from_lab(x):
    l = (x[..., 0] + 0.3963377774 * x[..., 1] + 0.2158037573 * x[..., 2]) ** 3
    m = (x[..., 0] - 0.1055613458 * x[..., 1] - 0.0638541728 * x[..., 2]) ** 3
    s = (x[..., 0] - 0.0894841775 * x[..., 1] - 1.2914855480 * x[..., 2]) ** 3
    c = np.stack([4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
                  -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
                  -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s], -1)
    c = np.clip(c, 0, 1)
    return np.where(c <= 0.0031308, c * 12.92, 1.055 * c ** (1 / 2.4) - 0.055)


def load(path, box=None):
    im = Image.open(path).convert('RGBA')
    return np.asarray(im.crop(box) if box else im, np.float32) / 255


def recolour(piece, was, now):
    """Turns the piece's colour [was] into [now]; its light, shade and white stay. [now] may differ per column."""
    lab, a, b = to_lab(piece[..., :3]), to_lab(rgb(was)), to_lab(now)
    chroma = np.hypot(lab[..., 1], lab[..., 2]) / np.hypot(a[1], a[2])
    turn = np.arctan2(b[..., 2], b[..., 1]) - np.arctan2(a[2], a[1])
    x, y = lab[..., 1] * np.cos(turn) - lab[..., 2] * np.sin(turn), lab[..., 1] * np.sin(turn) + lab[..., 2] * np.cos(turn)
    k = np.hypot(b[..., 1], b[..., 2]) / np.hypot(a[1], a[2])
    light = lab[..., 0] + (b[..., 0] - a[0]) * np.clip(chroma, 0, 1)
    return np.concatenate([from_lab(np.stack([light, x * k, y * k], -1)), piece[..., 3:]], -1)


def at_night(piece, fill, night):
    """The light piece as a dark one: its [fill] becomes [night], shade a bit darker, the white rim a soft edge."""
    lab, f, n = to_lab(piece[..., :3]), to_lab(rgb(fill)), to_lab(now_or(night))
    up = (lab[..., 0] - f[0]) / (1 - f[0])
    light = np.where(up > 0, n[0] + up * 0.30, n[0] + (lab[..., 0] - f[0]) * 0.75)
    k = np.clip(1 + up * 0.5, 0.6, 1.6)
    return np.concatenate([from_lab(np.stack([np.clip(light, 0.05, 1), n[1] * k, n[2] * k], -1)), piece[..., 3:]], -1)


def now_or(c):
    return rgb(c) if isinstance(c, str) else c


# ---- Pieces ----

def small(piece, k):
    """Shrinks with see-through edges done right."""
    h, w = piece.shape[:2]
    p = piece.copy()
    p[..., :3] *= p[..., 3:]
    size = (max(1, round(w * k)), max(1, round(h * k)))
    out = np.stack([np.asarray(Image.fromarray(p[..., i]).resize(size, Image.LANCZOS)) for i in range(4)], -1)
    out[..., :3] /= np.maximum(out[..., 3:], 1e-4)
    return np.clip(out, 0, 1)


def soft(piece, r=5):
    """Smooths the shine's steps, inside the outline."""
    solid = Image.fromarray(((piece[..., 3] > 0.95) * 255).astype(np.uint8))
    solid = ImageOps.expand(solid, 20, 0).filter(ImageFilter.MinFilter(15))
    inside = np.asarray(ImageOps.crop(solid, 20), np.float32) / 255
    bell = lambda n: np.exp(-(np.arange(n)[:, None] - np.arange(n)[None]) ** 2 / (2 * r * r)).astype(np.float32)
    down, across = bell(piece.shape[0]), bell(piece.shape[1])
    blur = lambda a: down @ a @ across
    weight = np.maximum(blur(inside), 1e-3)
    out = piece.copy()
    for i in range(3):
        out[..., i] = np.where(inside > 0, blur(piece[..., i] * inside) / weight, piece[..., i])
    return out


def even(piece):
    """The same on the left and the right (the shine otherwise ends in a line halfway)."""
    half = piece[:, :round(piece.shape[1] * 0.4)]
    return np.concatenate([half, half[:, ::-1]], 1)


def nine(piece, l, t, r, b, mid=24):
    """Keeps the corners and squeezes the middle, which is stretched again when it's used."""
    h, w = piece.shape[:2]
    def rows(a, top, low):
        m = a[top:a.shape[0] - low]
        pick = np.linspace(0, m.shape[0] - 1, min(mid, m.shape[0])).round().astype(int)
        return np.concatenate([a[:top], m[pick], a[a.shape[0] - low:]])
    piece = rows(piece, t, b)
    return rows(piece.transpose(1, 0, 2), l, r).transpose(1, 0, 2)


def save(theme, name, piece, quality=90):
    folder = os.path.join(OUT, theme)
    os.makedirs(folder, exist_ok=True)
    im = Image.fromarray((np.clip(piece, 0, 1) * 255 + 0.5).astype(np.uint8))
    im.save(os.path.join(folder, name + '.webp'), quality=quality, method=6, alpha_quality=95)


def columns(w, edge=0):
    """The rainbow across [w] pixels. [edge]: a stretchable box's corners; each gets a third of the colours."""
    c = to_lab(np.stack([rgb(h) for h in RAINBOW]))
    x = np.interp(np.arange(w), [0, edge, w - 1 - edge, w - 1], [0, 1 / 3, 2 / 3, 1]) if edge else np.linspace(0, 1, w)
    x = x * (len(c) - 1)
    return from_lab(np.stack([np.interp(x, np.arange(len(c)), c[:, i]) for i in range(3)], -1))[None]


def see_through(piece, a):
    """A box you can look through: the middle clears, the white rim and shine stay stronger."""
    lab = to_lab(piece[..., :3])
    mid = lab[lab.shape[0] // 2, lab.shape[1] // 2, 0]
    rim = np.clip((lab[..., 0] - mid - 0.04) / 0.08, 0, 1)
    out = piece.copy()
    out[..., 3] *= a + (min(1, a + 0.3) - a) * rim
    return out


def pieces(src, name, t):
    gui, btn, pil = (os.path.join(src, p) for p in ('gui/Window.png', 'gui/Button.png', 'pills/Button.png'))
    rainbow = name == 'rainbow'
    main, deep, paper = rgb(t['main']), rgb(t['deep']), rgb(t['paper'])
    CREAM, RED, PALE = 'f5e3a9', 'e54149', 'b9d8f3'
    across = lambda w, edge=0: columns(w, edge) if rainbow else main
    # The theme's light shade with [k] of its main colour (blue starts from a pale blue: peach and blue make grey).
    pale = lambda k: rgb(mix(t.get('tile', t['paper']), t['main'], k))
    plate = load(gui, (2716, 2113, 3486, 2645))

    # The pop-up's window, and the same one smaller for tiles and chips.
    light = recolour(plate, CREAM, paper)
    save(name, 'panel', nine(small(light, 1.3), 130, 116, 130, 130))
    if rainbow:
        for i, c in enumerate(RAINBOW):
            save(name, 'tile-%d' % i, nine(small(recolour(plate, CREAM, rgb(mix(t['paper'], c, 0.22))), 0.85), 85, 76, 85, 85))
    save(name, 'tile', nine(small(recolour(plate, CREAM, rgb(t.get('tile') or mix(t['paper'], t['main'], 0.12))), 0.85), 85, 76, 85, 85))
    save(name, 'tile-on', nine(small(recolour(plate, CREAM, rgb(mix(t['paper'], t['main'], 0.45))), 0.85), 85, 76, 85, 85))
    # A hollow, to type in.
    save(name, 'well', nine(small(recolour(load(gui, (2745, 1662, 3431, 2040)), 'f3da93', pale(0.14)), 0.6), 44, 48, 44, 40))
    # Ribbon over the pop-up (one piece, so its folds stay whole).
    ribbon = load(gui, (1645, 2699, 2253, 2859))
    save(name, 'ribbon', recolour(ribbon, 'e11c24', columns(ribbon.shape[1]) if rainbow else deep))
    # Buttons: the main one and the quiet one.
    red = load(btn, (1085, 433, 1511, 623))
    save(name, 'button', nine(recolour(red, RED, across(red.shape[1], 65)), 80, 56, 50, 64, 60))
    save(name, 'button-soft', nine(recolour(red, RED, pale(0.38)), 80, 56, 50, 64, 60))
    # Round ones and pills.
    pill = even(soft(load(pil, (166, 308, 572, 468))))
    disc = soft(load(pil, (607, 511, 782, 696)))
    # (Words go on them: white ones, brown on yellow.)
    bright = readable(recolour(pill, PALE, across(pill.shape[1], 80)), 'ffffff', {'yellow': 1, 'rainbow': 2}.get(name, 3.3), 0.6)
    save(name, 'pill', nine(bright, 80, 64, 80, 72, 24))
    save(name, 'pill-night', nine(at_night(recolour(pill, PALE, paper), t['paper'], rgb(mix(t['night'], t['main'], 0.22))), 80, 64, 80, 72, 24))
    # A band of the pill's middle: the loading line, and what joins the dots of a pattern.
    strip = np.repeat(pill[:150, 160:161], 240, 1)
    save(name, 'rod', small(recolour(strip, PALE, across(240)), 0.5))
    save(name, 'disc', recolour(disc, PALE, main))
    save(name, 'disc-paper', recolour(disc, PALE, pale(0.16)))
    # Cards and rows on Kindroid's page (bright and dark), and its places to type.
    save(name, 'card', nine(bright, 78, 70, 78, 78, 12))
    night = at_night(recolour(pill, PALE, paper), t['paper'], rgb(mix(t['night'], t['main'], 0.14)))
    save(name, 'card-night', nine(night, 78, 70, 78, 78, 12))
    save(name, 'card-paper', nine(recolour(pill, PALE, pale(0.14)), 78, 70, 78, 78, 12))
    hollow = recolour(load(gui, (2745, 1662, 3431, 2040)), 'f3da93', paper)
    save(name, 'well-night', nine(small(at_night(hollow, t['paper'], rgb(mix(t['night'], t['main'], 0.06))), 0.6), 44, 48, 44, 40))
    # Ticks in lists, and the switches' knob.
    tick, blank = load(btn, CELL['check']), load(btn, CELL['blank'])
    save(name, 'tick-on', small(recolour(tick, RED, main), 0.6))
    save(name, 'tick-off', small(recolour(blank, RED, pale(0.22)), 0.6))
    save(name, 'pill-off', nine(recolour(pill, PALE, pale(0.24)), 80, 64, 80, 72, 24))
    # Message boxes, from the rounder pack: the owner's in the theme's colour, the Kin's dark;
    # solid (white words on it), and 55% and 25% (coloured words). As dark as the words need.
    me = recolour(pill, PALE, across(pill.shape[1], 80))
    for who, solid, words in (('me', readable(me, 'ffffff', 4.6), t['me']), ('kin', night, t['kin'])):
        clear = readable(solid, words, 6.5 if who == 'me' else 7)
        save(name, who, nine(solid, 78, 70, 78, 78, 12))
        save(name, who + '-55', see_through(nine(clear, 78, 70, 78, 78, 12), 0.62))
        save(name, who + '-25', see_through(nine(clear, 78, 70, 78, 78, 12), 0.28))


def menu(name):
    """The drop-downs' window, as one of Android's own stretchable pictures (a style can only use those)."""
    a = Image.open(os.path.join(OUT, name, 'tile.webp')).convert('RGBA')
    w, h = a.size
    out = Image.new('RGBA', (w + 2, h + 2), (0, 0, 0, 0))
    out.paste(a, (1, 1))
    for x in range(85, w - 85):
        out.putpixel((x + 1, 0), (0, 0, 0, 255))
    for y in range(76, h - 85):
        out.putpixel((0, y + 1), (0, 0, 0, 255))
    for x in range(36, w - 36):
        out.putpixel((x + 1, h + 1), (0, 0, 0, 255))
    for y in range(44, h - 60):
        out.putpixel((w + 1, y + 1), (0, 0, 0, 255))
    os.makedirs(RES, exist_ok=True)
    out.save(os.path.join(RES, 'menu_%s.9.png' % name), optimize=True)


def contrast(a, b):
    lum = lambda c: float(np.dot(np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4), (0.2126, 0.7152, 0.0722)))
    x, y = sorted((lum(a), lum(b)))
    return (y + 0.05) / (x + 0.05)


def readable(box, words, want, shine=0.45):
    """Darkens a box until [words] stand out on it, and calms the white shine at its top."""
    out, lab = box, to_lab(box[..., :3])
    row = box.shape[0] // 2
    for step in range(60):
        across = [contrast(out[row, x, :3], rgb(words)) for x in range(60, box.shape[1] - 60, 20)]
        if min(across) >= want:
            break
        dark = lab.copy()
        k = 1 - 0.015 * (step + 1)
        dark[..., 0] *= k
        dark[..., 1:] *= (1 + k) / 2
        out = np.concatenate([from_lab(dark), box[..., 3:]], -1)
    lab = to_lab(out[..., :3])
    mid = lab[row, :, 0].mean()
    over = np.maximum(0, lab[..., 0] - mid)
    lab[..., 0] = np.minimum(lab[..., 0], mid + over * shine)
    # (The shine in the box's own colour, not grey.)
    k = np.clip(over / 0.15, 0, 1)[..., None] * 0.75
    lab[..., 1:] = lab[..., 1:] * (1 - k) + lab[row:row + 1, :, 1:] * k
    return np.concatenate([from_lab(lab), out[..., 3:]], -1)


def mix(a, b, k):
    c = from_lab(to_lab(rgb(a)) * (1 - k) + to_lab(rgb(b)) * k)
    return ''.join('%02x' % int(v * 255 + 0.5) for v in c)


# ---- Scenes ----

def ramp(x, stops):
    """A colour for every x (0..1) between the [stops]."""
    c = to_lab(np.stack([rgb(s) if isinstance(s, str) else s for s in stops]))
    at = np.linspace(0, 1, len(c))
    return np.stack([np.interp(x, at, c[:, i]) for i in range(3)], -1)


def grain(c):
    """A hint of paper grain: without it a soft sky shows stripes."""
    return c + np.random.default_rng(1).normal(0, 1.6 / 255, c.shape[:2] + (1,)).astype(np.float32)


def scene(src, name, t):
    which, where, mirror = t['side']
    im = Image.open(os.path.join(src, 'trees', 'background_1_0%d.png' % which)).convert('RGB')
    H = im.height
    w = round(H * 1180 / 2400)       # 50 px spare on each side: the trees and the sky drift a little
    x0 = round((im.width - w) * where)
    im = im.crop((x0, 0, x0 + w, H)).resize((1180, 2400), Image.LANCZOS)
    a = np.asarray(im, np.float32) / 255
    if mirror:
        a = a[:, ::-1]
    r, g, b = a[..., 0], a[..., 1], a[..., 2]
    # Sky and mountains are blue, trees aren't.
    tree = 1 - np.clip((b - r + 0.02) / 0.10, 0, 1)
    down = np.arange(2400)[:, None]
    tree = np.maximum(tree * np.clip((down - 850) / 60, 0, 1), np.clip((down - 2080) / 120, 0, 1))
    lab = to_lab(a)
    L = lab[..., 0]

    # Sky: from top to low; mountains: how much darker they are than the sky at that height.
    y = np.linspace(0, 1, 2400)[:, None] * np.ones((1, 1180))
    sky = ramp(np.clip(y / 0.62, 0, 1), t['sky'])
    at = L[:, :8].copy()
    clear = np.interp(np.arange(2400), [0, 1150], [L[0].mean(), L[1150][tree[1150] < 0.1].max()])[:, None]
    dark = np.clip((clear - L) / 0.30, 0, 1)
    far = to_lab(rgb(t['far']))
    back = sky * (1 - dark[..., None]) + far * dark[..., None]

    # Leaves: dark to light in the theme's own colours; branches stay brown, a little warmer.
    leaf = np.clip((g - r + 0.10) / 0.08, 0, 1)
    k = np.clip((L - 0.28) / (0.84 - 0.28), 0, 1)
    if name == 'rainbow':
        cols = columns(1180)[0]
        top = to_lab(cols)[None] * np.array([1.08, 0.95, 0.95]) + np.array([0.02, 0, 0])
        low = to_lab(cols)[None] * np.array([0.60, 0.85, 0.85])
        leaves = low * (1 - k[..., None]) + top * k[..., None]
    else:
        lo, hi = (rgb(c) for c in t['leaves'])
        leaves = ramp(k, [from_lab(to_lab(lo) * np.array([0.5, 0.6, 0.6])), lo, hi])
    wood = lab.copy()
    wood[..., 1:] = wood[..., 1:] * 1.1 + to_lab(rgb(t['deep']))[1:] * 0.18
    front = leaves * leaf[..., None] + wood * (1 - leaf[..., None])

    # Behind the trees: the mountains' low colour goes on, so the trees can move a little over it.
    low = back.copy()
    seen = tree < 0.15
    for x in range(0, 1180):
        rows = np.nonzero(seen[:, x])[0]
        if len(rows):
            low[rows[-1]:, x] = back[max(0, rows[-1] - 3), x]
            miss = ~seen[:, x]
            miss[:rows[0]] = False
            low[:, x] = np.stack([np.interp(np.arange(2400), rows, back[rows, x, i]) for i in range(3)], -1)
    flat = low * (1 - tree[..., None]) + front * tree[..., None]
    save(name, 'sky', grain(from_lab(low)), 90)
    cut = np.concatenate([from_lab(front), tree[..., None]], -1)
    first = int(np.nonzero(tree.max(1) > 0.05)[0][0])
    save(name, 'trees', cut[first:], 86)
    save(name, 'scene', grain(from_lab(flat))[:, 50:-50], 90)
    # The same forest at night, behind Kindroid's dark pages.
    night = flat * np.array([0.42, 0.85, 0.85]) + np.array([0.02, 0, 0])
    night = night * 0.82 + to_lab(rgb(t['night'])) * 0.18
    save(name, 'scene-night', grain(from_lab(night))[:, 50:-50], 86)
    print(name, 'trees start at', first)


# ---- What every theme shares ----

def grid(x, y):
    return (x, y, x + 182, y + 190)


# Where the signs are on gui/Button.png (the red column; 3999 x 3037).
CELL = {
    'blank': grid(969, 668), 'up': (604, 1408), 'down': (604, 1626), 'left': (604, 1190), 'right': (604, 972),
    'list': (604, 1844), 'pause': (604, 2280), 'arrow-right': (604, 2498), 'arrow-left': (604, 2716),
    'info': (1549, 1190), 'person': (1549, 1408), 'people': (1549, 1626), 'bin': (1549, 1844), 'grid': (1549, 2280), 'plus': (1549, 2498),
    'arrow-down': (2557, 319), 'upload': (2557, 754), 'download': (2557, 972), 'question': (2557, 1190),
    'refresh': (3502, 101), 'cross': (3502, 537), 'check': (3502, 754), 'again': (3502, 1190), 'share': (3502, 2062),
}


def find_cells(btn):
    """Snaps the rough places in [CELL] to the red buttons actually there."""
    im = np.asarray(Image.open(btn).convert('RGBA'))[..., 3] > 8
    for name, c in CELL.items():
        x, y = c[0], c[1]
        part = im[y - 24:y + 214, x - 24:x + 206]
        rows, cols = np.nonzero(part[:, 115])[0], np.nonzero(part[119])[0]
        mid_r, mid_c = rows[(rows > 20) & (rows < 220)], cols[(cols > 12) & (cols < 214)]
        CELL[name] = grid(x - 24 + int(mid_c.min()), y - 24 + int(mid_r.min()))


def sign(btn, name):
    """The white sign on a button, without the button: what's different from the empty one."""
    a, blank = load(btn, CELL[name]), load(btn, CELL['blank'])
    other = np.abs(a[..., :3] - blank[..., :3]).max(-1)
    white = np.clip((a[..., 1] - 0.45) / 0.40, 0, 1) * np.clip(other / 0.12, 0, 1) * np.clip((a[..., 2] - 0.55) / 0.25, 0, 1)
    # Only the sign itself: hair-thin leftovers of the button's own edges go.
    core = Image.fromarray(((white > 0.5) * 255).astype(np.uint8)).filter(ImageFilter.MinFilter(5)).filter(ImageFilter.MaxFilter(5))
    near = lambda n: np.asarray(core.filter(ImageFilter.MaxFilter(n)), np.float32) / 255
    white *= near(5)
    edge = np.clip(other / 0.10, 0, 1) * (1 - white) * near(13)
    edge *= a[..., 1] < 0.45
    shade = np.where(white > 0.9, a[..., 1], 0.93)
    alpha = white + edge * 0.55 * (1 - white)
    c = (shade * white)[..., None] * np.ones(3) / np.maximum(alpha, 1e-3)[..., None]
    c = np.clip(c, 0, 1)
    piece = np.concatenate([c, alpha[..., None]], -1).astype(np.float32)
    ys, xs = np.nonzero(alpha > 0.1)
    return centred(piece[ys.min():ys.max() + 1, xs.min():xs.max() + 1])


def centred(piece, room=0.04):
    h, w = piece.shape[:2]
    n = round(max(h, w) * (1 + 2 * room))
    out = np.zeros((n, n, 4), np.float32)
    out[(n - h) // 2:(n - h) // 2 + h, (n - w) // 2:(n - w) // 2 + w] = piece
    return out


def for_light(piece):
    """The white sign in warm brown, for light pages."""
    lab = to_lab(piece[..., :3])
    brown = to_lab(rgb('7a4a38'))
    out = np.stack([brown[0] - (1 - lab[..., 0]) * 0.35, np.full_like(lab[..., 0], brown[1]), np.full_like(lab[..., 0], brown[2])], -1)
    alpha = np.where(lab[..., 0] < 0.5, piece[..., 3] * 0.35, piece[..., 3])
    return np.concatenate([from_lab(out), alpha[..., None]], -1)


# Kindroid's icons that get a picture from Noto, and the app's own tiles.
NOTO = """26a0 1f4f8 1f4ca 1f514 1f4d5 1f4d6 1f516 1f4e6 1f4bc 1f4c5 1f4f7 1f552 1f9ed 1f4cb 1f4b3 270f 1f4dd 1f4c4 1f39e
1f6a9 1f4c1 1f381 1f30d 2764 1f3e0 1f5bc 1f517 1f512 1f6aa 1f5fa 1f4cd 1f4ac 1f399 1f319 1f4de 1f50d 2699 1f48c 1f6e1 1f6ab 1f39a
1f4f1 1f642 2b50 2600 1f3f7 1f44e 1f44d 1f513 1f4f9 1f50a 1f507 26a1 1f58c 1f4da 1f6df 1f389 1f4cc 1fa84 1f4a1 1f436 1f697 1f354 1f34e
1f3c0 1f3c8 1f3b2 23f1 2728""".split()


def shared(src):
    btn = os.path.join(src, 'gui/Button.png')
    for name in CELL:
        if name not in ('blank',):
            g = sign(btn, name)
            k = 96 / g.shape[0]
            save('signs', name, small(g, k))
            save('signs', name + '-dark', small(for_light(g), k))
    dots = centred(load(os.path.join(src, 'dots.png')))
    lab = to_lab(dots[..., :3])
    lab[..., 0] = np.clip(lab[..., 0] + 0.99 - np.percentile(lab[..., 0][dots[..., 3] > 0.9], 80), 0, 1)
    lab[..., 1:] = 0
    dots = np.concatenate([from_lab(lab), dots[..., 3:]], -1)
    save('signs', 'dots', small(dots, 96 / dots.shape[0]))
    save('signs', 'dots-dark', small(for_light(dots), 96 / dots.shape[0]))
    for code in NOTO:
        save('icons', code, small(load(os.path.join(src, 'noto', 'emoji_u%s.png' % code)), 128 / 512))
    save('icons', 'heart', small(load(os.path.join(src, 'noto', 'emoji_u1f497.png')), 320 / 512))

    # The app's icon: the pink forest with Noto's sparkling heart in front.
    os.makedirs(RES, exist_ok=True)
    back = Image.open(os.path.join(OUT, 'pink', 'scene.webp')).convert('RGB').crop((40, 760, 1040, 1760)).resize((432, 432), Image.LANCZOS)
    back.save(os.path.join(RES, 'ic_launcher_bg.webp'), quality=92)
    heart = small(load(os.path.join(src, 'noto', 'emoji_u1f496.png')), 250 / 512)
    front, side = np.zeros((432, 432, 4), np.float32), heart.shape[0]
    at = (432 - side) // 2
    shadow = np.zeros((432, 432), np.float32)
    shadow[at + 9:at + 9 + side, at:at + side] = heart[..., 3]
    shadow = np.asarray(Image.fromarray((shadow * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(7)), np.float32) / 255 * 0.45
    a = np.zeros((432, 432, 1), np.float32)
    c = np.zeros((432, 432, 3), np.float32)
    a[at:at + side, at:at + side], c[at:at + side, at:at + side] = heart[..., 3:], heart[..., :3]
    alpha = a + shadow[..., None] * (1 - a)
    front[..., :3] = (c * a + rgb('6b1236') * shadow[..., None] * (1 - a)) / np.maximum(alpha, 1e-3)
    front[..., 3:] = alpha
    Image.fromarray((np.clip(front, 0, 1) * 255 + 0.5).astype(np.uint8)).save(os.path.join(RES, 'ic_launcher_fg.webp'), quality=92, method=6)
    # One colour, for icon themes: the heart, with its sparkles left out.
    mono = np.zeros((432, 432, 4), np.float32)
    mono[..., :3] = 1
    pink = np.clip((c[..., 0] - c[..., 1] - 0.12) / 0.15, 0, 1)
    mono[..., 3] = a[..., 0] * pink
    Image.fromarray((mono * 255).astype(np.uint8)).save(os.path.join(RES, 'ic_launcher_mono.webp'), lossless=True)


if __name__ == '__main__':
    src = sys.argv[1]
    find_cells(os.path.join(src, 'gui/Button.png'))
    for name in sys.argv[2:] or list(THEMES) + ['shared']:
        if name == 'shared':
            shared(src)
            continue
        scene(src, name, THEMES[name])
        pieces(src, name, THEMES[name])
        menu(name)
