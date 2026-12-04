"""Build the pair-of-boots preview models of 39 toe and 74 Hermes boots (no dependencies).

Usage: python scripts/build_boot_pair_previews.py   (run again after re-importing either boot)

Each boot item is one boot (drawn on both feet by ToeBootsLayer / HermesBootsLayer). Its GUI icon, which is also the
weapon preview in the loadout and shop screens, shows a pair instead: the boot and its mirror image side by side
across the boot's width, the right one a little ahead. Writes models/<name>_pair.obj (sharing <name>.mtl) and makes
models/item/<name>.json a forge:separate_transforms model: the single boot everywhere, the pair in the GUI.
"""
import json
from pathlib import Path

assets = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/gungang'
# name -> (width axis the pair stands along, forward axis the right boot is staggered along (sign: toward the toe),
#          GUI rotation, GUI scale)
BOOTS = {
    'toe': (0, (2, 1), [25, -15, 0], 1.1),
    'hermes_boots': (2, (0, -1), [20, 135, 0], 1.15),
}
GAP = .08      # between the two boots, as a share of one boot's width
STAGGER = .12  # how far the right boot stands ahead, as a share of one boot's length


def build(name, axis, forward, rotation, scale):
    source = (assets / f'models/{name}.obj').read_text(encoding='utf-8').splitlines()
    points = [[float(c) for c in line.split()[1:4]] for line in source if line.startswith('v ')]
    low = [min(p[i] for p in points) for i in range(3)]
    high = [max(p[i] for p in points) for i in range(3)]
    centre = [(a + b) / 2 for a, b in zip(low, high)]
    width = high[axis] - low[axis]
    shift = width * (.5 + GAP / 2)
    f_axis, f_sign = forward
    ahead = (high[f_axis] - low[f_axis]) * STAGGER * f_sign
    counts = {'v': len(points), 'vt': sum(line.startswith('vt ') for line in source), 'vn': sum(line.startswith('vn ') for line in source)}
    out = []
    for side in (-1, 1):
        mirror = side > 0
        offsets = {'v': counts['v'] * mirror, 'vt': counts['vt'] * mirror, 'vn': counts['vn'] * mirror}
        for line in source:
            parts = line.split()
            if not parts: continue
            kind = parts[0]
            if kind == 'mtllib':
                if not mirror: out.append(line)
            elif kind == 'o':
                out.append(f'o {parts[1]}_{"right" if mirror else "left"}')
            elif kind == 'v':
                p = [float(c) for c in parts[1:4]]
                if mirror: p[axis] = 2 * centre[axis] - p[axis]; p[f_axis] += ahead
                p[axis] += side * shift
                out.append('v ' + ' '.join(f'{c:.6f}' for c in p))
            elif kind == 'vn':
                n = [float(c) for c in parts[1:4]]
                if mirror: n[axis] = -n[axis]
                out.append('vn ' + ' '.join(f'{c:.6f}' for c in n))
            elif kind == 'f':
                corners = []
                for corner in parts[1:]:
                    refs = corner.split('/')
                    for i, key in enumerate(('v', 'vt', 'vn')):
                        if i < len(refs) and refs[i]: refs[i] = str(int(refs[i]) + offsets[key])
                    corners.append('/'.join(refs))
                # A mirror image turns faces inside out: reverse the winding.
                if mirror: corners.reverse()
                out.append('f ' + ' '.join(corners))
            else:
                out.append(line)
    (assets / f'models/{name}_pair.obj').write_text('\n'.join(out) + '\n', encoding='utf-8')

    item_path = assets / f'models/item/{name}.json'
    item = json.loads(item_path.read_text(encoding='utf-8'))
    base = item.get('base', item) if item.get('loader') == 'forge:separate_transforms' else item
    pair = {k: v for k, v in base.items() if k != 'display'}
    pair['model'] = f'gungang:models/{name}_pair.obj'
    pair['display'] = {'gui': {'rotation': rotation, 'scale': [scale] * 3}}
    item_path.write_text(json.dumps({
        'loader': 'forge:separate_transforms', 'base': base, 'perspectives': {'gui': pair},
        'textures': base.get('textures', {})}, indent=2) + '\n', encoding='utf-8')
    print(name, 'width', round(width, 3), 'vertices', 2 * counts['v'])


for name, (axis, forward, rotation, scale) in BOOTS.items():
    build(name, axis, forward, rotation, scale)
