"""
Turns surfaces.py's pictures into the app's: shadows under them, stretchable edges, right sizes.

    python cut.py <surfaces folder> <app/src/main folder> <folder of Fluent Emoji 3D webp pictures>

- res/drawable-xxxhdpi/*.9.png: the app's own screens (Android stretches the middle).
- assets/3d/*.webp: the page's. Light and shade only, so they go over any colour of Kindroid's.
Needs: pip install pillow numpy scipy
"""
import os
import sys
from concurrent.futures import ThreadPoolExecutor

import numpy as np
from PIL import Image, ImageFilter
from scipy.ndimage import distance_transform_edt, gaussian_filter

SRC, APP, EMOJI = sys.argv[1:4]
RES = os.path.join(APP, "res", "drawable-xxxhdpi")
WEB = os.path.join(APP, "assets", "3d")
PX = 4  # pixels a dp, at the size surfaces.py takes them


def load(name):
    return Image.open(os.path.join(SRC, name + ".png")).convert("RGBA")


def trim(img):
    return img.crop(img.getchannel("A").point(lambda v: 255 if v > 8 else 0).getbbox())


def calm(img, edge, blur=5):
    """The same slab with an even face: soft waves and grain further than [edge] dp from its rim are blurred away."""
    a = np.asarray(img.convert("RGBA"), np.float32)
    inside = np.pad(a[..., 3] > 127, 1)
    deep = distance_transform_edt(inside)[1:-1, 1:-1]
    share = np.clip((deep - edge * PX) / (3 * PX), 0, 1)
    weight = gaussian_filter((share > 0).astype(np.float32), blur * PX, mode="nearest") + 1e-4
    for c in range(3):
        soft = gaussian_filter(a[..., c] * (share > 0), blur * PX, mode="nearest") / weight
        a[..., c] = a[..., c] * (1 - share) + soft * share
    return Image.fromarray(np.clip(a + 0.5, 0, 255).astype(np.uint8), "RGBA")


def shadowed(img, margin, drop, blur, dark=0.55):
    """[img] with a soft shadow under it, and [margin] pixels of room on every side for it."""
    w, h = img.width + 2 * margin, img.height + 2 * margin
    shape = Image.new("L", (w, h))
    shape.paste(img.getchannel("A"), (margin, margin + drop))
    shape = shape.filter(ImageFilter.GaussianBlur(blur)).point(lambda v: round(v * dark))
    out = Image.new("RGBA", (w, h))
    out.putalpha(shape)
    top = Image.new("RGBA", (w, h))
    top.paste(img, (margin, margin))
    return Image.alpha_composite(out, top)


def nine(img, name, stretch_x, stretch_y, pad):
    """Saves an Android 9-patch: which part stretches, and where the content goes (left, top, right, bottom)."""
    w, h = img.size
    out = Image.new("RGBA", (w + 2, h + 2))
    out.paste(img, (1, 1))
    black = (0, 0, 0, 255)
    for x in range(*stretch_x):
        out.putpixel((x + 1, 0), black)
    for y in range(*stretch_y):
        out.putpixel((0, y + 1), black)
    for x in range(pad[0], w - pad[2]):
        out.putpixel((x + 1, h + 1), black)
    for y in range(pad[1], h - pad[3]):
        out.putpixel((w + 1, y + 1), black)
    out.save(os.path.join(RES, name + ".9.png"), optimize=True)


def slab(name, out, margin=6, drop=3, blur=3.0, inner=8, dark=0.55, lip=0, edge=7, scale=1.0):
    """One of the slabs as a 9-patch. Sizes in dp; [lip]: its thickness, so words sit in the middle of its face."""
    img = calm(trim(load(name)), edge)
    if scale != 1:
        img = img.convert("RGBa").resize((round(img.width * scale), round(img.height * scale)), Image.LANCZOS).convert("RGBA")
    img = shadowed(img, margin * PX, drop * PX, blur * PX, dark)
    w, h = img.size
    m, i = margin * PX, inner * PX
    nine(img, out, (w // 2 - 6, w // 2 + 6), (h // 2 - 6, h // 2 + 6), (m + i, m + i, m + i, m + i + lip * PX))


def picture(img, name, dp, px=PX):
    side = round(dp * px)
    img = img.copy()
    img.thumbnail((side, side), Image.LANCZOS)
    img.save(os.path.join(RES, name + ".webp"), lossless=True, quality=100, method=6)


def shade_of(img, soft=False):
    """A neutral grey picture as light and shade only: black where it's darker than its face, white where lighter."""
    a = np.asarray(img, dtype=np.float32) / 255
    light, alpha = a[..., :3].mean(-1), a[..., 3]
    h, w = light.shape
    face = np.median(light[h // 2 - 20:h // 2 + 20, w // 2 - 20:w // 2 + 20])
    dark = np.clip(1 - light / face, 0, 1)
    shine = np.clip((light - face) / (1 - face), 0, 1)
    white = shine > 0
    out = np.zeros(a.shape, np.float32)
    out[..., :3] = white[..., None]
    out[..., 3] = np.where(white, np.clip(shine * 1.15, 0, 1), np.clip(dark * 1.05, 0, 0.85)) * alpha
    return Image.fromarray((out * 255 + 0.5).astype(np.uint8), "RGBA")


def around(shape, margin, drop, blur, dark):
    """Only the shadow beside and under [shape] (none under it, so see-through boxes stay clear)."""
    w, h = shape.width + 2 * margin, shape.height + 2 * margin
    full = Image.new("L", (w, h))
    full.paste(shape, (margin, margin))
    moved = Image.new("L", (w, h))
    moved.paste(shape, (margin, margin + drop))
    soft = np.asarray(moved.filter(ImageFilter.GaussianBlur(blur)), np.float32) * dark
    soft *= 1 - np.asarray(full, np.float32) / 255
    out = Image.new("RGBA", (w, h))
    out.putalpha(Image.fromarray(soft.astype(np.uint8)))
    return out


def to_round(img):
    """A round button seen with its lower side is a little taller than wide: each column is fitted to a true circle."""
    side = img.width
    a = np.asarray(img.convert("RGBa"), np.float32)
    out = np.zeros((side, side, 4), np.float32)
    r = side / 2
    alpha = a[..., 3]
    for x in range(side):
        ys = np.nonzero(alpha[:, x] > 127)[0]
        half = np.sqrt(max(r * r - (x + 0.5 - r) ** 2, 0))
        top, bottom = r - half, r + half
        if len(ys) < 2 or half < 0.5:
            continue
        y = np.arange(int(top), min(side, int(np.ceil(bottom))))
        where = ys[0] + (y + 0.5 - top) / (bottom - top) * (ys[-1] - ys[0] + 1) - 0.5
        where = np.clip(where, ys[0], ys[-1])
        lo = np.floor(where).astype(int)
        hi, f = np.minimum(lo + 1, ys[-1]), (where - lo)[:, None]
        edge = np.clip(np.minimum(y + 1 - top, bottom - y), 0, 1)[:, None]
        out[y, x] = (a[lo, x] * (1 - f) + a[hi, x] * f) * edge
    return Image.fromarray(np.clip(out, 0, 255).astype(np.uint8), "RGBa").convert("RGBA")


def web(img, name, quality=92):
    img.save(os.path.join(WEB, name + ".webp"), quality=quality, alpha_quality=100, method=6, exact=True)


def relief(name, out, margin, drop, blur, dark, edge, round_it=False):
    """Light and shade of a slab, with its shadow outside, for the page's border-image."""
    img = calm(trim(load(name)), edge)
    if round_it:
        img = to_round(img)
    shade = around(img.getchannel("A"), margin * PX, drop * PX, blur * PX, dark)
    top = Image.new("RGBA", shade.size)
    top.paste(shade_of(img), (margin * PX, margin * PX))
    web(Image.alpha_composite(shade, top), out)
    print(out, shade.size)


def hollow(name):
    """The pressed-in picture, cut to just its hollow (with a sliver of the lit edge round it)."""
    img = load(name)
    edge = 20 - 4
    return calm(img.crop((edge, edge, img.width - edge, img.height - edge)), 9)


def rounded_mask(w, h, r):
    from PIL import ImageDraw
    big = Image.new("L", (w * 4, h * 4))
    ImageDraw.Draw(big).rounded_rectangle((0, 0, w * 4 - 1, h * 4 - 1), r * 4, fill=255)
    return big.resize((w, h), Image.LANCZOS)


def well(name, out, rgb, r, inner, size_dp=None):
    """A hollow in one colour, as a 9-patch: a text box, or the track of a switch."""
    shade = shade_of(hollow(name))
    w, h = shade.size
    mask = rounded_mask(w, h, r * PX)
    img = Image.new("RGBA", (w, h), (*rgb, 255))
    img = Image.alpha_composite(img, shade)
    img.putalpha(mask)
    if size_dp:
        k = size_dp / (h / PX)
        img = img.resize((round(w * k), round(h * k)), Image.LANCZOS)
        w, h = img.size
    i = [round(v * PX) for v in inner]
    nine(img, out, (w // 2 - 2, w // 2 + 2), (h // 2 - 2, h // 2 + 2), i)
    return img


def main():
    os.makedirs(RES, exist_ok=True)
    os.makedirs(WEB, exist_ok=True)

    # ---- The app's own screens ----
    jobs = []  # done side by side, they're slow to save
    add = lambda f, *args, **kw: jobs.append((f, args, kw))
    add(slab, "panel", "kp_panel", margin=14, drop=6, blur=6, inner=8, dark=0.6, lip=3)
    add(slab, "menu", "kp_menu", margin=10, drop=5, blur=4, inner=6, dark=0.65, lip=2)
    add(slab, "tile", "kp_tile", margin=4, drop=3, blur=2, inner=4, lip=4)
    add(slab, "tile-down", "kp_tile_down", margin=4, drop=1, blur=1, inner=4, lip=1)
    add(slab, "tile", "kp_chip", margin=3, drop=2, blur=1.5, inner=3, lip=3, scale=0.55)
    add(slab, "tile-down", "kp_chip_down", margin=3, drop=1, blur=1, inner=3, lip=1, scale=0.55)
    for n in ("button", "button-dark"):
        out = "kp_" + n.replace("-", "_")
        add(slab, n, out, margin=4, drop=3, blur=2, inner=3, lip=4, edge=9, scale=0.8)
        add(slab, n + "-down", out + "_down", margin=4, drop=1, blur=1, inner=3, lip=1, edge=9, scale=0.8)
    for n in ("disc", "disc-down"):
        img = trim(load(n))
        add(picture, shadowed(img, 22, 12 if n == "disc" else 4, 9), "kp_" + n.replace("-", "_"), 88)
    add(well, "well", "kp_well", (26, 12, 30), 17, (14, 10, 14, 10))
    add(well, "well-round", "kp_track", (64, 42, 68), 30, (0, 0, 0, 0), size_dp=28)
    add(well, "well-round", "kp_track_on", (214, 62, 118), 30, (0, 0, 0, 0), size_dp=28)
    for n in ("knob", "knob-on"):
        add(picture, shadowed(trim(load(n)), 20, 10, 8), "kp_" + n.replace("-", "_"), 30)
    off = shade_of(hollow("well"))
    box = Image.alpha_composite(Image.new("RGBA", off.size, (40, 20, 44, 255)), off)
    box.putalpha(rounded_mask(*off.size, 17 * PX))
    add(picture, smaller(box, 0.86), "kp_check_off", 32)
    add(picture, shadowed(trim(load("check")), 14, 8, 6), "kp_check_on", 32)
    ring = shade_of(hollow("well-round"))
    empty = Image.alpha_composite(Image.new("RGBA", ring.size, (40, 20, 44, 255)), ring)
    empty.putalpha(rounded_mask(*ring.size, 30 * PX))
    empty = smaller(empty, 0.86)
    add(picture, empty.copy(), "kp_radio_off", 32)
    dot = trim(load("pearl-on")).resize((round(empty.width * 0.56),) * 2, Image.LANCZOS)
    empty.alpha_composite(dot, ((empty.width - dot.width) // 2,) * 2)
    add(picture, empty, "kp_radio_on", 32)
    for n in ("pearl", "pearl-on"):
        add(picture, shadowed(trim(load(n)), 16, 10, 8, 0.6), "kp_" + n.replace("-", "_"), 40)
    add(picture, load("rod"), "kp_rod", 24)

    heart = trim(load("heart"))
    add(picture, heart, "kp_heart", 96)
    for i in range(24):
        f = os.path.join(SRC, f"beat-{i:02d}.png")
        if os.path.exists(f):
            add(picture, Image.open(f).convert("RGBA"), f"kp_beat_{i:02d}", 56)
    if os.path.exists(os.path.join(SRC, "backdrop.png")):
        back = Image.open(os.path.join(SRC, "backdrop.png")).convert("RGB")
        nodpi = os.path.join(APP, "res", "drawable-nodpi")
        os.makedirs(nodpi, exist_ok=True)
        back.resize((864, 1872), Image.LANCZOS).save(os.path.join(nodpi, "kp_backdrop.webp"), quality=92, method=6)
        back.resize((720, 1560), Image.LANCZOS).save(os.path.join(WEB, "wall.webp"), quality=86, method=6)

    # The app's icon: the heart on a lit plum ground (and its outline alone for one-colour icon themes).
    full = 432
    icon = Image.new("RGBA", (full, full))
    size = round(full * 0.51)
    fit = heart.copy()
    fit.thumbnail((size, size), Image.LANCZOS)
    at = ((full - fit.width) // 2, (full - fit.height) // 2)
    icon.paste(fit, at)
    shade = icon.getchannel("A").filter(ImageFilter.GaussianBlur(11)).point(lambda v: round(v * 0.5))
    under = Image.new("RGBA", (full, full))
    under.putalpha(Image.fromarray(np.roll(np.asarray(shade), 14, axis=0)))
    Image.alpha_composite(under, icon).save(os.path.join(RES, "ic_launcher_fg.webp"), lossless=True, method=6)
    yy, xx = np.mgrid[0:full, 0:full] / full
    glow = np.exp(-(((xx - 0.36) ** 2 + (yy - 0.28) ** 2) / 0.16))[..., None]
    ground = np.array([30, 12, 38]) * (1 - glow) + np.array([108, 42, 110]) * glow
    Image.fromarray(ground.astype(np.uint8), "RGB").save(os.path.join(RES, "ic_launcher_bg.webp"), quality=95, method=6)
    a = np.asarray(icon, np.float32)
    plus = (a[..., 1] > 150) & (a[..., 3] > 128)  # the white plus is cut out
    mono = np.zeros((full, full, 4), np.uint8)
    mono[..., :3] = 255
    mono[..., 3] = np.where(plus, 0, a[..., 3])
    alpha = Image.fromarray(mono[..., 3]).filter(ImageFilter.MedianFilter(5))
    m = Image.fromarray(mono, "RGBA")
    m.putalpha(alpha)
    m.save(os.path.join(RES, "ic_launcher_mono.webp"), lossless=True, method=6)

    # The pictures on the tiles and buttons: Microsoft's Fluent Emoji 3D.
    for name, code in {
        "order": "1f3b2", "speed": "23f1", "boxes": "1f4ac", "show": "1f39e", "stars": "2b50", "pictures": "1f4f7",
        "kin": "1f916", "bars": "1f39a", "lock": "1f512", "frame": "1f5bc",
    }.items():
        f = next(p for p in (os.path.join(EMOJI, code + end) for end in (".webp", "-fe0f.webp")) if os.path.exists(p))
        add(picture, Image.open(f).convert("RGBA"), "kp_i_" + name, 52)

    # A frame of light and shade for my pictures' thumbnails.
    frame = shade_of(calm(trim(load("relief-card")), 5))
    nine(frame, "kp_frame", (frame.width // 2 - 6, frame.width // 2 + 6), (frame.height // 2 - 6, frame.height // 2 + 6), (0, 0, 0, 0))

    # ---- The page ----
    add(relief, "relief-bubble", "bubble", 12, 5, 4, 0.55, edge=6)
    add(relief, "relief-card", "card", 12, 5, 4, 0.5, edge=5)
    add(relief, "relief-pill", "pill", 12, 5, 4, 0.55, edge=9, round_it=True)
    pressed = shade_of(hollow("well"))
    pressed.putalpha(Image.fromarray((np.asarray(pressed.getchannel("A"), np.float32) *
                                      np.asarray(rounded_mask(*pressed.size, 17 * PX), np.float32) / 255).astype(np.uint8)))
    add(web, pressed, "well")
    # The pearl's light, which look3d.js lays over Kindroid's line icons.
    light = trim(load("pearl")).convert("RGB").resize((128, 128), Image.LANCZOS)
    light.save(os.path.join(WEB, "light.webp"), lossless=True, method=6)

    with ThreadPoolExecutor(os.cpu_count()) as pool:
        for done in [pool.submit(f, *args, **kw) for f, args, kw in jobs]:
            done.result()


def smaller(img, share):
    """The picture, a little smaller in the same space."""
    out = Image.new("RGBA", img.size)
    small = img.resize((round(img.width * share), round(img.height * share)), Image.LANCZOS)
    out.paste(small, ((img.width - small.width) // 2, (img.height - small.height) // 2))
    return out


if __name__ == "__main__":
    main()
