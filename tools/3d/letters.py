"""
Photographs every letter of a font as a real 3D object (Blender, Cycles), all on one sheet.

    python letters.py <font.ttf> <out.png> [pixels per em] [samples] [only these characters]

Writes <out.png> (see-through, in neutral light and shade; fonts.py gives it its colours) and
<out.json> with each letter's place on the sheet. Needs: pip install bpy fonttools skia-pathops
"""
import json
import math
import sys

import bpy
from fontTools.pens.basePen import BasePen
from fontTools.ttLib import TTFont
from fontTools.ttLib.removeOverlaps import removeOverlaps

DEPTH = 0.140    # how thick a letter is, in ems
BEVEL = 0.038    # how round its edges are
LEAN = (0.10, 0.66)  # the back of the letter is moved right and down by this much of its depth

# Signs the app's screens use that the font doesn't have: {code point: (width, outlines)}, 1000 to the em.
EXTRAS = {
    0x25BE: (560, [[(70, 440), (490, 440), (280, 130)]]),                                     # small "opens" arrow
    0x2713: (760, [[(60, 330), (165, 435), (300, 300), (595, 640), (705, 540), (305, 85)]]),  # tick
    0x232B: (1180, [[(60, 350), (360, 690), (1110, 690), (1110, 10), (360, 10)],              # erase
                    [(700, 420), (800, 520), (880, 440), (780, 340), (880, 240), (800, 160), (700, 260),
                     (600, 160), (520, 240), (620, 340), (520, 440), (600, 520)]]),
}


class Splines(BasePen):
    """Collects a glyph's outline as cubic curves."""

    def __init__(self, glyphs):
        super().__init__(glyphs)
        self.paths = []

    def _moveTo(self, p):
        self.paths.append([("M", p)])

    def _lineTo(self, p):
        self.paths[-1].append(("L", p))

    def _curveToOne(self, a, b, c):
        self.paths[-1].append(("C", a, b, c))

    def _closePath(self):
        pass


def curve_points(path):
    """[(left handle, point, right handle)] of a closed outline."""
    pts = [[None, path[0][1], None]]
    for step in path[1:]:
        last = pts[-1]
        if step[0] == "L":
            a, b = last[1], step[1]
            if math.dist(a, b) < 1e-6:
                continue
            third = ((b[0] - a[0]) / 3, (b[1] - a[1]) / 3)
            last[2] = (a[0] + third[0], a[1] + third[1])
            pts.append([(b[0] - third[0], b[1] - third[1]), b, None])
        else:
            last[2] = step[1]
            pts.append([step[2], step[3], None])
    first, last = pts[0], pts[-1]
    if math.dist(first[1], last[1]) < 1e-3 and len(pts) > 1:
        first[0] = last[0]
        pts.pop()
    else:
        a, b = last[1], first[1]
        last[2] = (a[0] + (b[0] - a[0]) / 3, a[1] + (b[1] - a[1]) / 3)
        first[0] = (b[0] - (b[0] - a[0]) / 3, b[1] - (b[1] - a[1]) / 3)
    return pts


def letter(name, paths, em, at, material):
    data = bpy.data.curves.new(name, "CURVE")
    data.dimensions = "2D"
    data.fill_mode = "BOTH"
    data.resolution_u = 10
    data.extrude = DEPTH / 2 - BEVEL
    data.bevel_depth = BEVEL
    data.bevel_resolution = 5
    data.offset = -BEVEL * 0.74  # the round edge mostly eats into the letter, so it isn't fatter
    for path in paths:
        pts = curve_points(path)
        if len(pts) < 2:
            continue
        spline = data.splines.new("BEZIER")
        spline.bezier_points.add(len(pts) - 1)
        spline.use_cyclic_u = True
        for bp, (l, p, r) in zip(spline.bezier_points, pts):
            bp.handle_left_type = bp.handle_right_type = "FREE"
            bp.co = (p[0] / em, p[1] / em, 0)
            bp.handle_left = (l[0] / em, l[1] / em, 0)
            bp.handle_right = (r[0] / em, r[1] / em, 0)
    obj = bpy.data.objects.new(name, data)
    bpy.context.collection.objects.link(obj)
    mesh = bpy.data.meshes.new_from_object(obj.evaluated_get(bpy.context.evaluated_depsgraph_get()))
    bpy.data.objects.remove(obj)
    front = DEPTH / 2
    for v in mesh.vertices:
        down = front - v.co.z
        v.co.x += at[0] + down * LEAN[0]
        v.co.y += at[1] - down * LEAN[1]
    mesh.materials.clear()
    mesh.materials.append(material)
    for poly in mesh.polygons:
        poly.use_smooth = True
    solid = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(solid)
    solid.modifiers.new("edges", "WEIGHTED_NORMAL").keep_sharp = True


def studio(samples):
    """Lights that are the same for every letter: suns and an even sky (no lamps with a place)."""
    scene = bpy.context.scene
    scene.render.engine = "CYCLES"
    scene.cycles.device = "CPU"
    scene.cycles.samples = samples
    scene.cycles.use_denoising = True
    scene.cycles.max_bounces = 4
    scene.render.film_transparent = True
    scene.render.image_settings.file_format = "PNG"
    scene.render.image_settings.color_mode = "RGBA"
    scene.render.image_settings.color_depth = "16"
    scene.view_settings.view_transform = "Standard"
    world = bpy.data.worlds.new("sky")
    scene.world = world
    world.use_nodes = True
    nodes, links = world.node_tree.nodes, world.node_tree.links
    back = nodes["Background"]
    # Brighter towards the top of the letters, dark below them.
    where = nodes.new("ShaderNodeTexCoord")
    split = nodes.new("ShaderNodeSeparateXYZ")
    ramp = nodes.new("ShaderNodeValToRGB")
    links.new(where.outputs["Generated"], split.inputs[0])
    span = nodes.new("ShaderNodeMapRange")
    span.inputs["From Min"].default_value = -1
    span.inputs["From Max"].default_value = 1
    links.new(split.outputs["Y"], span.inputs[0])
    links.new(span.outputs[0], ramp.inputs[0])
    links.new(ramp.outputs[0], back.inputs[0])
    ramp.color_ramp.elements[0].color = (0.05, 0.05, 0.05, 1)
    ramp.color_ramp.elements[1].color = (1, 1, 1, 1)
    back.inputs[1].default_value = 0.42
    for turn, power, soft in (((-0.62, -0.42, 0), 1.9, 0.25), ((0.25, 0.1, 0), 0.5, 0.6)):
        sun = bpy.data.lights.new("sun", "SUN")
        sun.energy = power
        sun.angle = soft
        lamp = bpy.data.objects.new("sun", sun)
        lamp.rotation_euler = turn
        bpy.context.collection.objects.link(lamp)


def main():
    font_file, out = sys.argv[1], sys.argv[2]
    px = int(sys.argv[3]) if len(sys.argv) > 3 else 144
    samples = int(sys.argv[4]) if len(sys.argv) > 4 else 64
    only = sys.argv[5] if len(sys.argv) > 5 else None

    bpy.ops.wm.read_factory_settings(use_empty=True)
    studio(samples)
    plastic = bpy.data.materials.new("plastic")
    plastic.use_nodes = True
    look = plastic.node_tree.nodes["Principled BSDF"]
    look.inputs["Base Color"].default_value = (0.5, 0.5, 0.5, 1)
    look.inputs["Roughness"].default_value = 0.3
    look.inputs["Coat Weight"].default_value = 0.6
    look.inputs["Coat Roughness"].default_value = 0.12

    font = TTFont(font_file)
    removeOverlaps(font)
    em = font["head"].unitsPerEm
    glyphs = font.getGlyphSet()
    cmap = font.getBestCmap()
    names = sorted({n for c, n in cmap.items() if only is None or chr(c) in only})

    shapes = []
    for name in names:
        pen = Splines(glyphs)
        glyphs[name].draw(pen)
        if not pen.paths:
            continue
        pts = [p for path in pen.paths for step in path for p in step[1:]]
        shapes.append((name, pen.paths, min(p[0] for p in pts) / em, max(p[0] for p in pts) / em,
                       min(p[1] for p in pts) / em, max(p[1] for p in pts) / em))
    for code, (_, outlines) in EXTRAS.items():
        if only is None or chr(code) in only:
            pts = [(x * em / 1000, y * em / 1000) for o in outlines for x, y in o]
            paths = [[("M", o[0])] + [("L", p) for p in o[1:]] for o in
                     [[(x * em / 1000, y * em / 1000) for x, y in o] for o in outlines]]
            shapes.append((f"x{code:04x}", paths, min(p[0] for p in pts) / em, max(p[0] for p in pts) / em,
                           min(p[1] for p in pts) / em, max(p[1] for p in pts) / em))

    # Shelves: letters in rows, as wide as needed for a roughly square sheet.
    pad = 0.14
    wide = math.sqrt(sum((s[3] - s[2] + 2 * pad) * 1.45 for s in shapes)) * 1.05
    x = y = 0.0
    row = 0.0
    places = []
    for s in sorted(shapes, key=lambda s: -(s[5] - s[4])):
        w, h = s[3] - s[2] + 2 * pad, s[5] - s[4] + 2 * pad
        if x + w > wide:
            x, y, row = 0.0, y + row, 0.0
        places.append((s, x, y, w, h))
        x += w
        row = max(row, h)
    high = y + row
    width_px, height_px = math.ceil(wide * px), math.ceil(high * px)
    wide, high = width_px / px, height_px / px

    spots = {}
    for (name, paths, x0, x1, y0, y1), x, y, w, h in places:
        # Each letter's origin falls on a whole pixel, so it stays sharp when cut out.
        ox = round((x + pad - x0) * px) / px
        oy = round((high - y - pad - y1) * px) / px
        letter(name, paths, em, (ox, oy), plastic)
        spots[name] = {"x": math.floor(x * px), "y": math.floor(y * px), "w": math.floor(w * px), "h": math.floor(h * px),
                       "ox": round(ox * px), "oy": round((high - oy) * px)}

    cam = bpy.data.cameras.new("cam")
    cam.type = "ORTHO"
    cam.ortho_scale = max(wide, high)
    eye = bpy.data.objects.new("cam", cam)
    eye.location = (wide / 2, high / 2, 5)
    bpy.context.collection.objects.link(eye)
    scene = bpy.context.scene
    scene.camera = eye
    scene.render.resolution_x, scene.render.resolution_y = width_px, height_px
    scene.render.filepath = out
    bpy.ops.render.render(write_still=True)
    with open(out.rsplit(".", 1)[0] + ".json", "w") as f:
        json.dump({"px": px, "glyphs": spots, "extras": {f"{c:04x}": w for c, (w, _) in EXTRAS.items() if f"x{c:04x}" in spots}}, f)


main()
