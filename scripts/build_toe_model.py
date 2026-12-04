"""Build the 39 toe boot model (requires numpy/Pillow). Replaces scripts/import_toe_model.mjs.

Usage: python scripts/build_toe_model.py
The boot is drawn on both feet by ToeBootsLayer and as the weapon's icon (the held item is hidden). It is built from
rounded cross-sections lofted together, in pixels of the item block: the old boot's 5 x 5 px leg opening and y 5..11 height
(front toward +Z), so it still fits the leg, with the toe running 2 px past the leg's front. Parts: a rubber sole with a glowing edge line, a crimson
armoured forefoot sloping into the toe cap, a gunmetal ankle, a silver cuff, a glowing band between foot and ankle, and
a heel thruster with a glowing vent. Writes models/toe.obj/.mtl, textures/item/toe.png, models/item/toe.json.
Texture v runs top-down (flip_v off). Glowing parts use the emissive material (Ka 1 1 1: Forge bakes full light into them).
"""
import json, math
from pathlib import Path
import numpy as np
from PIL import Image

root = Path(__file__).resolve().parents[1]
assets = root / 'src/main/resources/assets/gungang'
CX, CZ = 8, 8          # footprint centre (px)
CORNER = 3             # segments per rounded corner
# Texture cells (16 px each, in a 96 x 16 strip): name -> (index, base colour, top highlight, bottom shade).
CELLS = {
    'sole': (0, (32, 35, 41), 1.25, .55),
    'red': (1, (178, 36, 58), 1.35, .55),
    'metal': (2, (60, 66, 78), 1.45, .6),
    'trim': (3, (150, 160, 175), 1.2, .7),
    'glow': (4, (120, 232, 255), 1, 1),
    'dark': (5, (22, 24, 28), 1.4, .7),
}
GLOWING = {'glow'}


def ring(hx, zb, zf, r):
    """A rounded rectangle around the footprint centre, counter-clockwise seen from above."""
    r = min(r, hx, (zf - zb) / 2)
    corners = [(hx - r, zf - r, 0), (-hx + r, zf - r, 90), (-hx + r, zb + r, 180), (hx - r, zb + r, 270)]
    points = []
    for x, z, start in corners:
        for k in range(CORNER + 1):
            a = math.radians(start + 90 * k / CORNER)
            points.append((CX + x + r * math.cos(a), CZ + z + r * math.sin(a)))
    return points


faces = []  # (cell, [(x, y, z, u, v)] * 3 or 4)


def cell_uv(cell, u, v):
    i = CELLS[cell][0]
    return ((i * 16 + .5 + 15 * u) / (16 * len(CELLS)), .5 / 16 + 15 / 16 * v)


def loft(cell, sections, bottom=False, top=False):
    """sections: (y, hx, zb, zf, r) from the bottom up. u runs around the boot, v from bottom (1) to top (0)."""
    rings = [(y, ring(hx, zb, zf, r)) for y, hx, zb, zf, r in sections]
    heights = [y for y, _ in rings]; span = max(heights[-1] - heights[0], 1e-6)
    for (y0, a), (y1, b) in zip(rings, rings[1:]):
        n = len(a)
        for i in range(n):
            j = (i + 1) % n
            u0, u1 = i / n, (i + 1) / n
            v0, v1 = 1 - (y0 - heights[0]) / span, 1 - (y1 - heights[0]) / span
            faces.append((cell, [(a[i][0], y0, a[i][1], *cell_uv(cell, u0, v0)), (a[j][0], y0, a[j][1], *cell_uv(cell, u1, v0)),
                                 (b[j][0], y1, b[j][1], *cell_uv(cell, u1, v1)), (b[i][0], y1, b[i][1], *cell_uv(cell, u0, v1))]))
    for flag, (y, points) in ((bottom, rings[0]), (top, rings[-1])):
        if not flag: continue
        cx = sum(p[0] for p in points) / len(points); cz = sum(p[1] for p in points) / len(points)
        for i in range(len(points)):
            j = (i + 1) % len(points)
            faces.append((cell, [(cx, y, cz, *cell_uv(cell, .5, .5)), (points[i][0], y, points[i][1], *cell_uv(cell, .3, .3)),
                                 (points[j][0], y, points[j][1], *cell_uv(cell, .7, .3))]))


def band(cell, y0, y1, hx, zb, zf, r):
    loft(cell, [(y0, hx, zb, zf, r), (y1, hx, zb, zf, r)])


# Sole: rubber, a little wider than the boot and running well past the leg's front: the toe of the boot.
loft('sole', [(5.0, 2.5, -2.6, 4.0, 1.3), (5.3, 2.75, -2.85, 4.3, 1.4), (6.0, 2.75, -2.85, 4.3, 1.4), (6.15, 2.6, -2.7, 4.15, 1.3)], bottom=True, top=True)
band('glow', 5.5, 5.75, 2.81, -2.91, 4.36, 1.43)
# Forefoot armour: a low toe cap sloping up into the instep.
loft('red', [(6.1, 2.55, -2.6, 4.05, 1.35), (6.8, 2.55, -2.6, 3.95, 1.35), (7.5, 2.55, -2.6, 3.4, 1.2), (8.2, 2.55, -2.6, 2.7, 1.0), (8.45, 2.55, -2.6, 2.55, 1.0)], top=True)
band('glow', 8.3, 8.6, 2.62, -2.67, 2.62, 1.05)
# Ankle and cuff.
loft('metal', [(8.45, 2.5, -2.5, 2.5, .95), (9.95, 2.5, -2.5, 2.5, .95)])
loft('trim', [(9.85, 2.6, -2.6, 2.6, 1.0), (10.0, 2.75, -2.75, 2.75, 1.05), (10.95, 2.75, -2.75, 2.75, 1.05), (11.05, 2.6, -2.6, 2.6, 1.0)])
# The boot's opening: dark, where the leg goes in.
loft('dark', [(11.05, 2.6, -2.6, 2.6, 1.0), (11.05, 2.3, -2.3, 2.3, .85)])
loft('dark', [(10.9, 2.3, -2.3, 2.3, .85), (11.05, 2.3, -2.3, 2.3, .85)], bottom=True)
# Heel thruster with a glowing vent at its back.
loft('dark', [(6.35, 1.25, -3.45, -2.4, .45), (8.6, 1.1, -3.3, -2.4, .4)], bottom=True, top=True)
vent_z = CZ - 3.46
faces.append(('glow', [(CX + .85, 6.75, vent_z, *cell_uv('glow', 1, 1)), (CX - .85, 6.75, vent_z, *cell_uv('glow', 0, 1)),
                       (CX - .7, 8.25, vent_z + .1, *cell_uv('glow', 0, 0)), (CX + .7, 8.25, vent_z + .1, *cell_uv('glow', 1, 0))]))

# --- Texture: each cell lit from above, darker toward the ground, with seam lines at its top and bottom ----------
texture = np.zeros((16, 16 * len(CELLS), 3))
for name, (i, colour, high, low) in CELLS.items():
    for y in range(16):
        shade = high + (low - high) * y / 15 if name not in GLOWING else 1
        row = np.array(colour) * shade
        if name not in GLOWING and y in (0, 15): row *= .6
        if name == 'sole' and y % 4 == 3: row *= .7               # tread
        if name in GLOWING: row = row + (np.array([255, 255, 255]) - row) * max(0, 1 - abs(y - 7.5) / 4) * .8  # hot core
        texture[y, i * 16:(i + 1) * 16] = row
Image.fromarray(texture.clip(0, 255).astype('uint8')).save(assets / 'textures/item/toe.png', optimize=True)

# --- OBJ: flat normals (faceted armour), outward from the boot's axis -----------------------------------------------
lines = {False: [], True: []}
# Shared positions, texture coordinates and normals (each written once, at the precision compact_resources keeps).
tables = {'v': {}, 'vt': {}, 'vn': {}}


def index(kind, values, digits):
    key = tuple(round(float(x), digits) + 0 for x in values)
    return tables[kind].setdefault(key, len(tables[kind]) + 1)


for cell, corners in faces:
    p = np.array([c[:3] for c in corners]) / 16
    n = np.cross(p[1] - p[0], p[2] - p[0]); n /= max(np.linalg.norm(n), 1e-9)
    centre = p.mean(0); out = centre - np.array([CX / 16, centre[1], CZ / 16])
    # Caps point up or down; walls point away from the axis.
    reference = out if np.linalg.norm(out) > 1e-3 and abs(n[1]) < .9 else np.array([0, 1 if centre[1] > 8 / 16 else -1, 0])
    if np.dot(n, reference) < 0: corners = corners[::-1]; n = -n
    refs = [(index('v', (x / 16, y / 16, z / 16), 4), index('vt', (u, v), 4), index('vn', n, 3)) for x, y, z, u, v in corners]
    lines[cell in GLOWING].append('f ' + ' '.join(f'{a}/{b}/{c}' for a, b, c in refs))
out = ['mtllib toe.mtl', 'o toe']
for kind in ('v', 'vt', 'vn'):
    out += [kind + ' ' + ' '.join(f'{x:g}' for x in key) for key in tables[kind]]
out += ['usemtl toe'] + lines[False] + ['usemtl toe_glow'] + lines[True]
(assets / 'models/toe.obj').write_text('\n'.join(out) + '\n', encoding='utf-8')
(assets / 'models/toe.mtl').write_text('newmtl toe\nKd 1 1 1\nmap_Kd gungang:item/toe\n\nnewmtl toe_glow\nKd 1 1 1\nKa 1 1 1\nmap_Kd gungang:item/toe\n', encoding='utf-8')
display = {'gui': {'rotation': [25, 55, 0], 'translation': [0, 1, 0], 'scale': [2, 2, 2]}, 'ground': {'scale': [1, 1, 1]}, 'fixed': {'scale': [2, 2, 2]}}
for key in ['firstperson_righthand', 'firstperson_lefthand', 'thirdperson_righthand', 'thirdperson_lefthand']: display[key] = {'scale': [0, 0, 0]}
(assets / 'models/item/toe.json').write_text(json.dumps({'loader': 'forge:obj', 'model': 'gungang:models/toe.obj', 'automatic_culling': False, 'flip_v': False,
    'emissive_ambient': True, 'render_type': 'minecraft:cutout', 'textures': {'particle': 'gungang:item/toe'}, 'display': display}, indent=2) + '\n', encoding='utf-8')
print(json.dumps({'faces': len(faces), 'glowing': len(lines[True])}))
