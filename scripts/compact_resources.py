"""Shrink the mod's resources without visible change (requires Pillow). Safe to run again after any import script.

Usage: python scripts/compact_resources.py
  * OBJ models: coordinates rounded to 4 decimals (1/10000 block), texture coordinates to 4, normals to 3, trailing
    zeros dropped. Import scripts and exporters write 6 to 16 digits, which only makes the jar bigger.
  * PNG textures: the oversized ones in MAX_SIZE are scaled down to that many pixels a side (held items and small
    entities never show more), and every PNG is re-saved losslessly with the best compression, opaque RGBA as RGB.
    Animated textures (with a .png.mcmeta) are only re-compressed, never scaled.
"""
import io, re
from pathlib import Path
from PIL import Image

root = Path(__file__).resolve().parents[1]
assets = root / 'src/main/resources/assets'
# Largest side, in pixels, for textures whose source is larger than they are ever seen.
MAX_SIZE = {
    'gungang/textures/item/arrow_grenade_0.png': 1024,
    'gungang/textures/item/arrow_grenade_1.png': 1024,
    'gungang/textures/item/orbital_strike.png': 1024,
    'gungang/textures/item/rapier.png': 1024,
    'gungang/textures/item/turret.png': 512,
    'gungang/textures/item/landmine.png': 512,
    'gungang/textures/item/defibrillator_0.png': 512,
    # Team emblems: GUI icons and map preview stamps (TeamEmblems.SIZE must match).
    'gungang/textures/team/alpha.png': 512,
    'gungang/textures/team/bravo.png': 512,
}
DIGITS = {'v': 4, 'vt': 4, 'vn': 3}
number = re.compile(r'-?\d+(?:\.\d+)?(?:[eE][-+]?\d+)?')


def short(value, digits):
    text = f'{value:.{digits}f}'.rstrip('0').rstrip('.')
    return '0' if text in ('-0', '') else text


def compact_obj(path):
    before = path.stat().st_size
    out = []
    for line in path.read_text(encoding='utf-8').splitlines():
        head = line.split(' ', 1)[0]
        if head in DIGITS:
            values = line.split()[1:]
            line = head + ' ' + ' '.join(short(float(v), DIGITS[head]) for v in values)
        out.append(line)
    path.write_text('\n'.join(out) + '\n', encoding='utf-8')
    return before, path.stat().st_size


def compact_png(path, limit):
    before = path.stat().st_size
    image = Image.open(path); image.load()
    original = image.copy()
    if limit and max(image.size) > limit and not path.with_name(path.name + '.mcmeta').exists():
        image.thumbnail((limit, limit), Image.LANCZOS)
    if image.mode == 'RGBA' and image.getchannel('A').getextrema() == (255, 255): image = image.convert('RGB')
    elif image.mode not in ('RGB', 'RGBA', 'L', 'LA', 'P'): image = image.convert('RGBA')
    buffer = io.BytesIO(); image.save(buffer, 'PNG', optimize=True)
    data = buffer.getvalue()
    # Keep the original bytes when nothing was scaled and optimising did not help.
    if image.size == original.size and len(data) >= before: return before, before
    path.write_bytes(data)
    return before, len(data)


totals = {'obj': [0, 0], 'png': [0, 0]}
for path in sorted(assets.rglob('*.obj')):
    a, b = compact_obj(path); totals['obj'][0] += a; totals['obj'][1] += b
for path in sorted(assets.rglob('*.png')):
    key = path.relative_to(assets).as_posix()
    a, b = compact_png(path, MAX_SIZE.get(key)); totals['png'][0] += a; totals['png'][1] += b
    if a - b > 100_000: print(f'{key}: {a / 1048576:.2f} -> {b / 1048576:.2f} MB')
for kind, (a, b) in totals.items(): print(f'{kind}: {a / 1048576:.1f} -> {b / 1048576:.1f} MB')
