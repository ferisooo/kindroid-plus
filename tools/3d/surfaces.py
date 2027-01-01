"""
Photographs the 3D parts of the look (Blender, Cycles): slabs, buttons, discs, wells,
switches, pearls, rods, the heart, the backdrop.

    python surfaces.py <out folder> [only these names, with commas]

Everything is seen straight from the front with the light from the top left, like the
letters. cut.py turns these into the app's pictures. Needs: pip install bpy
"""
import math
import os
import sys

import bpy
from mathutils import Vector

OUT = sys.argv[1]
ONLY = sys.argv[2].split(",") if len(sys.argv) > 2 else None


def clean(samples=96):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.render.engine = "CYCLES"
    scene.cycles.device = "CPU"
    scene.cycles.samples = samples
    scene.cycles.use_denoising = True
    scene.cycles.max_bounces = 6
    scene.render.film_transparent = True
    scene.render.image_settings.file_format = "PNG"
    scene.render.image_settings.color_mode = "RGBA"
    scene.view_settings.view_transform = "Standard"
    return scene


def sky(top, bottom, power):
    """An even sky: brighter at the top, so every part's upper edge catches light."""
    world = bpy.data.worlds.new("sky")
    bpy.context.scene.world = world
    world.use_nodes = True
    nodes, links = world.node_tree.nodes, world.node_tree.links
    back = nodes["Background"]
    where, split = nodes.new("ShaderNodeTexCoord"), nodes.new("ShaderNodeSeparateXYZ")
    span, ramp = nodes.new("ShaderNodeMapRange"), nodes.new("ShaderNodeValToRGB")
    links.new(where.outputs["Generated"], split.inputs[0])
    span.inputs["From Min"].default_value, span.inputs["From Max"].default_value = -1, 1
    links.new(split.outputs["Y"], span.inputs[0])
    links.new(span.outputs[0], ramp.inputs[0])
    links.new(ramp.outputs[0], back.inputs[0])
    ramp.color_ramp.elements[0].color = (*bottom, 1)
    ramp.color_ramp.elements[1].color = (*top, 1)
    # Little light from the sides, or every edge gets a dusty grey line.
    middle = ramp.color_ramp.elements.new(0.56)
    middle.color = (*(0.13 * t + 0.5 * b for t, b in zip(top, bottom)), 1)
    back.inputs[1].default_value = power


def sun(turn, power, soft, colour=(1, 1, 1)):
    light = bpy.data.lights.new("sun", "SUN")
    light.energy, light.angle, light.color = power, soft, colour
    lamp = bpy.data.objects.new("sun", light)
    lamp.rotation_euler = turn
    bpy.context.collection.objects.link(lamp)


def lamp(at, size, power, colour=(1, 1, 1)):
    light = bpy.data.lights.new("area", "AREA")
    light.energy, light.size, light.color = power, size, colour
    obj = bpy.data.objects.new("area", light)
    obj.location = at
    obj.rotation_euler = (-Vector(at)).to_track_quat("-Z", "Y").to_euler()
    bpy.context.collection.objects.link(obj)


def material(name, colour, rough=0.25, coat=1.0, metal=0.0, glow=None, under=0.0):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    look = m.node_tree.nodes["Principled BSDF"]
    look.inputs["Base Color"].default_value = (*colour, 1)
    look.inputs["Roughness"].default_value = rough
    look.inputs["Metallic"].default_value = metal
    look.inputs["Coat Weight"].default_value = coat
    look.inputs["Coat Roughness"].default_value = 0.06
    look.inputs["Subsurface Weight"].default_value = under
    look.inputs["Subsurface Radius"].default_value = (1.0, 0.35, 0.35)
    look.inputs["Subsurface Scale"].default_value = 0.15
    if glow:
        look.inputs["Emission Color"].default_value = (*glow[0], 1)
        look.inputs["Emission Strength"].default_value = glow[1]
    return m


def outline(points, depth, bevel, mat, z=0.0, steps=10, smooth=True):
    """A flat outline made thick, with round edges. Its front is at [z]."""
    data = bpy.data.curves.new("slab", "CURVE")
    data.dimensions, data.fill_mode, data.resolution_u = "2D", "BOTH", 24
    data.extrude, data.bevel_depth, data.bevel_resolution, data.offset = depth / 2 - bevel, bevel, steps, -bevel
    spline = data.splines.new("POLY")
    spline.points.add(len(points) - 1)
    spline.use_cyclic_u = True
    for p, (x, y) in zip(spline.points, points):
        p.co = (x, y, 0, 1)
    obj = bpy.data.objects.new("slab", data)
    bpy.context.collection.objects.link(obj)
    mesh = bpy.data.meshes.new_from_object(obj.evaluated_get(bpy.context.evaluated_depsgraph_get()))
    bpy.data.objects.remove(obj)
    for v in mesh.vertices:
        v.co.z += z - depth / 2
    mesh.materials.clear()
    mesh.materials.append(mat)
    for poly in mesh.polygons:
        poly.use_smooth = smooth
    solid = bpy.data.objects.new("slab", mesh)
    bpy.context.collection.objects.link(solid)
    solid.modifiers.new("edges", "WEIGHTED_NORMAL").keep_sharp = True
    return solid


def puffed(w, h, r, depth, bevel, mat, dome=0.16, z=0.0):
    """
    A slab with round edges and a gently puffed-up face (like a sweet), built ring by ring
    from its back to the middle of its face. The edge of its face is at [z].
    """
    steps, most = 14, min(w, h) / 2
    profile = []  # (how far in from the outline, height)
    for i in range(steps + 1):
        a = math.pi / 2 * i / steps
        profile.append((bevel * 0.5 * (1 - math.sin(a)), -depth + bevel * 0.5 * (1 - math.cos(a))))
    for i in range(steps + 1):
        a = math.pi / 2 * i / steps
        profile.append((bevel * (1 - math.cos(a)), -bevel + bevel * math.sin(a)))
    for i in range(1, 41):
        t = i / 40
        profile.append((bevel + (most - bevel) * t, dome * math.sin(math.pi / 2 * t)))
    verts, faces, n = [], [], 0
    for inset, up in profile:
        ring = rounded(max(w - 2 * inset, 0.002), max(h - 2 * inset, 0.002), max(min(r - inset, most - inset), 0.001), 24)
        n = len(ring)
        verts += [(x, y, up + z) for x, y in ring]
    for k in range(len(profile) - 1):
        for i in range(n):
            j = (i + 1) % n
            faces.append((k * n + i, k * n + j, (k + 1) * n + j, (k + 1) * n + i))
    mesh = bpy.data.meshes.new("slab")
    mesh.from_pydata(verts, [], faces)
    mesh.materials.append(mat)
    for poly in mesh.polygons:
        poly.use_smooth = True
    obj = bpy.data.objects.new("slab", mesh)
    bpy.context.collection.objects.link(obj)
    return obj


def lean(obj, down, front=0.0):
    """Moves the back down, so the slab's lower side shows its thickness."""
    for v in obj.data.vertices:
        v.co.y -= (front - v.co.z) * down


def rounded(w, h, r, n=28):
    pts = []
    for cx, cy, start in ((w / 2 - r, h / 2 - r, 0), (-w / 2 + r, h / 2 - r, 90), (-w / 2 + r, -h / 2 + r, 180), (w / 2 - r, -h / 2 + r, 270)):
        for i in range(n + 1):
            a = math.radians(start + 90 * i / n)
            pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    return pts


def softened(points, r, n=10):
    """The same outline with its corners rounded off."""
    out = []
    for i, p in enumerate(points):
        p, a, b = Vector(p), Vector(points[i - 1]), Vector(points[(i + 1) % len(points)])
        reach = min(r, (a - p).length * 0.45, (b - p).length * 0.45)
        start, end = p + (a - p).normalized() * reach, p + (b - p).normalized() * reach
        for k in range(n + 1):
            t = k / n
            out.append(tuple(start * (1 - t) ** 2 + p * 2 * t * (1 - t) + end * t ** 2))
    return out


def shoot(name, w, h, px, drop=0.0):
    """Takes the picture: [w] by [h] units, [px] pixels a unit, its middle [drop] below the face's."""
    cam = bpy.data.cameras.new("cam")
    eye = bpy.data.objects.new("cam", cam)
    bpy.context.collection.objects.link(eye)
    cam.type, cam.ortho_scale = "ORTHO", max(w, h)
    eye.location = (0, -drop, 20)
    scene = bpy.context.scene
    scene.camera = eye
    scene.render.resolution_x, scene.render.resolution_y = round(w * px), round(h * px)
    scene.render.filepath = os.path.join(OUT, name + ".png")
    bpy.ops.render.render(write_still=True)
    print("made", name, flush=True)


PINK = (1.0, 0.16, 0.38)
PLUM = (0.075, 0.03, 0.085)


def room(strength=1.0):
    sky((1, 1, 1), (0.03, 0.03, 0.05), 0.42 * strength)
    sun((-0.62, -0.42, 0), 1.9 * strength, 0.25)
    sun((0.95, 0.5, 0), 0.5 * strength, 0.4)


# One unit is 10 dp everywhere below; 40 pixels a unit is a 4x picture.

def relief(name, r, bevel, depth, down, rough=0.3, size=6.0, dome=0.14):
    """A neutral grey slab: cut.py keeps only its light and shade, to lay over any colour."""
    clean()
    room()
    obj = puffed(size, size, r, depth, bevel, material("grey", (0.5, 0.5, 0.5), rough, 0.8), dome)
    lean(obj, down)
    shoot(name, size + 1.0, size + 1.0, 40, drop=depth * down / 2)


def well(name, r, size=6.0, px=40):
    """A hollow pressed into a surface (neutral grey), for places to type and switch tracks."""
    clean()
    room()
    grey = material("grey", (0.5, 0.5, 0.5), 0.45, 0.3)
    cutter = outline(rounded(size, size, r), 0.9, 0.0001, grey, z=0.5, steps=0)
    bpy.ops.mesh.primitive_cube_add(size=1, location=(0, 0, -1))
    block = bpy.context.object
    block.scale = (size + 4, size + 4, 2)
    block.data.materials.append(grey)
    cut = block.modifiers.new("cut", "BOOLEAN")
    cut.object, cut.operation = cutter, "DIFFERENCE"
    cutter.hide_render = True
    edge = block.modifiers.new("round", "BEVEL")
    edge.width, edge.segments, edge.limit_method, edge.angle_limit = 0.10, 8, "ANGLE", math.radians(50)
    shoot(name, size + 1.0, size + 1.0, px)


def slab(name, colour, w, h, r, bevel, depth, down, rough=0.25, coat=1.0, under=0.0, rim=None, px=40, strength=1.0,
         margin=1.0, dome=0.16):
    """A glossy coloured slab, sitting in a thin rim of another colour if asked."""
    clean()
    room(strength)
    mat = material("slab", colour, rough, coat, under=under)
    if rim:
        ring = puffed(w, h, r, depth, bevel, material("rim", rim, 0.18, 1.0), 0.0)
        lean(ring, down)
        obj = puffed(w - 0.34, h - 0.34, r - 0.17, depth, bevel, mat, dome, z=0.10)
        lean(obj, down * 0.55, 0.10)
    else:
        obj = puffed(w, h, r, depth, bevel, mat, dome)
        lean(obj, down)
    shoot(name, w + margin, h + margin, px, drop=depth * down / 2)


def tick(name):
    """A chosen box in a list: a pink sweet with a white tick on it."""
    clean(128)
    room()
    lean(puffed(2.4, 2.4, 0.75, 0.8, 0.32, material("slab", PINK, 0.2, 1.0, under=0.15), 0.12), 0.3)
    pts = [(-0.66, -0.02), (-0.44, 0.20), (-0.17, -0.07), (0.45, 0.55), (0.67, 0.33), (-0.17, -0.51)]
    lean(outline(softened(pts, 0.14), 0.36, 0.09, material("white", (0.95, 0.92, 0.95), 0.2, 1.0), z=0.38, steps=8), 0.35, 0.38)
    shoot(name, 2.9, 2.9, 100, drop=0.12)


def ball(name, colour, glow=None, rough=0.12):
    clean(128)
    room()
    bpy.ops.mesh.primitive_uv_sphere_add(segments=128, ring_count=64, radius=1)
    bpy.context.object.data.materials.append(material("pearl", colour, rough, 1.0, glow=glow, under=0.2))
    bpy.ops.object.shade_smooth()
    shoot(name, 2.1, 2.1, 110)


def rod(name, colour):
    clean(96)
    room()
    bpy.ops.mesh.primitive_cylinder_add(vertices=128, radius=0.5, depth=8, rotation=(0, math.pi / 2, 0))
    bpy.context.object.data.materials.append(material("rod", colour, 0.14, 1.0))
    bpy.ops.object.shade_smooth()
    shoot(name, 2.0, 1.0, 120)


def fat_heart(size, mat, deep=0.62):
    """The round 3D heart (the classic formula), [size] wide, its front towards the eye."""
    import numpy as np
    from skimage.measure import marching_cubes
    n = 150

    def formula(x, y, z):
        a = x ** 2 + 2.25 * y ** 2 + z ** 2 - 1
        return a ** 3 - x ** 2 * z ** 3 - 0.1125 * y ** 2 * z ** 3

    def slope(x, y, z):
        a = 3 * (x ** 2 + 2.25 * y ** 2 + z ** 2 - 1) ** 2
        return np.stack([a * 2 * x - 2 * x * z ** 3, a * 4.5 * y - 0.225 * y * z ** 3,
                         a * 2 * z - 3 * x ** 2 * z ** 2 - 0.3375 * y ** 2 * z ** 2], 1)

    f = formula(*np.meshgrid(*(np.linspace(-1.5, 1.5, n),) * 3, indexing="ij"))
    verts, faces, _, _ = marching_cubes(np.cbrt(f), 0)
    verts = verts / (n - 1) * 3 - 1.5
    for _ in range(6):  # every point right onto the true surface, so the shine has no ripples
        g = slope(*verts.T)
        step = formula(*verts.T)[:, None] * g / np.maximum((g ** 2).sum(1, keepdims=True), 1e-2)
        verts -= np.clip(step, -0.01, 0.01)
    verts = np.stack([verts[:, 0] * 1.08, verts[:, 2] - 0.12, -verts[:, 1] * deep * 1.5], 1) * size / 2.46
    mesh = bpy.data.meshes.new("heart")
    mesh.from_pydata(verts.tolist(), [], faces.tolist())
    mesh.materials.append(mat)
    for poly in mesh.polygons:
        poly.use_smooth = True
    obj = bpy.data.objects.new("heart", mesh)
    bpy.context.collection.objects.link(obj)
    smooth = obj.modifiers.new("soft", "SMOOTH")
    smooth.factor, smooth.iterations = 0.5, 30
    return obj


def big_heart(name, turn=0.0, beat=1.0, px=512, samples=128, lift=0.95):
    """The app's heart: fat, glossy, with a white plus."""
    scene = clean(samples)
    sky((1, 0.95, 1), (0.10, 0.02, 0.10), 0.55)
    lamp((-3.2, 4.0, 5.0), 2.2, 420)
    lamp((4.0, -1.0, 3.0), 2.0, 110, (1, 0.6, 0.9))
    lamp((-1.5, -5.0, 0.2), 3.0, 60, (0.7, 0.4, 1))
    pivot = bpy.data.objects.new("pivot", None)
    bpy.context.collection.objects.link(pivot)
    body = fat_heart(2.5, material("heart", (1.0, 0.10, 0.30), 0.16, 1.0, under=0.25))
    body.parent = pivot
    if lift:
        white = material("plus", (0.95, 0.93, 0.95), 0.2, 1.0)
        a, b = 0.52, 0.155
        cross = [(b, b), (b, a), (-b, a), (-b, b), (-a, b), (-a, -b), (-b, -b), (-b, -a), (b, -a), (b, -b), (a, -b), (a, b)]
        sign = outline(softened(cross, 0.11), 0.60, 0.085, white, z=lift, steps=12)
        sign.parent = pivot
        sign.location = (0, 0.06, 0)
    pivot.rotation_euler = (math.radians(-8), turn, 0)
    pivot.scale = (beat, beat, beat)
    cam = bpy.data.cameras.new("cam")
    cam.lens = 85
    eye = bpy.data.objects.new("cam", cam)
    eye.location = (0, 0, 7.6)
    bpy.context.collection.objects.link(eye)
    scene.camera = eye
    scene.render.resolution_x = scene.render.resolution_y = px
    scene.render.filepath = os.path.join(OUT, name + ".png")
    bpy.ops.render.render(write_still=True)
    print("made", name, flush=True)


def backdrop(name, w, h, samples=128):
    """A quiet plum room behind the lock: silky folds, with hearts and pearls floating round the edge."""
    import random
    random.seed(5)
    scene = clean(samples)
    scene.render.film_transparent = False
    sky((0.5, 0.25, 0.5), (0.03, 0.01, 0.05), 0.35)
    lamp((-7, 12, 9), 6, 2600, (1, 0.6, 0.85))
    lamp((8, -9, 7), 6, 1300, (0.55, 0.35, 1))
    bpy.ops.mesh.primitive_grid_add(x_subdivisions=300, y_subdivisions=500, size=1)
    wall = bpy.context.object
    wall.scale = (16, 26, 1)
    bpy.ops.object.transform_apply(scale=True)
    for v in wall.data.vertices:
        x, y = v.co.x, v.co.y
        bend = x * 0.9 + y * 0.35 + 0.9 * math.sin(0.45 * y + 0.3 * x)
        v.co.z = -2.4 + 0.34 * math.sin(bend * 1.5) + 0.12 * math.sin(bend * 3.1 + 1.0)
    wall.data.materials.append(material("silk", (0.070, 0.018, 0.075), 0.34, 0.25))
    bpy.ops.object.shade_smooth()
    love = material("heart", (0.95, 0.08, 0.28), 0.16, 1.0, under=0.2)
    pearl = material("pearl", (0.75, 0.45, 0.72), 0.12, 1.0, under=0.1)
    # (x, y, z, size, heart?): none behind the words and keys in the middle.
    spots = [(-2.5, 6.1, 0.4, 1.7, 1), (2.3, 6.5, -0.4, 1.0, 1), (1.0, 5.6, -1.0, 0.5, 0), (2.95, 4.6, 0.9, 1.25, 1), (-3.0, 4.1, -0.8, 0.55, 0),
             (-3.1, 1.7, -0.6, 0.85, 1), (3.2, 1.2, -1.0, 0.5, 0), (-3.2, -1.6, -0.9, 0.45, 0), (3.1, -2.2, -0.5, 0.9, 1),
             (-2.8, -4.4, 0.5, 1.3, 1), (2.6, -5.2, -0.8, 0.6, 0), (-1.3, -6.0, -0.9, 0.5, 0), (1.9, -6.4, 0.5, 1.5, 1), (-2.9, -6.7, -0.6, 0.8, 1)]
    for x, y, z, size, loving in spots:
        if loving:
            o = fat_heart(size, love)
            o.location = (x, y, z)
            o.rotation_euler = (random.uniform(-0.4, 0.2), random.uniform(-0.6, 0.6), random.uniform(-0.45, 0.45))
        else:
            bpy.ops.mesh.primitive_uv_sphere_add(segments=96, ring_count=48, radius=size * 0.5, location=(x, y, z))
            bpy.context.object.data.materials.append(pearl)
            bpy.ops.object.shade_smooth()
    cam = bpy.data.cameras.new("cam")
    cam.lens = 40  # 14.4 high and 6.6 wide at the hearts
    eye = bpy.data.objects.new("cam", cam)
    eye.location = (0, 0, 24)
    # In focus between the far pearls and the near hearts: those go a little soft.
    cam.dof.use_dof, cam.dof.focus_distance, cam.dof.aperture_fstop = True, 24.8, 0.3
    bpy.context.collection.objects.link(eye)
    scene.camera = eye
    cam.sensor_fit = "VERTICAL"
    scene.render.resolution_x, scene.render.resolution_y = w, h
    scene.render.filepath = os.path.join(OUT, name + ".png")
    bpy.ops.render.render(write_still=True)
    print("made", name, flush=True)


PARTS = {
    # Light and shade for the page's own colours.
    "relief-bubble": lambda n: relief(n, 2.0, 0.42, 1.0, 0.42),
    "relief-pill": lambda n: relief(n, 2.99, 0.55, 1.2, 0.45),
    "relief-card": lambda n: relief(n, 1.6, 0.30, 0.8, 0.35),
    "well": lambda n: well(n, 1.6),
    "well-round": lambda n: well(n, 2.99),
    # The app's own pieces.
    "panel": lambda n: slab(n, (0.024, 0.010, 0.030), 8, 8, 2.6, 0.34, 0.9, 0.5, 0.3, 0.8, rim=(0.55, 0.06, 0.20)),
    "tile": lambda n: slab(n, (0.20, 0.07, 0.19), 6, 6, 1.8, 0.42, 1.1, 0.5, 0.24, 1.0),
    "tile-down": lambda n: slab(n, (0.15, 0.05, 0.145), 6, 6, 1.8, 0.42, 0.9, 0.16, 0.24, 1.0),
    "button": lambda n: slab(n, PINK, 6, 4.4, 2.19, 0.62, 1.4, 0.45, 0.2, 1.0, 0.15),
    "button-down": lambda n: slab(n, (0.8, 0.10, 0.28), 6, 4.4, 2.19, 0.62, 1.3, 0.14, 0.2, 1.0, 0.15),
    "button-dark": lambda n: slab(n, (0.20, 0.07, 0.19), 6, 4.4, 2.19, 0.62, 1.4, 0.45, 0.22, 1.0),
    "button-dark-down": lambda n: slab(n, (0.14, 0.05, 0.13), 6, 4.4, 2.19, 0.62, 1.3, 0.14, 0.22, 1.0),
    "disc": lambda n: slab(n, (0.20, 0.07, 0.19), 7.2, 7.2, 3.59, 0.9, 2.0, 0.35, 0.2, 1.0, px=36, rim=(0.75, 0.08, 0.26)),
    "disc-down": lambda n: slab(n, (0.55, 0.06, 0.20), 7.2, 7.2, 3.59, 0.9, 1.7, 0.12, 0.2, 1.0, px=36, rim=(0.95, 0.14, 0.36)),
    "menu": lambda n: slab(n, (0.045, 0.018, 0.052), 6, 6, 1.6, 0.30, 0.8, 0.4, 0.28, 0.9, rim=(0.55, 0.06, 0.20)),
    "knob": lambda n: slab(n, (0.9, 0.86, 0.9), 2.6, 2.6, 1.29, 0.5, 1.2, 0.25, 0.18, 1.0, px=100, margin=0.4),
    "knob-on": lambda n: slab(n, (1.0, 0.20, 0.42), 2.6, 2.6, 1.29, 0.5, 1.2, 0.25, 0.18, 1.0, 0.2, px=100, margin=0.4),
    "check": lambda n: tick(n),
    "pearl": lambda n: ball(n, (0.55, 0.42, 0.58)),
    "pearl-on": lambda n: ball(n, (1.0, 0.14, 0.36), ((1.0, 0.1, 0.35), 0.25)),
    "rod": lambda n: rod(n, (1.0, 0.16, 0.38)),
    "heart": lambda n: big_heart(n, px=1024, samples=192),
}

if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    names = ONLY or list(PARTS)
    for n in names:
        if n == "backdrop":
            backdrop(n, 864, 1872)
        elif n == "backdrop-test":
            backdrop(n, 300, 650, 32)
        elif n == "beat":
            # Loading: the heart turns round once while it beats.
            for i in range(24):
                t = i / 24
                big_heart(f"beat-{i:02d}", turn=math.radians(24) * math.sin(2 * math.pi * t),
                          beat=1 + 0.07 * math.sin(4 * math.pi * t), px=224, samples=48, lift=0.84)
        else:
            PARTS[n](n)
