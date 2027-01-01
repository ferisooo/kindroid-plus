"""
Packs pictures into fonts (CBDT, the kind colour emoji use), so text on the page and in the
app stays normal text but every letter shown is a picture of a 3D one.

    python fonts.py letters <sheet.png> <font.ttf> <out.ttf> <name> <rrggbb> [emoji folder] [emoji, as codes with commas]
    python fonts.py emoji <folder of webp pictures> <out.ttf> <things | people | flags>

Letters: takes letters.py's sheet, gives the neutral light and shade a colour, and keeps the
font's own widths and kerning. Emoji: Microsoft's Fluent Emoji 3D pictures (MIT), named by
their code points ("2764-fe0f.webp"); joined ones (families, flags) become ligatures.
Needs: pip install fonttools pillow numpy imagequant
"""
import io
import json
import math
import os
import sys
from multiprocessing import Pool

import numpy as np
from fontTools import subset
from fontTools.fontBuilder import FontBuilder
from fontTools.ttLib import TTFont, newTable
from fontTools.ttLib.tables.BitmapGlyphMetrics import SmallGlyphMetrics
from fontTools.ttLib.tables.C_B_D_T_ import cbdt_bitmap_format_17
from fontTools.ttLib.tables.E_B_L_C_ import (BitmapSizeTable, SbitLineMetrics, Strike,
                                             eblc_index_sub_table_1)
from PIL import Image, ImageOps

LETTER_SIZES = (60, 116)  # (the format can't hold letters much taller than this)
EMOJI_SIZES = (96,)
EDGE = 16


def png(img):
    """A small PNG: at most 256 colours (with see-through), picked for this very picture."""
    import imagequant
    small = imagequant.quantize_pil_image(img, dithering_level=0.6, max_colors=256, min_quality=0, max_quality=96)
    out = io.BytesIO()
    small.save(out, "PNG", optimize=True)
    return out.getvalue()


def _emoji_picture(job):
    """One emoji at one size: (png, width, height, left, top)."""
    path, side = job
    found = cut(scaled(Image.open(path).convert("RGBA"), side / 256))
    if not found:
        return None
    img, x, y = found
    return png(img), img.width, img.height, x, y


def picture_tables(font, strikes):
    """strikes: {ppem: {glyph name: (png bytes, width, height, left, top, advance)}}"""
    order = {n: i for i, n in enumerate(font.getGlyphOrder())}
    cblc, cbdt = newTable("CBLC"), newTable("CBDT")
    cblc.version = cbdt.version = 3.0
    cblc.strikes, cbdt.strikeData = [], []
    hhea, em = font["hhea"], font["head"].unitsPerEm
    for ppem, glyphs in sorted(strikes.items()):
        names = sorted(glyphs, key=order.get)
        data = {}
        for name in names:
            raw, w, h, left, top, advance = glyphs[name]
            g = cbdt_bitmap_format_17(b"", font)
            g.data = None
            m = g.metrics = SmallGlyphMetrics()
            m.height, m.width, m.BearingX, m.BearingY, m.Advance = h, w, left, top, advance
            g.imageData = raw
            for k in ("data", "ttFont"):
                g.__dict__.pop(k, None)
            data[name] = g
        strike = Strike()
        size = strike.bitmapSizeTable = BitmapSizeTable()
        line = SbitLineMetrics()
        line.ascender = round(hhea.ascent * ppem / em)
        line.descender = round(hhea.descent * ppem / em)
        line.widthMax = max(g[1] for g in glyphs.values())
        for k in ("caretSlopeNumerator", "caretSlopeDenominator", "caretOffset", "minOriginSB", "minAdvanceSB",
                  "maxBeforeBL", "minAfterBL", "pad1", "pad2"):
            setattr(line, k, 0)
        size.hori = size.vert = line
        size.colorRef = 0
        size.ppemX = size.ppemY = ppem
        size.bitDepth, size.flags = 32, 1
        size.numberOfIndexSubTables = 0
        size.startGlyphIndex, size.endGlyphIndex = order[names[0]], order[names[-1]]
        # One index per run of neighbours (glyphs without a picture, like the space, break it).
        runs, run = [], []
        for name in names:
            if run and order[name] != order[run[-1]] + 1:
                runs.append(run)
                run = []
            run.append(name)
        runs.append(run)
        strike.indexSubTables = []
        for run in runs:
            sub = eblc_index_sub_table_1(b"", font)
            for k in ("data", "ttFont"):
                sub.__dict__.pop(k, None)
            sub.indexFormat, sub.imageFormat, sub.names = 1, 17, run
            sub.firstGlyphIndex, sub.lastGlyphIndex = order[run[0]], order[run[-1]]
            strike.indexSubTables.append(sub)
        cblc.strikes.append(strike)
        cbdt.strikeData.append(data)
    font["CBLC"], font["CBDT"] = cblc, cbdt
    for tag in ("glyf", "loca", "cvt ", "fpgm", "prep", "gasp", "hdmx", "VDMX", "LTSH", "DSIG", "STAT"):
        if tag in font:
            del font[tag]


def rename(font, name):
    table = font["name"]
    keep = [n for n in table.names if n.nameID in (0, 13, 14)]
    table.names = keep
    for i, words in ((1, name), (2, "Regular"), (3, name), (4, name), (6, name.replace(" ", ""))):
        table.setName(words, i, 3, 1, 0x409)


def colour(sheet, rgb, spots):
    """
    Neutral light and shade in [rgb]: its own colour on the faces (a little lighter at the top
    of each letter and richer at the bottom), deep on the sides, white where it shines.
    """
    a = np.asarray(sheet, dtype=np.float32) / 255
    light, alpha = a[..., :3].mean(-1), a[..., 3]
    face = np.median(light[alpha > 0.99])
    t = light / max(face, 1e-3)
    px = spots["px"]
    for s in spots["glyphs"].values():
        part = t[s["y"]:s["y"] + s["h"], s["x"]:s["x"] + s["w"]]
        up = (s["oy"] - s["y"] - np.arange(part.shape[0], dtype=np.float32)) / px  # ems above the line
        part *= np.clip(0.90 + 0.20 * up, 0.86, 1.05)[:, None]
    base = np.array([int(rgb[i:i + 2], 16) for i in (0, 2, 4)], dtype=np.float32) / 255
    deep = base ** 2.0 * 0.26          # the darkest side: the same hue, richer
    low = np.clip((t - 0.30) / 0.68, 0, 1)[..., None]
    high = np.clip((t - 1.01) / 0.17, 0, 1)[..., None] * 0.92
    out = deep + (base - deep) * low
    out = out + (1 - out) * high
    img = np.dstack([out, alpha])
    return Image.fromarray((np.clip(img, 0, 1) * 255 + 0.5).astype(np.uint8), "RGBA")


def read_sheet(path):
    """Blender's 16-bit see-through PNG as 8-bit."""
    return Image.open(path).convert("RGBA")


def cut(img):
    """Cuts the empty space off: (picture, left, top) or None when there's nothing."""
    box = img.getchannel("A").point(lambda v: 255 if v > 2 else 0).getbbox()
    return (img.crop(box), box[0], box[1]) if box else None


def scaled(img, factor):
    """Smaller, without dark edges (see-through parts don't bleed in)."""
    if factor == 1:
        return img
    w, h = max(1, round(img.width * factor)), max(1, round(img.height * factor))
    return img.convert("RGBa").resize((w, h), Image.LANCZOS, reducing_gap=3.0).convert("RGBA")


def letters(sheet_file, font_file, out, name, rgb, folder=None, codes=""):
    font = TTFont(font_file)
    options = subset.Options()
    options.hinting = False
    options.layout_features = ["kern", "mark", "ccmp"]
    options.notdef_outline = False
    options.glyph_names = True
    sub = subset.Subsetter(options)
    sub.populate(unicodes=list(font.getBestCmap()))
    sub.subset(font)
    with open(sheet_file.rsplit(".", 1)[0] + ".json") as f:
        spots = json.load(f)
    px, em = spots["px"], font["head"].unitsPerEm
    # The signs Nunito doesn't have, drawn by letters.py itself.
    add_signs(font, {int(c, 16): ("x" + c, width) for c, width in spots.get("extras", {}).items()})
    # A see-through edge, so letters at the side of the sheet can be cut out with room to spare.
    sheet = ImageOps.expand(colour(read_sheet(sheet_file), rgb, spots), EDGE).convert("RGBa")
    strikes = {}
    for ppem in LETTER_SIZES:
        k = px / ppem
        glyphs = {}
        for glyph, s in spots["glyphs"].items():
            if glyph not in font["hmtx"].metrics:
                continue
            # Shrunk so that the letter's origin falls on a whole pixel: every letter sits on the line.
            left, top = math.ceil((s["ox"] - s["x"]) / k), math.ceil((s["oy"] - s["y"]) / k)
            w = left + math.ceil((s["x"] + s["w"] - s["ox"]) / k)
            h = top + math.ceil((s["y"] + s["h"] - s["oy"]) / k)
            x0, y0 = s["ox"] - left * k + EDGE, s["oy"] - top * k + EDGE
            found = cut(sheet.resize((w, h), Image.LANCZOS, box=(x0, y0, x0 + w * k, y0 + h * k)).convert("RGBA"))
            if not found:
                continue
            img, cx, cy = found
            advance = round(font["hmtx"][glyph][0] * ppem / em)
            glyphs[glyph] = (png(img), img.width, img.height, cx - left, top - cy, advance)
        strikes[ppem] = glyphs
    if folder:
        add_emoji(font, strikes, folder, codes)
    picture_tables(font, strikes)
    rename(font, name)
    font.save(out)
    print(out, os.path.getsize(out) // 1024, "KB")


def add_signs(font, signs, pictures=()):
    """New characters: {code point: (glyph name, width)}; [pictures]: the ones that are emoji."""
    from fontTools.ttLib.tables._c_m_a_p import CmapSubtable
    order = font.getGlyphOrder()
    for name, width in signs.values():
        order.append(name)
        font["hmtx"][name] = (width, 0)
    font.setGlyphOrder(order)
    font["maxp"].numGlyphs = len(order)
    font["hhea"].numberOfHMetrics = len(order)
    everything = {**font.getBestCmap(), **{c: n for c, (n, _) in signs.items()}}
    small = CmapSubtable.newSubtable(4)
    small.platformID, small.platEncID, small.language = 3, 1, 0
    small.cmap = {c: n for c, n in everything.items() if c < 0x10000}
    full = CmapSubtable.newSubtable(12)
    full.platformID, full.platEncID, full.language, full.cmap = 3, 10, 0, everything
    font["cmap"].tables = [small, full]
    if pictures:
        look = CmapSubtable.newSubtable(14)
        look.platformID, look.platEncID, look.language, look.cmap = 0, 5, 0, {}
        look.uvsDict = {0xFE0F: [(c, None) for c in sorted(pictures)]}
        font["cmap"].tables.insert(0, look)


def add_emoji(font, strikes, folder, codes):
    """A few emoji in the letters' own font, for the app's own screens."""
    em = font["head"].unitsPerEm
    names = {int(c, 16): "e" + c for c in codes.split(",")}
    add_signs(font, {c: (n, round(em * 1.22)) for c, n in names.items()}, set(names))
    for n in names.values():
        code = n[1:]
        path = next(p for p in (os.path.join(folder, code + end) for end in (".webp", "-fe0f.webp")) if os.path.exists(p))
        img = Image.open(path).convert("RGBA")
        for ppem in strikes:
            small, x, y = cut(scaled(img, round(ppem * 1.16) / img.width))
            strikes[ppem][n] = (png(small), small.width, small.height, x + round(ppem * 0.03), round(ppem * 0.93) - y, round(ppem * 1.22))


TONES = range(0x1F3FB, 0x1F400)
LETTERS = range(0x1F1E6, 0x1F200)  # two of these make a country's flag


def emoji(folder, out, part):
    """Three fonts, so the page only loads what a chat uses: things (faces, hearts, animals…),
    people (everything that comes in skin tones) and flags."""
    files = {}
    for f in sorted(os.listdir(folder)):
        if f.endswith(".webp"):
            seq = tuple(int(c, 16) for c in f[:-5].replace("_", "-").split("-"))
            # Not the keycaps, (c), (r) and tm: numbers and signs in a message stay letters.
            if seq[0] > 0x2000 and seq[0] != 0x2122:
                files[seq] = os.path.join(folder, f)
    toned = {seq[0] for seq in files if any(c in TONES for c in seq)}

    def belongs(seq):
        if any(c in LETTERS or 0xE0000 <= c for c in seq):
            return "flags"
        return "people" if seq[0] in toned or seq[0] in TONES else "things"

    # Two people with two different skin tones: hundreds of pictures nobody types; the phone's own show.
    files = {seq: f for seq, f in files.items() if belongs(seq) == part and sum(c in TONES for c in seq) < 2}
    em, ascent, descent = 1000, 950, -250
    advance, side = 1220, 1.16
    singles = sorted({c for seq in files for c in seq} | {0x200D, 0xFE0F})
    seqs = {}
    for seq, path in files.items():
        bare = tuple(c for c in seq if c != 0xFE0F)
        # The plain name wins over one that only adds the "show as a picture" mark.
        if bare not in seqs or len(seq) < len(seqs[bare][0]):
            seqs[bare] = (seq, path)
    order = [".notdef"] + [f"u{c:04x}" for c in singles]
    joined = {}
    for bare in seqs:
        if len(bare) > 1:
            joined[bare] = "j" + "_".join(f"{c:x}" for c in bare)
    order += sorted(joined.values())
    fb = FontBuilder(em, isTTF=True)
    fb.setupGlyphOrder(order)
    fb.setupCharacterMap({c: f"u{c:04x}" for c in singles if c != 0xFE0F},
                         uvs=[(c, 0xFE0F, None) for c in singles if c > 0x2000 and c not in (0x200D, 0xFE0F)])
    drawn = {f"u{b[0]:04x}" if len(b) == 1 else joined[b]: p for b, (_, p) in seqs.items()}
    fb.setupHorizontalMetrics({n: (advance if n in drawn else 0, 0) for n in order})
    fb.setupHorizontalHeader(ascent=ascent, descent=descent)
    fb.setupNameTable({"familyName": "KP Emoji " + part, "styleName": "Regular"})
    fb.setupOS2(sTypoAscender=ascent, sTypoDescender=descent, usWinAscent=ascent, usWinDescent=-descent)
    fb.setupPost(keepGlyphNames=False)
    # Joined emoji (families, flags, skin tones), longest first.
    rules = []
    for bare, name in joined.items():
        rules.append((len(bare), " ".join(f"u{c:04x}" for c in bare), name))
    rules.sort(key=lambda r: (-r[0], r[1]))
    fea = "languagesystem DFLT dflt;\nfeature ccmp {\n"
    fea += "".join(f"  sub {seq} by {name};\n" for _, seq, name in rules) + "} ccmp;\n"
    from fontTools.feaLib.builder import addOpenTypeFeaturesFromString
    addOpenTypeFeaturesFromString(fb.font, fea)
    strikes = {}
    for ppem in EMOJI_SIZES:
        glyphs = {}
        jobs = [(p, round(ppem * side)) for p in drawn.values()]
        with Pool() as pool:
            for name, got in zip(drawn, pool.map(_emoji_picture, jobs, chunksize=40)):
                if got:
                    raw, w, h, x, y = got
                    glyphs[name] = (raw, w, h, x + round(ppem * 0.03), round(ppem * 0.93) - y, round(ppem * advance / em))
        strikes[ppem] = glyphs
    picture_tables(fb.font, strikes)
    fb.font.save(out)
    print(out, os.path.getsize(out) // 1024, "KB,", len(drawn), "emoji, starting with", ranges({b[0] for b in seqs}))


def ranges(codes):
    """For the page's unicode-range."""
    out, codes = [], sorted(codes)
    start = last = codes[0]
    for c in codes[1:] + [None]:
        if c is not None and c == last + 1:
            last = c
            continue
        out.append(f"U+{start:X}" + (f"-{last:X}" if last != start else ""))
        start = last = c
    return ",".join(out)


if __name__ == "__main__":
    {"letters": letters, "emoji": emoji}[sys.argv[1]](*sys.argv[2:])
