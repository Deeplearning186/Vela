"""Render Vela's napping book cat with Blender's Python module.

Run python tools/artwork/studio_cat.py with bpy 4.3, numpy 1.26 and Pillow
installed. All meshes, markings and materials are generated here.
"""

import argparse
import math
from pathlib import Path
from tempfile import TemporaryDirectory

import bpy
import numpy as np
from mathutils import Vector
from PIL import Image


ROOT = Path(__file__).resolve().parents[2]
OUTPUT = ROOT / "app/src/main/res/drawable-nodpi/studio_cat.webp"
pi = math.pi
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene


def linear(hex_rgb):
    rgb = np.array([int(hex_rgb[i:i+2], 16) / 255 for i in (0, 2, 4)])
    return np.where(rgb <= 0.04045, rgb / 12.92, ((rgb + 0.055) / 1.055) ** 2.4)


def clay(name, color, roughness=.62, metallic=0):
    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    nodes, links = mat.node_tree.nodes, mat.node_tree.links
    bsdf = nodes.get("Principled BSDF")
    if color:
        bsdf.inputs["Base Color"].default_value = (*linear(color), 1)
    else:
        pigment = nodes.new("ShaderNodeVertexColor")
        pigment.layer_name = "Pigment"
        links.new(pigment.outputs["Color"], bsdf.inputs["Base Color"])
    bsdf.inputs["Roughness"].default_value = roughness
    bsdf.inputs["Metallic"].default_value = metallic
    bsdf.inputs["Specular IOR Level"].default_value = .32
    noise = nodes.new("ShaderNodeTexNoise")
    noise.inputs["Scale"].default_value = 105
    noise.inputs["Detail"].default_value = 2
    bump = nodes.new("ShaderNodeBump")
    bump.inputs["Strength"].default_value = .125
    bump.inputs["Distance"].default_value = .011
    links.new(noise.outputs["Fac"], bump.inputs["Height"])
    links.new(bump.outputs["Normal"], bsdf.inputs["Normal"])
    return mat


ginger, stripe, ivory = "FF9F3D", "BC4F1D", "FFEDCD"
fur = clay("Painted fur", None)
orange = clay("Ginger", ginger)
milk = clay("Cream", ivory)
toes = clay("Whiskers and toe seams", "924530")
blush = clay("Ear", "FF8979")
nose = clay("Nose", "EF6961", .43)
ink = clay("Espresso", "452326")
scarf = clay("Sage", "549863")
trim = clay("Light sage", "8CC365")
jade = clay("Celadon leather", "206154")
amber = clay("Honey leather", "B25822")
paper = clay("Pages", "F7D696")
pages = clay("Page edges", "BC8453")
gilt = clay("Gilt", "FFC352", .33, .46)
red = clay("Grosgrain", "D33A2D")


def pose(obj, name, origin, rotation=(0, 0, 0), parent=None, material=None):
    obj.name = name
    obj.parent = parent
    obj.location = origin
    obj.rotation_euler = rotation
    if material:
        obj.data.materials.append(material)
        for f in obj.data.polygons:
            f.use_smooth = True
    return obj


def group(name, pos, rotation):
    obj = bpy.data.objects.new(name, None)
    scene.collection.objects.link(obj)
    return pose(obj, name, pos, rotation)


def ball(name, mat, pos, radii, parent=None, rot=(0, 0, 0)):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=48, ring_count=28)
    obj = pose(bpy.context.object, name, pos, rot, parent, mat)
    obj.scale = radii
    return obj


def box(name, mat, pos, dims, rounding, parent=None, rot=(0, 0, 0)):
    bpy.ops.mesh.primitive_cube_add(size=1)
    obj = bpy.context.object
    obj.dimensions = dims
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    bevel(obj, rounding)
    return pose(obj, name, pos, rot, parent, mat)


def bevel(obj, amount):
    mod = obj.modifiers.new("Rolled edges", "BEVEL")
    mod.width = amount
    mod.segments = 5
    obj.modifiers.new("Weighted normals", "WEIGHTED_NORMAL")


def mesh(name, mat, vertices, faces, parent=None, colors=None):
    data = bpy.data.meshes.new(name)
    data.from_pydata(vertices, [], faces)
    data.update()
    if colors is not None:
        attr = data.color_attributes.new(name="Pigment", type="FLOAT_COLOR", domain="POINT")
        rgba = np.ones((len(vertices), 4), dtype=np.float32)
        rgba[:, :3] = colors.reshape(-1, 3)
        attr.data.foreach_set("color", rgba.ravel())
    obj = bpy.data.objects.new(name, data)
    scene.collection.objects.link(obj)
    return pose(obj, name, (0, 0, 0), parent=parent, material=mat)


def stroke(name, mat, points, thickness, parent=None, tips=.7):
    curve = bpy.data.curves.new(name, "CURVE")
    curve.dimensions = "3D"
    curve.bevel_depth = thickness
    curve.bevel_resolution = 4
    curve.resolution_u = 10
    curve.use_fill_caps = True
    path = curve.splines.new("BEZIER")
    path.bezier_points.add(len(points)-1)
    for i, (p, xyz) in enumerate(zip(path.bezier_points, points)):
        p.co = xyz
        p.handle_left_type = p.handle_right_type = "AUTO"
        p.radius = tips if i in (0, len(points)-1) else 1
    obj = bpy.data.objects.new(name, curve)
    scene.collection.objects.link(obj)
    pose(obj, name, (0, 0, 0), parent=parent)
    curve.materials.append(mat)
    if tips:
        for xyz in (points[0], points[-1]):
            ball(name, mat, xyz, (tips * thickness,) * 3, parent)


def pigment(base, color, amount):
    return base + (linear(color) - base) * np.clip(amount[..., None], 0, 1)


def rings(name, mat, verts, parent, colors=None):
    rows, cols, _ = verts.shape
    faces = []
    for row in range(rows-1):
        base = row*cols
        for col in range(cols):
            a = base + col
            b = base + (col+1) % cols
            faces.append((a, b, b+cols, a+cols))
    faces += [tuple(range(cols-1, -1, -1)), tuple(range((rows-1)*cols, rows*cols))]
    return mesh(name, mat, verts.reshape(-1, 3).tolist(), faces, parent, colors)


def coat(name, radii, parent, pattern):
    angle = np.linspace(0, 2*pi, 512, endpoint=False)
    latitude = np.linspace(-pi/2+.001, pi/2-.001, 256)[:, None]
    x = np.cos(latitude)*np.sin(angle)
    y = -np.cos(latitude)*np.cos(angle)
    z = np.broadcast_to(np.sin(latitude), x.shape)
    vertices = np.stack((x, y, z), axis=-1) * radii
    rings(name, fur, vertices, parent, pattern(x, y, z))


def face_paint(x, _y, z):
    u = np.abs(x)
    c = pigment(linear(ginger), "FF8A34", z*.72)
    # Three forehead stripes and two short marks on each cheek.
    stripes = [
        ((u/.09)**2 + ((z-.82)/.48)**2),
        (((u-.29+.15*(.67-z))/.075)**2 + ((z-.82)/.35)**2),
        (((u-.98)/.25)**2 + ((z-.14-.26*(u-.9))/.071)**2),
        (((u-.99)/.21)**2 + ((z+.08-.24*(u-.9))/.061)**2),
    ]
    c = pigment(c, stripe, (1-np.min(stripes, axis=0))*4)
    c = pigment(c, ivory, (-.39 + .39*np.exp(-(x/.37)**2) - z)*42)
    c = pigment(c, "FF7059", .88 * (1 - ((u-.566)/.16)**2 - ((z+.187)/.11)**2))
    return c


def back_paint(x, _y, z):
    c = pigment(linear(ginger), "FF9231", z*.85)
    for i in range(3):
        offset = .06 + .28*i + .23*(.6-z)
        c = pigment(c, stripe, (1 - ((x-offset)/.098)**2 - ((z-.88)/(.66-.055*i))**2)*5)
    return c


def books():
    # The lower book faces spine-out, the top one shows the fore edge.
    base = group("Forest almanac", (-.025, .01, 0), (0, 0, .115))
    top = group("Field notes", (.035, .015, .38), (0, 0, -.075))
    for book, cover, w, d, h in [(base, jade, 4.27, 1.98, .395), (top, amber, 4.06, 2.04, .34)]:
        for z in (.041, h-.041):
            box("Cover", cover, (0, 0, z), (w, d, .09), .043, book)
        box("Text block", paper, (0, 0, h/2), (w-.135, d-.135, h-.126), .045, book)
        for z in (h*.38, h*.6):
            box("Gilded edges", pages, (0, 0, z), (w-.13, d-.13, .009), .004, book)
    box("Rounded spine", jade, (0, -.889, .197), (4.275, .321, .408), .143, base)
    for x in (-1.82, -1.69, 1.69, 1.82):
        box("Bands", gilt, (x, -.89, .197), (.045, .334, .423), .018, base)
    for side in (-1, 1):
        box("Fillet", gilt, (.94*side, -1.052, .19), (1.05, .015, .023), .007, base)
        ball("Leaf", gilt, (.155*side, -1.052, .175), (.132, .022, .061), base, (0, -.45*side, 0))
    box("Diamond", gilt, (0, -1.057, .207), (.13, .024, .13), .011, base, (0, pi/4, 0))
    # A folded ribbon with a swallowtail cut, bent over the rolled spine.
    vertices = []
    for y, z in [(-.86, .153), (-.998, .153), (-1.038, .126), (-1.047, .027),
                 (-1.08, -.081), (-1.10, -.176), (-1.113, -.288)]:
        for a in [-1, 0, 1]:
            vertices.append((.84+.118*a-z*.12, y, z+(.09 if a == 0 and z < -.28 else 0)))
    faces = [(i, i+1, i+4, i+3) for i in range(len(vertices)-3) if i % 3 < 2]
    tag = mesh("Red bookmark", red, vertices, faces, top)
    tag.modifiers.new("Ribbon", "SOLIDIFY").thickness = .025
    bevel(tag, .011)

def tail():
    controls = np.array([
        [.91, .41, 1.50], [1.58, .29, 1.32], [1.875, -.12, 1.14], [1.74, -.62, 1.04],
        [1.32, -.88, .989], [.91, -.99, 1.025], [.663, -1.019, 1.188], [.676, -1.01, 1.40],
        [.876, -.972, 1.523], [1.067, -.98, 1.46],
    ])
    path = []
    p = np.vstack((controls[0], controls, controls[-1]))
    for a, b, c, d in zip(p, p[1:], p[2:], p[3:]):
        for t in np.linspace(0, 1, 34, endpoint=False):
            path.append(b + .5*t*(c-a + t*(2*a-5*b+4*c-d + t*(3*b-a-3*c+d))))
    path = np.array(path)
    distance = np.cumsum(np.linalg.norm(np.gradient(path, axis=0), axis=1))
    tangent = np.gradient(path, axis=0)
    tangent /= np.linalg.norm(tangent, axis=1)[:, None]
    radius = .278 - .125*(distance/distance[-1])**3
    # Parallel transport avoids sudden twists as the tail curls toward the face.
    right = np.array([0, 0, 1])
    angle = np.linspace(0, 2*pi, 48, endpoint=False)[:, None]
    vertices, colors = [], []
    for point, axis, r, length in zip(path, tangent, radius, distance):
        up = np.cross(axis, right)
        up /= np.linalg.norm(up)
        right = np.cross(up, axis)
        vertices.append(point + r*(np.cos(angle)*right + np.sin(angle)*up))
        color = stripe if ((distance[-1]-length) % .665) < .237 else ginger
        if distance[-1]-length < .41:
            color = ivory
        colors.append(np.tile(linear(color), (len(angle), 1)))
    rings("Striped tail", fur, np.array(vertices), None, np.array(colors))
    ball("Tail tip", milk, path[-1], (radius[-1],) * 3)


def ear(head, side):
    ear = group("Ear", (.632*side, .19, .448), (0, .35*side, .23*side))
    ear.parent = head
    # Rounded triangular profile with a thick rim and a pink inner pad.
    angle = np.linspace(0, 2*pi, 54, endpoint=False)
    for mat, scale, y, z in [(orange, 1, 0, 0), (blush, .654, -.118, .079)]:
        levels = [(-.07,.51), (.065,.496), (.28,.408), (.57,.252), (.693,.146), (.73,.088), (.744,.025)]
        vertices = np.array([np.stack((scale*r*np.sin(angle), y-scale*.7*r*np.cos(angle),
                                      np.full_like(angle, z+h*scale)), axis=-1) for h, r in levels])
        obj = rings("Ear", mat, vertices, ear)
        sub = obj.modifiers.new("Rounded tip", "SUBSURF")
        sub.levels = sub.render_levels = 2


def cat():
    body = group("Loaf", (.381, .132, 1.432), (0, .11, 0))
    coat("Ginger tabby", (1.544, .991, .958), body, back_paint)
    tail()
    # Scarf peeks out behind the head, tied at one side.
    ball("Knitted scarf", scarf, (-.125, -.14, 1.54), (.695, .99, .9), rot=(0, -.14, -.1))
    ball("Knot", scarf, (.29, -1.055, 1.438), (.194, .17, .194))
    ball("Tie", trim, (.389, -1.026, 1.266), (.127, .086, .259), rot=(-.13, -.45, 0))
    ball("Bell", gilt, (.26, -1.208, 1.415), (.128,)*3)
    head = group("Sleepy head", (-.775, -.509, 1.579), (.105, -.128, -.15))
    rx, ry, rz = 1.046, .863, .884
    coat("Face", (rx, ry, rz), head, face_paint)

    def front(x, z):
        return x, -ry * math.sqrt(1 - (x/rx)**2 - (z/rz)**2), z

    for side in (-1, 1):
        ear(head, side)
        points = [front(side*(.395 + .159*t), .008 + .062*t*t) for t in np.linspace(-1, 1, 9)]
        stroke("Shut eyes", ink, points, .038, head, tips=.65)
        ball("Muzzle", milk, (.123*side, -.831, -.15), (.2, .073, .146), head)
        stroke("Smile", ink, [(0, -.928, -.14), (.047*side, -.931, -.182),
                               (.102*side, -.93, -.19), (.142*side, -.927, -.159)], .0185, head)
        # Thin whiskers curve off the cheeks.
        for i in range(2):
            stroke("Whisker", toes, [front(.568*side, -.222-.093*i),
                (.787*side, -.713, -.19-.154*i), (.988*side, -.645, -.158-.218*i)],
                .018, head, .23)
        x = -.843 + .559*side
        ball("Ankle", milk, (x, -.975, .875), (.286, .34, .24))
        paw = group("Paw", (x, -1.074, .834), (.14, .115*side, .07*side))
        ball("Paw", milk, (0, 0, 0), (.325, .317, .236), paw)
        for toe in (-1, 1):
            points = [(.087*toe, -.304*math.cos(a), .225*math.sin(a))
                      for a in np.linspace(-.64, .17, 6)]
            stroke("Toe", toes, points, .011, paw, .15)
    ball("Pink nose", nose, (0, -.921, -.093), (.092, .055, .066), head)


def light(name, location, energy, size, color):
    bpy.ops.object.light_add(type="AREA", location=location)
    obj = bpy.context.object
    obj.name = name
    obj.data.energy = energy
    obj.data.shape = "DISK"
    obj.data.size = size
    obj.data.color = color
    obj.rotation_euler = (Vector((0, 0, 1.3)) - obj.location).to_track_quat("-Z", "Y").to_euler()


def render(output, samples):
    world = bpy.data.worlds.new("Daylight")
    world.use_nodes = True
    world.node_tree.nodes["Background"].inputs[0].default_value = (.774, .783, .83, 1)
    world.node_tree.nodes["Background"].inputs[1].default_value = .30
    scene.world = world
    light("Sun", (-3.5, -4, 6.8), 503, 4.8, (1, .865, .695))
    light("Softbox", (3.4, -4.4, 3.3), 137, 5, (.837, .921, 1))
    light("Rim", (3.2, 2.8, 5.4), 515, 3.4, (1, .78, .55))
    bpy.ops.object.camera_add()
    camera = scene.camera = bpy.context.object
    camera.data.type = "ORTHO"
    camera.data.ortho_scale = 4.97
    camera.location = (-.025, -11, 3.486)
    camera.rotation_euler = (Vector((-.025, 0, 1.251)) - camera.location).to_track_quat("-Z", "Y").to_euler()
    scene.view_settings.view_transform = "Standard"
    scene.render.engine = "CYCLES"
    scene.render.threads_mode = "FIXED"
    scene.render.threads = 4
    scene.cycles.device = "CPU"
    scene.cycles.samples = samples
    scene.cycles.max_bounces = 4
    scene.cycles.use_denoising = True
    scene.render.film_transparent = True
    scene.render.resolution_x, scene.render.resolution_y = 660, 410
    scene.render.resolution_percentage = 100
    scene.render.image_settings.file_format = "PNG"
    scene.render.image_settings.color_mode = "RGBA"
    with TemporaryDirectory() as folder:
        scene.render.filepath = str(Path(folder) / "sculpture.png")
        bpy.ops.render.render(write_still=True)
        with Image.open(scene.render.filepath) as im:
            im.save(output, quality=96, method=6)
            print("Bounds:", im.getbbox())


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--samples", type=int, default=44)
    parser.add_argument("--output", type=Path, default=OUTPUT)
    args = parser.parse_args()
    books()
    cat()
    render(args.output, args.samples)
