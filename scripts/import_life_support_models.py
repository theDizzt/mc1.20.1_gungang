"""Import the life support models (requires numpy/Pillow).

Usage: python scripts/import_life_support_models.py
Reads models/life_support/heart_in_glass.glb (92 life support) and models/life_support/crystal_golem_heart.glb
(83 life support Mk. II) and writes for each, as <item> = life_support / life_support_mk2:
  models/<item>.obj/.mtl                 the mesh, centred in the block and SIZE blocks across its longest side, one OBJ
                                         material per GLB material
  textures/item/<item>_<n>.png           each material's base colour texture, at most MAX_TEXTURE pixels a side
  models/item/<item>.json                the Forge OBJ item model with its display transforms
  META-INF/licenses/life_support.txt     CC-BY attribution of both sources
"""
import io, json, struct
from pathlib import Path
import numpy as np
from PIL import Image

root = Path(__file__).resolve().parents[1]
assets = root / 'src/main/resources/assets/gungang'
source = root / 'models/life_support'
SIZE = .78
MAX_TEXTURE = 256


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

    def image(index):
        view = scene['bufferViews'][scene['images'][scene['textures'][index]['source']]['bufferView']]
        start = view.get('byteOffset', 0)
        return Image.open(io.BytesIO(blob[start:start + view['byteLength']])).convert('RGBA')

    return scene, parts, image


def convert(glb, item, display, order=None):
    scene, parts, image = load(source / glb)
    # Opaque materials first: in the translucent item buffer a glass shell drawn first would hide what is inside.
    if order: parts.sort(key=lambda p: order.index(p[4]))
    points = np.concatenate([p[0] for p in parts])
    low, high = points.min(0), points.max(0)
    scale = SIZE / (high - low).max()
    for part in parts: part[0] = (part[0] - (low + high) / 2) * scale + .5

    translucent = False
    materials = {}
    for index in sorted({p[4] for p in parts}):
        material = scene['materials'][index]
        texture = image(material['pbrMetallicRoughness']['baseColorTexture']['index'])
        factor = material['pbrMetallicRoughness'].get('baseColorFactor')
        if factor: texture = Image.fromarray((np.asarray(texture, float) * np.array(factor)).clip(0, 255).astype('uint8'))
        if max(texture.size) > MAX_TEXTURE: texture.thumbnail((MAX_TEXTURE, MAX_TEXTURE), Image.LANCZOS)
        if material.get('alphaMode') == 'BLEND': translucent = True
        name = f'{item}_{len(materials)}'
        texture.save(assets / f'textures/item/{name}.png')
        materials[index] = name

    lines = [f'mtllib {item}.mtl', f'o {item}']
    base = 0
    for pos, normal, uv, faces, mat in parts:
        lines.append(f'usemtl {materials[mat]}')
        for x, y, z in pos: lines.append(f'v {x:.5f} {y:.5f} {z:.5f}')
        for u, v in uv: lines.append(f'vt {u:.5f} {v:.5f}')
        for x, y, z in normal: lines.append(f'vn {x:.4f} {y:.4f} {z:.4f}')
        for a, b, c in faces:
            lines.append('f ' + ' '.join(f'{base + i + 1}/{base + i + 1}/{base + i + 1}' for i in (a, b, c)))
        base += len(pos)
    (assets / f'models/{item}.obj').write_text('\n'.join(lines) + '\n', encoding='utf-8')
    (assets / f'models/{item}.mtl').write_text(''.join(f'newmtl {n}\nKd 1 1 1\nd 1\nmap_Kd gungang:item/{n}\n' for n in materials.values()), encoding='utf-8')
    first = next(iter(materials.values()))
    (assets / f'models/item/{item}.json').write_text(json.dumps({
        'loader': 'forge:obj', 'model': f'gungang:models/{item}.obj', 'automatic_culling': False, 'flip_v': True,
        'render_type': 'minecraft:translucent' if translucent else 'minecraft:cutout',
        'textures': {'particle': f'gungang:item/{first}'}, 'display': display}, indent=2) + '\n', encoding='utf-8')
    return {'triangles': int(sum(len(p[3]) for p in parts)), 'vertices': base, 'materials': list(materials.values()), 'translucent': translucent}


# Held in the off hand: small in first person, low in the fist in third person, turned to show its face.
DISPLAY = {
    'gui': {'rotation': [20, -30, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [.5, .5, .5]},
    'fixed': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]},
    'head': {'rotation': [0, 180, 0], 'translation': [0, 13, 7], 'scale': [1, 1, 1]},
    'thirdperson_righthand': {'rotation': [0, -30, 0], 'translation': [0, 2.5, 1.5], 'scale': [.45, .45, .45]},
    'thirdperson_lefthand': {'rotation': [0, 30, 0], 'translation': [0, 2.5, 1.5], 'scale': [.45, .45, .45]},
    'firstperson_righthand': {'rotation': [0, -25, 0], 'translation': [0, 5.5, -1], 'scale': [.42, .42, .42]},
    'firstperson_lefthand': {'rotation': [0, 25, 0], 'translation': [0, 5.5, -1], 'scale': [.42, .42, .42]},
}
report = {
    # The glass is a flat slab: turned to face the camera in first person.
    'life_support': convert('heart_in_glass.glb', 'life_support', {**DISPLAY,
        'firstperson_righthand': {**DISPLAY['firstperson_righthand'], 'rotation': [0, 25, 0]},
        'firstperson_lefthand': {**DISPLAY['firstperson_lefthand'], 'rotation': [0, -25, 0]}}, order=[1, 0]),
    'life_support_mk2': convert('crystal_golem_heart.glb', 'life_support_mk2', DISPLAY),
}
(root / 'src/main/resources/META-INF/licenses').mkdir(parents=True, exist_ok=True)
(root / 'src/main/resources/META-INF/licenses/life_support.txt').write_text(
    'Life support item models, converted from glTF and resized for Minecraft. Both are licensed CC-BY-4.0\n'
    '(http://creativecommons.org/licenses/by/4.0/).\n\n'
    '92 Life Support: "Heart in glass" by lukinu (https://sketchfab.com/lukinu)\n'
    'https://sketchfab.com/3d-models/heart-in-glass-1dacc91d294141658633cce0a79ecd97\n\n'
    '83 Life Support Mk. II: "Crystal Golem Heart" by Artsem Kalitsenya (https://sketchfab.com/DonKalishman)\n'
    'https://sketchfab.com/3d-models/crystal-golem-heart-53d0e4d69acc413e99d27680cddd11ac\n', encoding='utf-8')
print(json.dumps(report, indent=1))
