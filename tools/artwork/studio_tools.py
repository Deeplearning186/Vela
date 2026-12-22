"""Render Vela's six miniature editor tools. Requires bpy 4.3, NumPy < 2 and Pillow.

Run with Python 3.11. By default this writes the six transparent WebP app resources.
Use --out PATH to render previews elsewhere, or give one or more tool names to
render only those. XY is the face of each model, with depth along Z.
"""

import argparse
import tempfile
from functools import lru_cache
from math import cos, pi, radians, sin, tau
from pathlib import Path

import bpy
from mathutils import Matrix, Vector
from PIL import Image

OUTPUT = Path(__file__).resolve().parents[2] / 'app/src/main/res/drawable-nodpi'
GOLD, HONEY, CREAM = 'FFB328', 'FFCD43', 'FFF3D4'
PINE, TEAL, MINT = '185441', '299A7B', '79CA99'
TERRA, PEACH = 'E5572A', 'FF8450'
CEDAR, MAPLE = 'A54F29', 'E39B52'


@lru_cache(None)
def clay(tone, metallic=0.0):
    mat = bpy.data.materials.new(tone)
    mat.use_nodes = True
    shader = mat.node_tree.nodes.get('Principled BSDF')
    rgb = [(v / 255) ** 2.2 for v in bytes.fromhex(tone)]
    shader.inputs['Base Color'].default_value = (*rgb, 1)
    shader.inputs['Roughness'].default_value = .39 if metallic else .51
    shader.inputs['Metallic'].default_value = metallic
    return mat


def finish(obj, color, edge=0):
    if edge:
        bevel = obj.modifiers.new('Rolled edge', 'BEVEL')
        bevel.width, bevel.segments = edge, 7
        bevel.limit_method, bevel.angle_limit = 'ANGLE', radians(44)
        bevel.use_clamp_overlap = False
        bevel.harden_normals = True
        obj.modifiers.new('Plane normals', 'WEIGHTED_NORMAL')
    else:
        for face in obj.data.polygons:
            face.use_smooth = True
    obj.data.materials.append(clay(color) if isinstance(color, str) else color)
    return obj


def oval(point, axes, color, angle=0):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=48, ring_count=24, location=point)
    obj = bpy.context.object
    obj.scale, obj.rotation_euler.z = axes, angle
    return finish(obj, color)


def rod(a, b, radius, color, end_radius=None):
    a, b = Vector(a), Vector(b)
    tip = end_radius or radius
    bpy.ops.mesh.primitive_cone_add(vertices=48, radius1=radius, radius2=tip,
                                    depth=(b - a).length, location=(a + b) / 2)
    obj = bpy.context.object
    obj.rotation_euler = (b - a).to_track_quat('Z', 'Y').to_euler()
    return finish(obj, color, min(.018, (b - a).length / 3, radius / 3, tip / 3))


def capsule(a, b, radius, color):
    rod(a, b, radius, color)
    for point in (a, b):
        oval(point, (radius,) * 3, color)


def disk(x, y, z, r, height, color, edge=.035):
    bpy.ops.mesh.primitive_cylinder_add(vertices=96, radius=r, depth=height, location=(x, y, z))
    return finish(bpy.context.object, color, edge)


def ring(x, y, z, radius, thickness, color, vertical=1, angle=0):
    bpy.ops.mesh.primitive_torus_add(major_radius=radius, minor_radius=thickness,
                                     major_segments=72, minor_segments=24, location=(x, y, z))
    obj = bpy.context.object
    obj.scale.y, obj.rotation_euler.z = vertical, angle
    return finish(obj, color)


def rounded(points, amount, steps=9):
    p = list(map(Vector, points))
    out = []
    for i, b in enumerate(p):
        a, c = b.lerp(p[i-1], amount), b.lerp(p[(i+1) % len(p)], amount)
        for j in range(steps + 1):
            t = j / steps
            out.append(tuple(a.lerp(b, t).lerp(b.lerp(c, t), t)))
    return out


def slab(points, z, depth, color, edge, hole=()):
    """Extrude a counter-clockwise outline and optional corresponding inner loop."""
    n = len(points)
    verts = [(x, y, height) for path in (points, hole) for height in (z-depth, z) for x, y in path]
    faces = []
    for i in range(n):
        j = (i + 1) % n
        faces.append((i, j, j+n, i+n))
        if hole:
            faces.extend([(i+2*n, i+3*n, j+3*n, j+2*n),
                          (i+n, j+n, j+3*n, i+3*n), (i, i+2*n, j+2*n, j)])
    if not hole:
        faces.extend([tuple(reversed(range(n))), tuple(range(n, n*2))])
    mesh = bpy.data.meshes.new('Profile')
    mesh.from_pydata(verts, [], faces)
    mesh.update()
    obj = bpy.data.objects.new('Model', mesh)
    bpy.context.collection.objects.link(obj)
    return finish(obj, color, edge)


def star(x, y, size, z, arms, color, angle):
    points = []
    for i in range(arms*2):
        a = i*pi/arms + pi/2 + angle
        r = size if i % 2 == 0 else size * (.57 if arms == 5 else .355)
        points.append((r*cos(a), r*sin(a)))
    outline = rounded(points, .26)
    ring_size = len(outline)
    verts, faces = [(x, y, z)], []
    for h in range(1, 20):
        lat = h * pi / 20
        scale = sin(lat) ** .41
        for i, (a, b) in enumerate(outline):
            j = len(verts)
            verts.append((x + a*scale, y + b*scale, z + size*(cos(lat)-1)*.217))
            nxt = j+1 if i < ring_size-1 else j+1-ring_size
            if h == 1:
                faces.append((0, j, nxt))
            else:
                faces.append((j-ring_size, j, nxt, nxt-ring_size))
    faces.append(tuple(reversed(range(len(verts)-ring_size, len(verts)))))
    mesh = bpy.data.meshes.new('Star')
    mesh.from_pydata(verts, [], faces)
    obj = bpy.data.objects.new('Star', mesh)
    bpy.context.collection.objects.link(obj)
    finish(obj, color)


def effects():
    def shaft(d):
        return (d, d*1.08, 0)
    rod(shaft(-.76), shaft(.28), .103, TEAL, .075)
    oval(shaft(-.76), (.106, .106, .106), GOLD)
    for d in (-.67, -.38, .09, .17):
        rod(shaft(d-.025), shaft(d+.025), .115, GOLD)
    star(.35, .38, .695, .11, 5, 'F59211', -.11)
    star(.35, .39, .64, .222, 5, HONEY, -.11)
    star(-.555, .443, .322, .09, 4, GOLD, .07)
    star(.655, -.512, .326, .035, 4, GOLD, -.12)
    return -4


def trim():
    for s in (1, -1):
        z = s*.052
        a = s*radians(26)
        blade = [(-.13, -.37), (.13, -.37), (.115, .74), (.067, 1.015),
                 (-.051, 1.015), (-.123, .635)]
        path = [(x*cos(a)-y*sin(a), x*sin(a)+y*cos(a)) for x, y in rounded(blade, .33)]
        slab(path, z+.05, .10, clay('D0DFE2' if s > 0 else 'A4BAC0', .32), .03)
        capsule((s*.117, -.23, z), (s*.20, -.392, z), .128, TERRA)
        ring(s*.363, -.597, z, .236, .111, PEACH if s == 1 else TERRA, 1.21, a)
    disk(0, 0, .11, .164, .118, CEDAR)
    oval((0, 0, .165), (.127, .127, .079), clay(GOLD, .23))
    return -18


def frame():
    def rect(w, h):
        return rounded([(-w, -h), (w, -h), (w, h), (-w, h)], .145)
    slab(rect(1, .828), .035, .265, CEDAR, .063, rect(.765, .593))
    slab(rect(.99, .82), .115, .165, MAPLE, .053, rect(.81, .64))
    slab(rect(.817, .644), .068, .07, GOLD, .022, rect(.758, .59))
    slab(rect(.831, .672), -.105, .08, '89D2DC', .022)
    disk(.37, .253, -.035, .212, .083, HONEY, .036)
    hills = [[(-.81, -.65), (.81, -.65), (.81, -.32), (.4, .02), (.21, -.13),
              (-.237, .365), (-.81, -.18)],
             [(-.81, -.65), (.81, -.65), (.81, -.03), (.61, .061), (.08, -.265),
              (-.25, -.452), (-.81, -.55)]]
    for i, hill in enumerate(hills):
        slab(rounded(hill, .145), -.023+i*.061, .072, ('74AF51', '237257')[i], .023)
    return 6


def speed():
    disk(0, 0, -.05, .93, .48, PINE, .14)
    disk(0, 0, .16, .848, .23, '163F3B', .074)
    ring(0, 0, .219, .823, .111, TEAL)
    ring(0, 0, .257, .725, .031, MINT)
    for i in range(9):
        a = radians(218 - i*32)
        def tick(d):
            return (d*cos(a), d*sin(a), .298)
        capsule(tick(.467 if i % 2 == 0 else .531), tick(.587), .048, CREAM if i < 7 else PEACH)
    a = radians(39)
    needle = [(x*cos(a)-y*sin(a), x*sin(a)+y*cos(a))
              for x, y in rounded([(-.26, -.11), (.678, -.027), (.678, .027), (-.26, .11)], .21)]
    slab(needle, .445, .09, 'FF6435', .022)
    disk(0, 0, .465, .149, .142, CEDAR, .035)
    oval((0, 0, .517), (.134, .134, .068), HONEY)
    return 4


def looks():
    path = rounded([(1, .068), (.9, .5), (.55, .793), (-.03, .887), (-.54, .784), (-.93, .438),
                    (-1.015, -.135), (-.756, -.66), (-.35, -.863), (.15, -.867),
                    (.4, -.75), (.41, -.52), (.24, -.322), (.368, -.129),
                    (.683, -.208), (.896, -.166)], .43)
    palette = slab(path, .093, .28, 'E7A250', .038)
    # Subtract a real thumb hole before rounding its edge.
    bpy.ops.mesh.primitive_cylinder_add(vertices=48, radius=.144, depth=1, location=(-.104, -.403, 0))
    thumb = bpy.context.object
    cut = palette.modifiers.new('Thumb hole', 'BOOLEAN')
    cut.object = thumb
    palette.modifiers.move(2, 0)
    palette.modifiers[0].solver = 'EXACT'
    thumb.hide_render = True
    for x, y, color in [(-.601, -.31, 'F35433'), (-.61, .249, 'FFCA29'),
                         (-.163, .533, '71BD43'), (.389, .469, '279CB1'), (.665, .119, 'A568B3')]:
        oval((x, y, .102), (.195, .187, .127), color)
    return -10


def dim():
    x, y = -.181, .186
    for i in range(8):
        a = i*tau/8 + .055
        def point(d):
            return (x+d*cos(a), y+d*sin(a), 0)
        capsule(point(.642), point(.799), .086, GOLD)
    oval((x, y, 0), (.571, .571, .314), 'FFBF13')
    cloud = 'FFF9E6'
    capsule((-.31, -.429, .379), (.705, -.429, .379), .288, cloud)
    for x, y, r in [(.127, -.207, .456), (.557, -.307, .33)]:
        oval((x, y, .315), (r, r, .81*r), cloud)
    return -3


TOOLS = (effects, trim, frame, speed, looks, dim)


def render(tool, path, samples):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    clay.cache_clear()
    scene = bpy.context.scene
    scene.render.engine = 'CYCLES'
    scene.render.threads_mode = 'FIXED'
    scene.render.threads = 4
    scene.cycles.samples = samples
    scene.cycles.max_bounces = 4
    scene.cycles.use_denoising = True
    scene.render.film_transparent = True
    scene.render.resolution_x = scene.render.resolution_y = 352
    scene.render.resolution_percentage = 100
    scene.render.image_settings.file_format = 'PNG'
    scene.render.image_settings.color_mode = 'RGBA'
    scene.view_settings.view_transform = 'Standard'
    scene.view_settings.exposure = -1
    scene.world = bpy.data.worlds.new('Skylight')
    scene.world.color = (.36, .39, .42)
    turn = Matrix.Rotation(radians(tool()), 4, 'Z')
    bpy.context.view_layer.update()
    for obj in scene.objects:
        obj.matrix_world = turn @ obj.matrix_world
    bpy.ops.object.camera_add(location=(2.1, 2.85, 13))
    cam = scene.camera = bpy.context.object
    normal = cam.location.normalized()
    right = Vector((0, 1, 0)).cross(normal).normalized()
    cam.rotation_euler = Matrix([right, normal.cross(right), normal]).transposed().to_euler()
    cam.data.type, cam.data.ortho_scale = 'ORTHO', 2.78
    for point, power, size, rgb in [
        ((-3.65, 4.83, 5.27), 860, 4.35, (1, .897, .74)),
        ((3.9, -.66, 4.96), 245, 4, (.82, .944, 1)),
        ((3.52, 4.68, -2.43), 815, 3.5, (1, .83, .62)),
    ]:
        bpy.ops.object.light_add(type='AREA', location=point)
        light = bpy.context.object
        light.rotation_euler = light.location.to_track_quat('Z', 'Y').to_euler()
        light.data.energy, light.data.size, light.data.color = power, size, rgb
    with tempfile.TemporaryDirectory() as work:
        scene.render.filepath = str(Path(work) / 'render.png')
        bpy.ops.render.render(write_still=True)
        with Image.open(scene.render.filepath) as raw:
            art = raw.crop(raw.getbbox())
            art.thumbnail((178, 178), Image.Resampling.LANCZOS)
            output = Image.new('RGBA', (192, 192))
            output.paste(art, ((192-art.width)//2, (192-art.height)//2))
            output.save(path, quality=96, method=6)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--out', type=Path, default=OUTPUT)
    parser.add_argument('--samples', type=int, default=24)
    parser.add_argument('tools', nargs='*')
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    for model in TOOLS:
        if not args.tools or model.__name__ in args.tools:
            render(model, args.out / f'studio_tool_{model.__name__}.webp', args.samples)
