"""Import the 38 vampire knives models (requires numpy/Pillow).

Usage: python scripts/import_vampire_knives.py
Reads models/vampire_knives/vampire_knives.glb (the held fan of knives) and models/vampire_knives/dagger.glb (one
thrown knife) and writes:
  models/vampire_knives.obj/.mtl + textures/item/vampire_knives.png  the held fan, a colour palette texture (the GLB
      has flat material colours only). The palette doubles as the GeckoLib texture of geo/item/vampire_knives.geo.json.
      The fan points +Y, lies in the X-Y plane and the grip is at the origin: VampireKnivesRenderer draws it at the
      GeckoLib "fan" bone, so the bone animations move it.
  models/item/vampire_knives_mesh.json                               the Forge OBJ model of the fan (additional model)
  models/vampire_dagger.obj/.mtl + textures/item/vampire_dagger.png  the thrown knife, tip +Y, centred in the block
  models/item/vampire_dagger.json                                    its item model (projectile)
  META-INF/licenses/vampire_knives.txt                               CC-BY attribution of both sources
"""
import io, json, math, struct
from pathlib import Path
import numpy as np
from PIL import Image

root = Path(__file__).resolve().parents[1]
assets = root / 'src/main/resources/assets/gungang'
source = root / 'models/vampire_knives'


def load(path):
    data = path.read_bytes()
    length = struct.unpack_from('<I', data, 12)[0]
    scene = json.loads(data[20:20 + length])
    blob = data[20 + length + 8:]

    def accessor(index):
        a = scene['accessors'][index]; v = scene['bufferViews'][a['bufferView']]
        dtype = {5126: '<f4', 5125: '<u4', 5123: '<u2', 5121: 'u1'}[a['componentType']]
        width = {'VEC2': 2, 'VEC3': 3, 'VEC4': 4, 'SCALAR': 1}[a['type']]
        size = np.dtype(dtype).itemsize
        return np.ndarray((a['count'], width), dtype=dtype, buffer=blob,
                          offset=v.get('byteOffset', 0) + a.get('byteOffset', 0),
                          strides=(v.get('byteStride', size * width), size)).astype(float)

    def local(node):
        if 'matrix' in node: return np.array(node['matrix'], dtype=float).reshape((4, 4)).T
        m = np.eye(4)
        if 'rotation' in node:
            x, y, z, w = node['rotation']
            m[:3, :3] = [[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                         [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                         [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]]
        m[:3, :3] = m[:3, :3] @ np.diag(node.get('scale', [1, 1, 1]))
        m[:3, 3] = node.get('translation', [0, 0, 0])
        return m

    parts = []

    def walk(index, parent):
        node = scene['nodes'][index]; m = parent @ local(node)
        if 'mesh' in node:
            for p in scene['meshes'][node['mesh']]['primitives']:
                assert p.get('mode', 4) == 4, 'triangles only'
                pos = accessor(p['attributes']['POSITION']) @ m[:3, :3].T + m[:3, 3]
                normal = accessor(p['attributes']['NORMAL']) @ np.linalg.inv(m[:3, :3])
                normal /= np.maximum(np.linalg.norm(normal, axis=1)[:, None], 1e-9)
                faces = accessor(p['indices']).astype(int).reshape((-1, 3))
                if np.linalg.det(m[:3, :3]) < 0: faces = faces[:, ::-1]
                parts.append([pos, normal, accessor(p['attributes']['TEXCOORD_0']), faces, p.get('material', 0)])
        for child in node.get('children', []): walk(child, m)

    for top in scene['scenes'][scene.get('scene', 0)]['nodes']: walk(top, np.eye(4))
    return scene, blob, parts


def simplify(parts, divisions, by_uv=True, uv_cells=32):
    """Vertex clustering: welds the vertices of each part that share one of `divisions` cells across the longest side
    of all parts (and, with by_uv, one 1/uv_cells texture cell, so texture seams stay apart), dropping the triangles that
    collapse. Projectiles and held items are drawn vertex by vertex on the CPU every frame: detail finer than a cell
    costs frame time and is never seen."""
    points = np.concatenate([p[0] for p in parts])
    cell = (points.max(0) - points.min(0)).max() / divisions
    for part in parts:
        pos, normal, uv, faces = part[0], part[1], part[2], part[3]
        key = np.floor(pos / cell)
        if by_uv: key = np.concatenate([key, np.floor(uv * uv_cells)], 1)
        _, inverse = np.unique(key.astype(np.int64), axis=0, return_inverse=True); inverse = inverse.reshape(-1)
        count = np.bincount(inverse)[:, None]
        mean = lambda values: np.add.at(out := np.zeros((len(count), values.shape[1])), inverse, values) or out / count
        welded = inverse[faces]
        welded = welded[(welded[:, 0] != welded[:, 1]) & (welded[:, 1] != welded[:, 2]) & (welded[:, 0] != welded[:, 2])]
        welded = welded[np.sort(np.unique(np.sort(welded, 1), axis=0, return_index=True)[1])]
        n = mean(normal); n /= np.maximum(np.linalg.norm(n, axis=1)[:, None], 1e-9)
        part[0], part[1], part[2], part[3] = mean(pos), n, mean(uv), welded
    return parts


def write_obj(name, parts, uv_of, material, texture=None):
    lines = [f'mtllib {name}.mtl', f'o {name}', f'usemtl {material}']
    base = 0
    for pos, normal, uv, faces, mat in parts:
        for x, y, z in pos: lines.append(f'v {x:.6f} {y:.6f} {z:.6f}')
        for u, v in uv_of(uv, mat): lines.append(f'vt {u:.6f} {v:.6f}')
        for x, y, z in normal: lines.append(f'vn {x:.6f} {y:.6f} {z:.6f}')
        for a, b, c in faces:
            lines.append('f ' + ' '.join(f'{base + i + 1}/{base + i + 1}/{base + i + 1}' for i in (a, b, c)))
        base += len(pos)
    (assets / f'models/{name}.obj').write_text('\n'.join(lines) + '\n', encoding='utf-8')
    (assets / f'models/{name}.mtl').write_text(f'newmtl {material}\nKd 1 1 1\nd 1\nmap_Kd gungang:item/{texture or name}\n', encoding='utf-8')
    return base


def srgb(linear):
    return tuple(int(round(255 * min(1, max(0, c)) ** (1 / 2.2))) for c in linear[:3])


# --- The held fan -------------------------------------------------------------------------------------------------
scene, _, parts = load(source / 'vampire_knives.glb')
# The source fan runs along the X-Y diagonal (hilts bottom-left, blades up-right): turn it 45° so it points +Y.
turn = np.array([[math.cos(math.pi / 4), -math.sin(math.pi / 4), 0], [math.sin(math.pi / 4), math.cos(math.pi / 4), 0], [0, 0, 1]])
for part in parts: part[0] = part[0] @ turn.T; part[1] = part[1] @ turn.T
points = np.concatenate([p[0] for p in parts])
# Grip: across the hilts (material 3), a third of the way up from the pommel; centred in depth.
hilt = np.concatenate([p[0] for p in parts if p[4] == 3])
grip = np.array([np.median(hilt[:, 0]), hilt[:, 1].min() + .38 * (hilt[:, 1].max() - hilt[:, 1].min()), (points[:, 2].min() + points[:, 2].max()) / 2])
scale = .8 / (points[:, 1].max() - points[:, 1].min())  # the whole fan 0.8 blocks long
for part in parts: part[0] = (part[0] - grip) * scale

# Flat material colours as palette cells (sRGB), the blades a deep crimson and the inlays a glowing red.
colours = []
for material in scene['materials']:
    spec = material.get('extensions', {}).get('KHR_materials_pbrSpecularGlossiness', {})
    base = spec.get('diffuseFactor') or material.get('pbrMetallicRoughness', {}).get('baseColorFactor') or [1, 1, 1, 1]
    emissive = material.get('emissiveFactor', [0, 0, 0])
    colours.append(srgb([b + e for b, e in zip(base, emissive)]))
cells = len(colours)
palette = Image.new('RGBA', (16 * cells, 16))
for i, colour in enumerate(colours):
    cell = Image.new('RGBA', (16, 16), colour + (255,))
    palette.paste(cell, (16 * i, 0))
# The glow parts are neutral: VampireKnivesRenderer tints them with the holder's effect colour (crimson by default),
# the blades a little darker than the inlays.
for i, grey in ((2, 205), (4, 255)):
    if i < cells: palette.paste(Image.new('RGBA', (16, 16), (grey, grey, grey, 255)), (16 * i, 0))
palette.save(assets / 'textures/item/vampire_knives.png')
# The body (steel, hilts) is lit normally; the crimson blades and the red inlays (materials 2 and 4) are a separate
# glow mesh drawn full-bright with an additive halo (VampireKnivesRenderer), like the source's emissive look.
GLOW = {2, 4}
uv = lambda uv, mat: [((mat + .5) / cells, .5)] * len(uv)
vertices = write_obj('vampire_knives', [p for p in parts if p[4] not in GLOW], uv, 'knives')
# The glow mesh is drawn three times a frame (solid and two halos): a finer grid than the dagger, it is held close.
vertices += write_obj('vampire_knives_glow', simplify([p for p in parts if p[4] in GLOW], 64, by_uv=False), uv, 'knives', 'vampire_knives')
display = {k: {'scale': [1, 1, 1]} for k in ['gui', 'ground', 'fixed', 'head', 'firstperson_righthand', 'firstperson_lefthand', 'thirdperson_righthand', 'thirdperson_lefthand']}
for name in ('vampire_knives', 'vampire_knives_glow'):
    (assets / f'models/item/{name}_mesh.json').write_text(json.dumps({
        'loader': 'forge:obj', 'model': f'gungang:models/{name}.obj', 'automatic_culling': False, 'flip_v': True,
        'render_type': 'minecraft:cutout', 'textures': {'particle': 'gungang:item/vampire_knives'}, 'display': display}, indent=2) + '\n', encoding='utf-8')
# Soft radial glow for the light at the heart of the fan (additive sprite).
size = 64
glow = Image.new('RGBA', (size, size))
for y in range(size):
    for x in range(size):
        d = min(1, math.hypot(x - size / 2 + .5, y - size / 2 + .5) / (size / 2))
        a = (1 - d) ** 2.2
        # Additive (eyes) rendering ignores alpha: the colour itself fades to black at the edge.
        glow.putpixel((x, y), (int(255 * a), int((140 + 115 * a * a) * a), int(90 * a * a * a * a), int(255 * a)))
(assets / 'textures/effect').mkdir(parents=True, exist_ok=True)
glow.save(assets / 'textures/effect/vampire_glow.png')
fan = {'vertices': vertices, 'min': np.concatenate([p[0] for p in parts]).min(0).round(3).tolist(),
       'max': np.concatenate([p[0] for p in parts]).max(0).round(3).tolist(), 'colours': colours}

# --- The thrown dagger --------------------------------------------------------------------------------------------
scene, blob, parts = load(source / 'dagger.glb')
points = np.concatenate([p[0] for p in parts])
extent = points.max(0) - points.min(0)
assert int(np.argmax(extent)) == 1, 'the dagger is expected to lie along Y'
centre = (points.max(0) + points.min(0)) / 2
scale = .7 / extent[1]  # 0.7 blocks from pommel to tip
for part in parts: part[0] = (part[0] - centre) * scale + .5
image = scene['images'][scene['textures'][scene['materials'][0]['pbrMetallicRoughness']['baseColorTexture']['index']]['source']]
view = scene['bufferViews'][image['bufferView']]
texture = Image.open(io.BytesIO(blob[view.get('byteOffset', 0):view.get('byteOffset', 0) + view['byteLength']])).convert('RGBA')
if max(texture.size) > 256: texture = texture.resize((256, 256), Image.LANCZOS)
texture.save(assets / 'textures/item/vampire_dagger.png')
# Dozens fly at once (5 a throw, every player), small and spinning fast: about 5% of the source's triangles,
# texture seams kept on a coarse 1/4 grid.
vertices_dagger = write_obj('vampire_dagger', simplify(parts, 16, uv_cells=4), lambda uv, mat: uv.tolist(), 'dagger')
(assets / 'models/item/vampire_dagger.json').write_text(json.dumps({
    'loader': 'forge:obj', 'model': 'gungang:models/vampire_dagger.obj', 'automatic_culling': False, 'flip_v': True,
    'render_type': 'minecraft:cutout', 'textures': {'particle': 'gungang:item/vampire_dagger'},
    'display': {'gui': {'rotation': [0, 0, -45], 'scale': [1.2, 1.2, 1.2]}, 'fixed': {'scale': [1, 1, 1]}, 'ground': {'scale': [.6, .6, .6]}}}, indent=2) + '\n', encoding='utf-8')

licenses = root / 'src/main/resources/META-INF/licenses'
licenses.mkdir(parents=True, exist_ok=True)
(licenses / 'vampire_knives.txt').write_text(
    '38 Vampire Knives models (converted to OBJ, recoloured palette, scaled and re-centred)\n\n'
    '"Terraria - Vampire Knives" by Kuruzeus (https://sketchfab.com/kuruzeus)\n'
    'https://sketchfab.com/3d-models/terraria-vampire-knives-208ef16e0f5c442eb34440a0c62985b2\n'
    'Licensed under CC-BY-4.0 (http://creativecommons.org/licenses/by/4.0/)\n\n'
    '"dagger" by moomlxght (https://sketchfab.com/moomlxght)\n'
    'https://sketchfab.com/3d-models/dagger-7b72eaf0db0f4f9f88b34daf5378c4b3\n'
    'Licensed under CC-BY-4.0 (http://creativecommons.org/licenses/by/4.0/)\n', encoding='utf-8')
print(json.dumps({'fan': fan, 'dagger': {'vertices': vertices_dagger, 'texture': texture.size}}, indent=1))
