"""Original pocket garden sculptures for Vela. Run with Python 3.11 and bpy 4.3."""
from pathlib import Path
import math as m
import sys
import bpy
from mathutils import Vector

OUT = Path(__file__).resolve().parents[2] / 'app/src/main/res/drawable-nodpi'
sin, cos, pi, tau = m.sin, m.cos, m.pi, m.tau
materials = {}
leaves = ['84B83F', '439447', '247458', '72BD56', 'B8D846', '398153']
cream, coffee, marigold = 'FFF4C9', '452923', 'FFAB18'


def mat(hex_color, gloss=0.43, metal=0.0, glow=0.0):
    key = (hex_color, gloss, metal, glow)
    if key in materials:
        return materials[key]
    color = [(int(hex_color[i:i+2], 16)/255.) ** 2.2 for i in (0, 2, 4)] + [1.]
    material = bpy.data.materials.new(hex_color)
    material.use_nodes = True
    shader = material.node_tree.nodes.get("Principled BSDF")
    shader.inputs['Base Color'].default_value = color
    shader.inputs['Metallic'].default_value = metal
    shader.inputs['Roughness'].default_value = gloss
    if glow > 0:
        shader.inputs['Emission Color'].default_value = color
        shader.inputs['Emission Strength'].default_value = glow
    materials[key] = material
    return material


def finish(obj, color):
    obj.data.materials.append(mat(color) if isinstance(color, str) else color)
    for p in obj.data.polygons:
        p.use_smooth = True
    return obj


def ball(pos, scale, color, tilt=0., around=0.):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=40, ring_count=24, location=pos)
    o = bpy.context.object
    o.scale = (scale,)*3 if isinstance(scale, (int, float)) else scale
    o.rotation_euler = (0, tilt, around)
    return finish(o, color)


def mesh(verts, faces, color):
    geom = bpy.data.meshes.new("shape")
    geom.from_pydata(verts, [], faces)
    o = bpy.data.objects.new("piece", geom)
    bpy.context.collection.objects.link(o)
    return finish(o, color)


def lathe(pos, profile, color, lean=0.):
    n = 64
    rings = [(max(r, .0001) * cos(tau*i/n), max(r,.0001)*sin(tau*i/n), z)
             for r,z in profile for i in range(n)]
    faces = [(a*n+i, a*n+(i+1)%n, (a+1)*n+(i+1)%n, (a+1)*n+i)
             for a in range(len(profile)-1) for i in range(n)]
    o = mesh(rings, faces, color)
    o.location = pos
    o.rotation_euler.y = lean
    return o


def stem(points, radius, color):
    data = bpy.data.curves.new("stroke", 'CURVE')
    data.dimensions = '3D'
    data.resolution_u = 18
    data.bevel_depth = radius
    data.bevel_resolution = 4
    data.use_fill_caps = True
    curve = data.splines.new('BEZIER')
    curve.bezier_points.add(len(points)-1)
    for p, v in zip(curve.bezier_points, points):
        p.co = v
        p.handle_left_type = p.handle_right_type = 'AUTO'
    obj = bpy.data.objects.new("stroke", data)
    bpy.context.collection.objects.link(obj)
    obj.data.materials.append(mat(color) if isinstance(color, str) else color)
    return obj


def leaf(start, end, width, color, vein=True, bend=.06):
    start, end = Vector(start), Vector(end)
    axis = end-start
    x = Vector((axis.z,0,-axis.x)).normalized()
    normal = x.cross(axis).normalized()
    def center(t):
        return start + axis*t + normal*(bend*sin(pi*t))
    def radius(t):
        return max(.0005,sin(t*pi)**.64) * width * (1.10 - .26*t)
    n, count = 28, 32
    verts = []
    for j in range(n+1):
        t = j/n
        for i in range(count):
            a = tau*i/count
            verts.append(center(t) + (x*cos(a) + normal*(.46*sin(a) - .18*cos(a)**2))*radius(t))
    faces = [(j*count+i, (j+1)*count+i, (j+1)*count+(i+1)%count, j*count+(i+1)%count)
             for j in range(n) for i in range(count)]
    mesh(verts,faces,color)
    if vein:
        stem([center(t) + normal*(.45*radius(t)) for t in (.09,.24,.43,.61,.79)],
             width*.038, 'C1DB69')


def daisy(pos, size, tint='FFFAE4'):
    x,y,z = pos
    for i in range(6):
        a = i*tau/6 + .14
        ball((x + size*.56*sin(a), y, z + size*.56*cos(a)), (size*.29, size*.23, size*.50), tint, a)
    ball((x,y-size*.19,z), (size*.4,size*.28,size*.4), marigold)


def sprout():
    lathe((0,0,0), [(0,0),(.33,0),(.412,.014),(.47,.055),(.526,.16),(.59,.51),
          (.582,.58),(.52,.60),(.472,.50),(0,.48)], 'DF6736')
    lathe((0,0,0),[(.4,.5),(.569,.475),(.615,.49),(.646,.535),(.65,.62),(.627,.67),
          (.59,.69),(.51,.69),(.48,.67),(.47,.6),(.4,.5)],'FA9254')
    ball((0,0,.62),(.52,.52,.085),'713D25')
    for r in (-1,1):
        ball((r*.22,-.514,.333),(.058,.040,.070), mat('3A251D',.22))
        ball((r*.22-.013,-.549,.36),.014,cream)
        ball((r*.35,-.42,.253),(.079,.025,.046),'FFAF8A', around=r*.62)
    stem([(-.083,-.537,.285), (0,-.54,.239), (.083,-.537,.285)],.022,coffee)
    for r in (-1,1):
        ball((r*.083,-.537,.285),.022,coffee)
    stem([(0,0,.59),(-.03,0,1.03),(.04,.02,1.43)],.055,'4B9039')
    leaf((-.03,0,.83),(-.82,.04,1.59),.298,'57AD48',bend=.105)
    leaf((.0,.07,.97),(.76,.06,1.77),.313,'98C935',bend=.12)
    leaf((-.03,-.015,.86),(.74,-.24,1.055),.206,'258456')
    leaf((0,-.03,.77),(-.59,-.32,.912),.172,'85BC3C')
    stem([(-.02,.14,.93),(-.24,.16,1.49),(-.16,.14,1.67)],.03,'44823B')
    daisy((-.16,.115,1.775),.203)


def shroom(pos, h, tilt, hue):
    base = Vector(pos)
    def pt(x, y, z):
        return base + Vector((x*cos(tilt)+z*sin(tilt),y,z*cos(tilt)-x*sin(tilt)))*h
    def layer(profile, tint):
        lathe(pos, [(r*h,z*h) for r,z in profile], tint, tilt)
    layer([(0,.015),(.135,0),(.18,.04),(.198,.108),(.183,.29),(.119,.54),(.07,.64),(0,.64)],'FFF0B5')
    layer([(0,.50),(.24,.477),(.348,.474),(.39,.498),(.415,.546),(0,.61)],'FFD690')
    layer([(0,.57),(.37,.50),(.41,.508),(.436,.545),(.431,.594),(.393,.675),(.325,.787),(.25,.891),(.168,.955),(.086,.987),(0,1)],hue)
    for x,y,z,r in [(-.08,-.186,.93,.073),(.168,-.267,.79,.071),(-.258,-.236,.739,.084),
                    (.33,-.006,.773,.04),(-.018,-.391,.659,.049),(.357,-.203,.616,.052),(-.358,.02,.719,.046)]:
        ball(pt(x,y,z),h*r,'FFF4D9')


def mushrooms():
    ball((0,.04,.035),(.84,.30,.16),'6F9B35')
    for i,(x, y, z, spread) in enumerate([(-.80,.13,.799,-.2),(-.36,.2,1.13,-.35),(.46,.24,1.16,.3),(.88,.17,.81,.21),
                        (-.99,-.07,.47,-.45),(.96,-.03,.36,.47),(.19,.2,1.31,.1)]):
        leaf((spread,.1,0),(x,y,z),.161,leaves[(i+1)%6])
    shroom((-.12,-.11,.01),1.165,.11,'DE4421')
    shroom((-.444,-.42,.02),.74,-.22,'FF8B1D')
    for i,(x,z) in enumerate([(-.84,.276),(-.394,.187),(.494,.42),(.81,.245),(.1,.29)]):
        leaf((x*.46,-.38,0),(x,-.51,z),.104,leaves[i%6])
    daisy((.421,-.45,.39),.17)
    daisy((.669,-.42,.188),.108)
    daisy((-.21,-.62,.165),.086,'FFBE47')


def fir(x,y,z,h,tone):
    pos = (x,y,z)
    lathe(pos,[(0,0),(.054*h,0),(.049*h,.455*h),(0,.47*h)],'855135')
    for i, (r,b,tip) in enumerate([(.262,.145,.638),(.214,.39,.795),(.159,.612,1.)]):
        profile = [(0,b),(.72*r,b-.015),(.907*r,b-.002),(.99*r,b+.021),
                   (r,b+.048),(.963*r,b+.082),(.86*r,b+.116),(.39*r,tip-.06),
                   (.26*r,tip-.024),(.15*r,tip-.006),(0,tip)]
        lathe(pos,[(a*h,c*h) for a,c in profile],tone[i])


def trees():
    fir(-.57,.22,.052,1.265,['449058','63AA52','91C849'])
    fir(.295,.244,.049,1.95,['1B624D','1F795A','36955B'])
    fir(-.104,-.11,.02,1.136,['398243','58A348','97C452'])
    fir(.774,-.075,-.012,.889,['478347','78AC42','B3D345'])
    for i, (x,y,z,r) in enumerate([(-.838,-.01,.12,.184),(-.61,-.18,.14,.212),(-.42,-.16,.071,.12),
                                 (.307,-.238,.10,.212),(.58,-.20,.11,.22),(.9,-.16,.075,.16)]):
        ball((x,y,z),(r,r,.84*r),leaves[(i+1)%5])


def branch():
    stem([(0,0,1.18),(.363,.02,.689),(.975,.03,.378),(1.564,.03,.285)],.038,'799233')
    for i,(x,y,z,tx,tz,r) in enumerate([
        (.034,.1,1.05,.646,1.306,.194),(.49,.04,.64,.974,1.122,.206),
        (.929,.09,.423,1.428,.763,.175),(.056,-.011,1.026,.133,.246,.244),
        (.49,-.03,.629,.534,.026,.196),(.876,-.044,.431,1.112,.002,.164),
        (1.4,-.045,.284,1.959,.386,.144)]):
        leaf((x,y,z),(tx,y-.039,tz),r,leaves[(i+1)%6])
    daisy((.34,-.249,.799),.203)
    ball((1.284,-.153,.283),.082,marigold)
    ball((1.446,-.177,.148),.061,'FFC83E')


def lamp():
    brass = mat('E4A74C',.33,.45)
    jade = mat('25816D',.27,.15)
    dark = mat('144C49',.34,.24)
    lathe((0,0,0),[(0,0),(.67,0),(.714,.035),(.71,.182),(.606,.279),(.524,.385),(0,.39)],jade)
    lathe((0,0,0),[(.135,.34),(.494,.347),(.622,.416),(.637,.47),(.594,.53),(0,.55)],brass)
    lathe((0,0,0),[(0,.456),(.529,.478),(.567,.549),(.559,.731),(.422,1.363),(0,1.41)],mat('FFD172',.19,0,.70))
    for s in (-1,1):
        stem([(s*.532,0,.224),(s*.73,0,.523),(s*.738,0,1.195),(s*.516,0,1.478)],.069,dark)
        stem([(s*.36,-.465,.465),(s*.283,-.39,.967),(s*.238,-.367,1.402)],.029,brass)
    stem([(-.628,.044,1.397),(-.63,.07,1.97),(0,.092,2.452),(.63,.07,1.97),(.628,.044,1.397)],.051,brass)
    lathe((0,0,0),[(0,1.314),(.62,1.314),(.698,1.37),(.677,1.446),(.439,1.613),(.33,1.68),(.317,1.86),(.39,1.911),(.41,1.958),(.364,2.009),(0,2.013)],jade)
    lathe((0,0,0),[(0,1.78),(.33,1.78),(.34,1.8),(.333,1.851),(0,1.851)],brass)
    ball((0,-.691,.142),(.117,.075,.095),brass)
    ball((-.125,-.527,.73),(.067,.022,.15),mat('FFF9D5',.4,0,1.),.085)


def clock():
    copper = mat('DF7542',.38,.16)
    green = mat('1C7355',.36,.08)
    gold = mat('FFB839',.34,.29)
    for s in (-1,1):
        ball((s*.464,.06,-.702),(.104,.112,.205),green,-s*.37)
        ball((s*.595,.023,.724),(.368,.291,.202),copper,s*.59)
        ball((s*.711,.023,.907),.072,gold)
    ball((0,.01,0),(.847,.267,.849),green)
    ball((0,-.168,0),(.778,.197,.775),gold)
    ball((0,-.232,0),(.707,.16,.706),'FFF3C9')
    for i in range(12):
        a= i*pi/6
        ball((.584*cos(a),-.324,.584*sin(a)),.046 if i%3==0 else .029, coffee)
    for x,z in [(-.256,.241),(.335,.228)]:
        stem([(0,-.407,0),(x,-.397,z)],.047,coffee)
        ball((x,-.397,z),.047,coffee)
    ball((0,-.442,0),.085,copper)
    ball((0,0,.878),(.114,.086,.076),gold)


def render(name, fn, pixels, angle=11, yaw=0):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    materials.clear()
    scene = bpy.context.scene
    scene.render.engine = 'CYCLES'
    scene.render.threads_mode = 'FIXED'
    scene.render.threads = 4
    scene.cycles.samples = 24
    scene.cycles.max_bounces = 4
    scene.cycles.use_denoising = True
    scene.view_settings.view_transform = 'Standard'
    scene.view_settings.exposure = -.72
    scene.render.film_transparent = True
    scene.render.resolution_x, scene.render.resolution_y = pixels
    scene.render.resolution_percentage = 100
    scene.render.image_settings.file_format = 'WEBP'
    scene.render.image_settings.color_mode = 'RGBA'
    scene.render.image_settings.quality = 96
    scene.render.filepath = str(OUT / ('studio_'+name+'.webp'))
    world = bpy.data.worlds.new('Ambient')
    world.color=(.63,.68,.75)
    scene.world=world
    fn()
    geometry = [o for o in scene.objects if o.type in ('MESH','CURVE')]
    bpy.context.view_layer.update()
    pitch, yaw = m.radians(angle),m.radians(yaw)
    view = Vector((sin(yaw)*cos(pitch),-cos(yaw)*cos(pitch),sin(pitch)))
    rot = (-view).to_track_quat('-Z', 'Y')
    bpy.ops.object.camera_add()
    camera = scene.camera = bpy.context.object
    camera.data.type = 'ORTHO'
    camera.rotation_euler = rot.to_euler()
    pts = []
    depsgraph = bpy.context.evaluated_depsgraph_get()
    for obj in geometry:
        evaluated = obj.evaluated_get(depsgraph)
        shaped = evaluated.to_mesh()
        pts.extend(rot.inverted() @ (obj.matrix_world @ v.co) for v in shaped.vertices)
        evaluated.to_mesh_clear()
    limit = [(min(p[i] for p in pts),max(p[i] for p in pts)) for i in range(3)]
    mid = rot @ Vector([(a+b)/2 for a,b in limit])
    camera.location = mid + view*9
    camera.data.ortho_scale = max((b-a) * max(pixels)/dimension for (a,b),dimension in zip(limit,pixels)) * 1.045
    for xyz,energy,radius,tone in [((-3.6,-4,5.43),575,4.3,(1,.895,.73)),
                                   ((2.95,1.5,3.09),415,3.4,(1,.89,.65)),
                                   ((2.8,-2.83,1.37),65,3.0,(.76,.9,1))]:
        bpy.ops.object.light_add(type='AREA', location=mid+Vector(xyz))
        light=bpy.context.object
        light.data.energy=energy
        light.data.shape='DISK'
        light.data.size=radius
        light.data.color=tone
        light.rotation_euler=(-Vector(xyz)).to_track_quat('-Z','Y').to_euler()
    bpy.ops.render.render(write_still=True)


if __name__ == '__main__':
    for params in [('sprout',sprout,(224,256),9), ('mushrooms',mushrooms,(312,220),9),
                   ('trees',trees,(375,352),7), ('branch',branch,(336,248),3),
                   ('lamp',lamp,(176,256),9,-12), ('clock',clock,(208,208),7,11)]:
        if len(sys.argv) == 1 or params[0] in sys.argv[1:]:
            render(*params)
