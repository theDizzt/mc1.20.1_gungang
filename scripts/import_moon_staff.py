"""Import the 41 moon staff model (requires numpy/Pillow).

Usage: python scripts/import_moon_staff.py
Reads models/moon_staff/crescent_moon_staff.glb ("Crescent Moon Staff" by magiccc, CC-BY-4.0) and writes:
  models/moon_staff.obj/.mtl               the staff upright in the item block (the transform the model always had), plus
                                           a glow shell: the triangles carrying the white runes again, a hair outside
                                           the surface, in an emissive material (Ka 1 1 1: Forge bakes full light)
  textures/item/moon_staff_0.png           base colour, 512 px, with the source's ambient occlusion and metal baked in
                                           (Minecraft draws neither), the dull brown lifted; 256 colours (palette PNG:
                                           half the bytes, no visible change)
  textures/item/moon_staff_glow.png        the runes alone, white-hot core with a pale moonlight edge (cutout alpha)
  models/item/moon_staff.json              keeps its display transforms; sets emissive_ambient
"""
import io, json, struct
from pathlib import Path
import numpy as np
from PIL import Image, ImageFilter

root = Path(__file__).resolve().parents[1]
assets = root / 'src/main/resources/assets/gungang'
SIZE = 512
# Source mesh units -> item block, as the staff has always been placed: [x y z 1] @ TRANSFORM.
TRANSFORM = np.array([[0.23424, -1e-05, 0.0], [-1e-05, 0.0, -0.2342], [0.0, 0.23425, 0.0], [0.50554, -0.07601, 0.5]])
# Glow shell distance above the surface (blocks): enough to win the depth test, too little to see.
LIFT = .0015

data = (root / 'models/moon_staff/crescent_moon_staff.glb').read_bytes()
length = struct.unpack_from('<I', data, 12)[0]
scene = json.loads(data[20:20 + length]); blob = data[20 + length + 8:]


def accessor(index):
    a = scene['accessors'][index]; v = scene['bufferViews'][a['bufferView']]
    width = {'VEC2': 2, 'VEC3': 3, 'VEC4': 4, 'SCALAR': 1}[a['type']]
    dtype = {5126: '<f4', 5125: '<u4', 5123: '<u2'}[a['componentType']]
    return np.frombuffer(blob, dtype, a['count'] * width, v.get('byteOffset', 0) + a.get('byteOffset', 0)).reshape(-1, width).astype(float)


def image(index):
    view = scene['bufferViews'][scene['images'][scene['textures'][index]['source']]['bufferView']]
    start = view.get('byteOffset', 0)
    return Image.open(io.BytesIO(blob[start:start + view['byteLength']])).convert('RGB')


primitive = scene['meshes'][0]['primitives'][0]
pos = accessor(primitive['attributes']['POSITION'])
pos = np.c_[pos, np.ones(len(pos))] @ TRANSFORM
normal = accessor(primitive['attributes']['NORMAL']) @ TRANSFORM[:3]
normal /= np.maximum(np.linalg.norm(normal, axis=1)[:, None], 1e-9)
uv = accessor(primitive['attributes']['TEXCOORD_0']); uv[:, 1] = 1 - uv[:, 1]
faces = accessor(primitive['indices']).astype(int).reshape(-1, 3)

# --- Textures ---------------------------------------------------------------------------------------------------
material = scene['materials'][0]
base = np.asarray(image(material['pbrMetallicRoughness']['baseColorTexture']['index']), float) / 255
orm = np.asarray(image(material['pbrMetallicRoughness']['metallicRoughnessTexture']['index']), float) / 255
occlusion, rough, metal = orm[..., 0], orm[..., 1], orm[..., 2]
# The runes: near-white, unsaturated strokes.
runes = (base.min(2) > .62) & (base.max(2) - base.min(2) < .16)
colour = base * (.45 + .55 * occlusion)[..., None]
# Metal reads dark without reflections: lift it where it is polished.
colour *= (1 + .45 * metal * (1 - rough))[..., None]
grey = colour.mean(2, keepdims=True)
colour = np.clip(grey + (colour - grey) * 1.18, 0, 1) ** (1 / 1.12)
Image.fromarray((colour * 255).round().astype('uint8')).resize((SIZE, SIZE), Image.LANCZOS).quantize(256, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE) \
    .save(assets / 'textures/item/moon_staff_0.png', optimize=True)

mask = Image.fromarray((runes * 255).astype('uint8')).filter(ImageFilter.MaxFilter(5))  # a little wider than the stroke
core = np.asarray(Image.fromarray((runes * 255).astype('uint8')).filter(ImageFilter.MinFilter(3)).resize((SIZE, SIZE), Image.BILINEAR), float) / 255
alpha = np.asarray(mask.resize((SIZE, SIZE), Image.BILINEAR), float) / 255
edge, hot = np.array([150, 205, 255]), np.array([255, 255, 255])
glow = edge + (hot - edge) * np.clip(core * 1.6, 0, 1)[..., None]
# Few colours: a palette PNG with one transparent entry.
glow_image = Image.fromarray(np.dstack([glow, np.where(alpha > .35, 255, 0)]).astype('uint8'), 'RGBA')
glow_image.quantize(64, method=Image.Quantize.FASTOCTREE, dither=Image.Dither.NONE).save(assets / 'textures/item/moon_staff_glow.png', optimize=True)

# --- Mesh -------------------------------------------------------------------------------------------------------
# Triangles whose texture area touches a rune (by bounding box) get the glow shell.
small = np.asarray(mask.resize((512, 512), Image.BILINEAR)) > 0
covered = []
for a, b, c in faces:
    t = uv[[a, b, c]] * 511
    (u0, v0), (u1, v1) = np.floor(t.min(0)).astype(int), np.ceil(t.max(0)).astype(int)
    # The OBJ's v runs top-down here (flip_v): image row = v.
    if small[max(0, v0):v1 + 1, max(0, u0):u1 + 1].any(): covered.append((a, b, c))
covered = np.array(covered)
used = np.unique(covered)
lifted = {int(i): n + 1 for n, i in enumerate(used)}

lines = ['mtllib moon_staff.mtl', 'o moon_staff', 'usemtl moon_staff']
for x, y, z in pos: lines.append(f'v {x:.5f} {y:.5f} {z:.5f}')
for u, v in uv: lines.append(f'vt {u:.5f} {v:.5f}')
for x, y, z in normal: lines.append(f'vn {x:.4f} {y:.4f} {z:.4f}')
for a, b, c in faces: lines.append('f ' + ' '.join(f'{i + 1}/{i + 1}/{i + 1}' for i in (a, b, c)))
base_count = len(pos)
lines.append('usemtl moon_staff_glow')
for i in used:
    x, y, z = pos[i] + normal[i] * LIFT; lines.append(f'v {x:.5f} {y:.5f} {z:.5f}')
# The shell reuses the staff's own texture coordinates and normals.
for a, b, c in covered:
    lines.append('f ' + ' '.join(f'{base_count + lifted[int(i)]}/{i + 1}/{i + 1}' for i in (a, b, c)))


def shared(lines):
    """Rounds as compact_resources does and writes each repeated position, texture coordinate or normal only once."""
    digits = {'v': 4, 'vt': 4, 'vn': 3}
    tables = {k: {} for k in digits}; remap = {k: [] for k in digits}; faces_out = []
    for line in lines:
        kind = line.split(' ', 1)[0]
        if kind in digits:
            key = tuple(round(float(x), digits[kind]) + 0 for x in line.split()[1:])
            remap[kind].append(tables[kind].setdefault(key, len(tables[kind]) + 1))
        elif kind == 'f':
            faces_out.append('f ' + ' '.join('/'.join(str(remap[k][int(i) - 1]) for k, i in zip(digits, ref.split('/'))) for ref in line.split()[1:]))
        else: faces_out.append(line)
    head = [l for l in faces_out if not l.startswith(('f ', 'usemtl'))]
    body = [l for l in faces_out if l.startswith(('f ', 'usemtl'))]
    tail = [k + ' ' + ' '.join(f'{x:g}' for x in key) for k in digits for key in tables[k]]
    return head + tail + body


(assets / 'models/moon_staff.obj').write_text('\n'.join(shared(lines)) + '\n', encoding='utf-8')
(assets / 'models/moon_staff.mtl').write_text(
    'newmtl moon_staff\nKd 1 1 1\nmap_Kd gungang:item/moon_staff_0\n\n'
    'newmtl moon_staff_glow\nKd 1 1 1\nKa 1 1 1\nmap_Kd gungang:item/moon_staff_glow\n', encoding='utf-8')
item = assets / 'models/item/moon_staff.json'
model = json.loads(item.read_text(encoding='utf-8'))
model['emissive_ambient'] = True
item.write_text(json.dumps(model, indent=2) + '\n', encoding='utf-8')
print(json.dumps({'triangles': len(faces), 'glow_triangles': len(covered), 'rune_pixels': int(runes.sum())}))
