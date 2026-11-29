"""Generates the explosives' textures and block models (explosives mod).

    python tools/make_explosive_assets.py

Writes into src/main/resources/assets/explosives/:
  textures/block   super_tnt_* (vanilla TNT recolored diamond blue), c4_*, bomb_*
  textures/item    grenade
  textures/particle fireball_*, billow_*, shockwave_*, cloud_puff_*
  models/block     c4.json, bomb.json (multi-element 3D models)
Super TNT needs the vanilla TNT textures: pass the client jar or an extracted folder with
--vanilla (default: the Loom cache's minecraft-client-only.jar).
"""
import argparse
import io
import json
import math
import os
import random
import sys
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import png  # noqa: E402

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'explosives')
DEFAULT_JAR = os.path.join(os.path.expanduser('~'), '.gradle', 'caches', 'fabric-loom', '26.2', 'minecraft-client-only.jar')


def hexc(h, a=255):
    h = h.lstrip('#')
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def blank(w, h, c=(0, 0, 0, 0)):
    return [[c for _ in range(w)] for _ in range(h)]


def save(rows, *parts):
    path = os.path.join(ROOT, *parts)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    png.write(path, rows)


def mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(4))


def shade(c, k):
    return (max(0, min(255, int(c[0] * k))), max(0, min(255, int(c[1] * k))), max(0, min(255, int(c[2] * k))), c[3])


def hash01(seed, x, y):
    h = (seed * 0x9E3779B1 ^ x * 0x85EBCA77 ^ y * 0xC2B2AE3D) & 0xFFFFFFFF
    h ^= h >> 15
    h = (h * 0x2C1B3C6D) & 0xFFFFFFFF
    h ^= h >> 12
    h = (h * 0x297A2D39) & 0xFFFFFFFF
    h ^= h >> 15
    return h / 0xFFFFFFFF


def vnoise(seed, x, y):
    x0, y0 = math.floor(x), math.floor(y)
    fx, fy = x - x0, y - y0
    fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
    a, b = hash01(seed, x0, y0), hash01(seed, x0 + 1, y0)
    c, d = hash01(seed, x0, y0 + 1), hash01(seed, x0 + 1, y0 + 1)
    return (a + (b - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy


def fbm(seed, x, y, octaves=4):
    total, amp, norm = 0.0, 1.0, 0.0
    for o in range(octaves):
        total += vnoise(seed + o * 101, x, y) * amp
        norm += amp
        amp *= 0.5
        x, y = x * 2.03, y * 2.03
    return total / norm


# --------------------------------------------------------------------------- Super TNT

# Vanilla TNT's reds → diamond-block cyans (by brightness); everything else (label, fuse) unchanged.
TNT_TO_DIAMOND = {
    (0xea, 0x43, 0x18): hexc('#a1fbe8'),
    (0xdb, 0x2f, 0x1a): hexc('#4aedd9'),
    (0xb1, 0x15, 0x27): hexc('#2cb9a8'),
    (0x91, 0x2d, 0x11): hexc('#1b7f76'),
}


def vanilla_texture(source, name):
    rel = 'assets/minecraft/textures/block/%s.png' % name
    if source.endswith('.jar'):
        with zipfile.ZipFile(source) as jar:
            data = jar.read(rel)
        tmp = os.path.join(ROOT, '..', '..', '..', '..', 'build', '_vanilla_%s.png' % name)
        os.makedirs(os.path.dirname(tmp), exist_ok=True)
        open(tmp, 'wb').write(data)
        return png.read(tmp)
    return png.read(os.path.join(source, rel))


def super_tnt(source):
    for part in ('side', 'top', 'bottom'):
        rows = vanilla_texture(source, 'tnt_' + part)
        out = [[TNT_TO_DIAMOND.get(px[:3], px) for px in row] for row in rows]
        save(out, 'textures', 'block', 'super_tnt_%s.png' % part)


# --------------------------------------------------------------------------- C4

PUTTY = hexc('#bfae80')
PUTTY_LIGHT = hexc('#d2c399')
PUTTY_DARK = hexc('#a2925f')
WRAP = hexc('#5d6236')
WRAP_DARK = hexc('#464a27')
TAPE = hexc('#2b2b2b')
TAPE_HI = hexc('#3d3d3d')
STENCIL = hexc('#17170f')
PLASTIC = hexc('#202020')
PLASTIC_HI = hexc('#363636')
METAL = hexc('#4a4a4a')

GLYPHS = {  # 3 wide x 4 tall
    'C': ['###', '#..', '#..', '###'],
    '4': ['#.#', '#.#', '###', '..#'],
}


def putty(seed, x, y):
    n = fbm(seed, x * 0.45, y * 0.45, 3)
    if n > 0.62:
        return PUTTY_LIGHT
    if n < 0.36:
        return PUTTY_DARK
    return PUTTY


def c4():
    # Side: rows 10-15 = the brick's sides (6 tall), rows 7-9 = detonator sides, rows 2-6 = antenna metal.
    side = blank(16, 16, METAL)
    for y in range(16):
        for x in range(16):
            if y >= 10:
                c = putty(3, x, y)
                if 4 <= x <= 12 and 11 <= y <= 14:
                    c = WRAP if y < 14 else WRAP_DARK
                if x in (1, 2, 13, 14):
                    c = TAPE_HI if y == 10 else TAPE
                if y == 10 and c in (PUTTY, PUTTY_DARK):
                    c = PUTTY_LIGHT
                if y == 15 and c not in (TAPE,):
                    c = shade(c, 0.82)
                side[y][x] = c
            elif y >= 7:
                side[y][x] = PLASTIC_HI if y == 7 else PLASTIC
            else:
                side[y][x] = METAL if x % 3 else shade(METAL, 1.15)
    for gi, ch in enumerate('C4'):
        g = GLYPHS[ch]
        for gy in range(4):
            for gx in range(3):
                if g[gy][gx] == '#':
                    side[11 + gy][5 + gi * 4 + gx] = STENCIL
    side[8][6] = hexc('#8a8a8a')   # screws on the detonator
    side[8][10] = hexc('#8a8a8a')
    save(side, 'textures', 'block', 'c4_side.png')

    top = blank(16, 16)
    for y in range(16):
        for x in range(16):
            c = putty(9, x, y)
            if x in (1, 2, 13, 14):
                c = TAPE_HI if (x in (1, 13)) else TAPE
            if y in (3, 12):
                c = shade(c, 0.88)
            top[y][x] = c
    save(top, 'textures', 'block', 'c4_top.png')

    det = blank(16, 16, PLASTIC)
    for y in range(16):
        for x in range(16):
            if y == 5 or x == 5:
                det[y][x] = PLASTIC_HI
    for x in range(6, 10):
        for y in range(6, 8):
            det[y][x] = hexc('#3f9a43')        # LCD
    det[6][7] = hexc('#1f5d22')
    det[7][8] = hexc('#1f5d22')
    for x in (6, 8):
        for y in (8,):
            det[y][x] = hexc('#6b6b6b')        # keypad
    det[9][7] = hexc('#6b6b6b')
    save(det, 'textures', 'block', 'c4_detonator.png')

    led = blank(16, 16, hexc('#ff2414'))
    for y in range(6, 10):
        for x in range(6, 10):
            led[y][x] = hexc('#ff8c7a')
    save(led, 'textures', 'block', 'c4_led.png')


# --------------------------------------------------------------------------- Bomb

MUSTARD = hexc('#c9a227')
MUSTARD_HI = hexc('#dfba3e')
MUSTARD_LO = hexc('#9e7f1c')
SEAM = hexc('#3a2f12')
RIVET = hexc('#f0d27a')
BLACK = hexc('#1c1a14')
GUN = hexc('#4b5157')
GUN_HI = hexc('#6c737a')
GUN_LO = hexc('#33373b')


TREFOIL = [  # radiation symbol, 7x7: two blades up, one down, centre dot
    '##...##',
    '###.###',
    '.##.##.',
    '...#...',
    '..###..',
    '..###..',
    '...#...',
]
BADGE = hexc('#f3d45a')


def bomb():
    # Side (east/west faces): u = z along the bomb (0 nose .. 16 tail), v = 16 - y. Body spans u 1..13.
    #   u 2: panel seam   u 3..9: radiation badge   u 10..12: hazard band
    side = blank(16, 16, MUSTARD)
    for v in range(16):
        y = 15 - v
        for u in range(16):
            c = MUSTARD
            if y >= 9:
                c = MUSTARD_HI
            elif y <= 2:
                c = MUSTARD_LO
            if u == 2:
                c = SEAM
            if 10 <= u <= 12:
                c = BLACK if (u + v) % 4 < 2 else MUSTARD
            side[v][u] = c
    for v in range(16):
        for u in range(16):
            if math.hypot(u + 0.5 - 6.5, v + 0.5 - 10.5) <= 4.4:
                side[v][u] = BADGE
    for ty, line in enumerate(TREFOIL):
        for tx, ch in enumerate(line):
            if ch == '#':
                side[7 + ty][3 + tx] = BLACK
    for v in (5, 9, 13):
        side[v][1] = RIVET
    save(side, 'textures', 'block', 'bomb_side.png')

    # Top/bottom: u = x, v = z (same seam and band positions along the bomb as the sides).
    top = blank(16, 16, MUSTARD_HI)
    for v in range(16):
        for u in range(16):
            c = MUSTARD_HI if 4 <= u <= 11 else MUSTARD
            if v == 2:
                c = SEAM
            if 10 <= v <= 12:
                c = BLACK if (u + v) % 4 < 2 else MUSTARD
            top[v][u] = c
    for u in (3, 7, 12):
        top[1][u] = RIVET
        top[6][u] = RIVET
    save(top, 'textures', 'block', 'bomb_top.png')

    # Nose cap (front): fuze ring.
    nose = blank(16, 16, MUSTARD)
    for v in range(16):
        for u in range(16):
            r = math.hypot(u + 0.5 - 8, v + 0.5 - 6)
            if r < 1.6:
                nose[v][u] = GUN_HI
            elif r < 2.6:
                nose[v][u] = BLACK
            elif r < 3.6:
                nose[v][u] = MUSTARD_HI
    save(nose, 'textures', 'block', 'bomb_nose.png')

    # Tail fins / box tail: gunmetal with edge highlights.
    tail = blank(16, 16, GUN)
    for v in range(16):
        for u in range(16):
            c = GUN
            if (u + v * 3) % 7 == 0:
                c = GUN_LO
            if v in (0, 15) or u in (0, 15):
                c = GUN_HI
            tail[v][u] = c
    save(tail, 'textures', 'block', 'bomb_tail.png')


# --------------------------------------------------------------------------- Grenade (item)

GRENADE = [
    '................',
    '........SS......',
    '......RSHSS.....',
    '.....R.SHHSS....',
    '.....R.TTTTS....',
    '......RTttTS....',
    '.....oOOoOOoS...',
    '....oOLOoLOOoS..',
    '...oOLLOoLLOOoS.',
    '...ooooooooooo..',
    '...oOLOOoOOOOo..',
    '...oOLOOoOOOOo..',
    '...ooooooooooo..',
    '....oOOOoOOOo...',
    '.....oOOoOOo....',
    '......oooo......',
]
GRENADE_COLORS = {
    'S': hexc('#9da3a8'),  # spoon (lever), steel
    'H': hexc('#d3d8dc'),  # spoon highlight
    'R': hexc('#c9ccd1'),  # pull ring
    'T': hexc('#6e7378'),  # fuze body
    't': hexc('#8c9297'),
    'o': hexc('#2c3315'),  # body grooves / outline
    'O': hexc('#556125'),  # olive body
    'L': hexc('#7a8a37'),  # highlight
}


def grenade():
    rows = blank(16, 16)
    for y, line in enumerate(GRENADE):
        for x, ch in enumerate(line):
            if ch in GRENADE_COLORS:
                rows[y][x] = GRENADE_COLORS[ch]
    save(rows, 'textures', 'item', 'grenade.png')


# --------------------------------------------------------------------------- Particles

def soft_blob(size, seed, circles, edge, light_from_top=True, stretch=1.0, grey_floor=0.7, scale=1.0):
    rng = random.Random(seed)
    blobs = []
    for i in range(circles):
        a = rng.random() * math.tau
        d = rng.random() * 0.22 if i else 0.0
        blobs.append((0.5 + math.cos(a) * d * stretch, 0.5 + math.sin(a) * d, (0.2 + rng.random() * 0.14) * (1.0 if i else 1.25) * scale))
    rows = blank(size, size)
    for py in range(size):
        for px in range(size):
            x, y = (px + 0.5) / size, (py + 0.5) / size
            dens = 0.0
            for (bx, by, br) in blobs:
                dx, dy = (x - bx) / stretch, y - by
                dens = max(dens, 1.0 - math.hypot(dx, dy) / br)
            n = fbm(seed, x * 6.0, y * 6.0, 4)
            dens = dens + (n - 0.5) * edge
            if dens <= 0:
                continue
            alpha = min(1.0, dens * 2.2) ** 1.3
            light = 1.0 - 0.5 * y if light_from_top else 1.0
            g = max(0.0, min(1.0, grey_floor + (1.0 - grey_floor) * light * (0.85 + 0.3 * n)))
            v = int(255 * g)
            rows[py][px] = (v, v, v, int(255 * alpha))
    return rows


def glow(size, seed):
    rows = blank(size, size)
    for py in range(size):
        for px in range(size):
            x, y = (px + 0.5) / size - 0.5, (py + 0.5) / size - 0.5
            r = math.hypot(x, y) * 2.0
            n = fbm(seed, px / size * 5.0, py / size * 5.0, 4)
            edge = r + (n - 0.5) * 0.45
            if edge >= 1.0:
                continue
            a = (1.0 - edge) ** 1.6
            core = max(0.0, 1.0 - r * 1.6)
            v = int(255 * min(1.0, 0.75 + 0.25 * core))
            rows[py][px] = (v, v, v, int(255 * min(1.0, a * 1.2)))
    return rows


def particles():
    for i in range(4):
        save(glow(32, 40 + i), 'textures', 'particle', 'fireball_%d.png' % i)
        save(soft_blob(32, 60 + i, 5, 0.55, scale=1.3), 'textures', 'particle', 'billow_%d.png' % i)
        save(soft_blob(64, 80 + i, 7, 0.5, grey_floor=0.62), 'textures', 'particle', 'cloud_puff_%d.png' % i)
    for i in range(2):
        save(soft_blob(32, 90 + i, 4, 0.7, light_from_top=False, stretch=1.35, grey_floor=0.9, scale=0.85), 'textures', 'particle', 'shockwave_%d.png' % i)
    for name, count in (('fireball', 4), ('billow', 4), ('cloud_puff', 4), ('shockwave', 2)):
        path = os.path.join(ROOT, 'particles', name + '.json')
        os.makedirs(os.path.dirname(path), exist_ok=True)
        json.dump({'textures': ['explosives:%s_%d' % (name, i) for i in range(count)]}, open(path, 'w'), indent=2)


# --------------------------------------------------------------------------- Models

FACES = ('north', 'south', 'east', 'west', 'up', 'down')


def world_uv(face, f, t):
    """UVs that keep a texture's coordinates tied to world position (u = z on east/west, nose at u 0)."""
    x0, y0, z0 = f
    x1, y1, z1 = t
    if face in ('east', 'west'):
        return [z0, 16 - y1, z1, 16 - y0]
    if face in ('north', 'south'):
        return [x0, 16 - y1, x1, 16 - y0]
    return [x0, z0, x1, z1]


def element(f, t, textures, uv=None, emission=None):
    faces = {}
    for face in FACES:
        tex = textures.get(face, textures.get('all'))
        if tex is None:
            continue
        entry = {'texture': '#' + tex}
        if uv == 'world':
            entry['uv'] = world_uv(face, f, t)
        faces[face] = entry
    e = {'from': list(f), 'to': list(t), 'faces': faces}
    if emission:
        e['light_emission'] = emission
    return e


def write_model(name, model):
    path = os.path.join(ROOT, 'models', 'block', name + '.json')
    os.makedirs(os.path.dirname(path), exist_ok=True)
    json.dump(model, open(path, 'w'), indent=1)


def models():
    side = {'north': 'side', 'south': 'side', 'east': 'side', 'west': 'side', 'up': 'top', 'down': 'top'}
    write_model('c4', {
        'parent': 'minecraft:block/block',
        'textures': {'particle': 'explosives:block/c4_top', 'side': 'explosives:block/c4_side', 'top': 'explosives:block/c4_top',
                     'det': 'explosives:block/c4_detonator', 'led': 'explosives:block/c4_led'},
        'display': {'gui': {'rotation': [30, 225, 0], 'translation': [0, 2, 0], 'scale': [0.85, 0.85, 0.85]}},
        'elements': [
            element((1, 0, 3), (15, 6, 13), side),
            element((5, 6, 5), (11, 9, 10), {'north': 'side', 'south': 'side', 'east': 'side', 'west': 'side', 'up': 'det', 'down': 'det'}),
            element((9.5, 9, 6), (10.5, 14, 7), {'all': 'side'}),
            element((6, 9, 8), (7, 9.5, 9), {'all': 'led'}, emission=15),
            element((3.5, 6, 7), (5, 7, 8), {'all': 'led'}),                    # red wire stub
        ],
    })
    body = {'north': 'nose', 'south': 'tail', 'east': 'side', 'west': 'side', 'up': 'top', 'down': 'top'}
    tail = {'all': 'tail'}
    write_model('bomb', {
        'parent': 'minecraft:block/block',
        'textures': {'particle': 'explosives:block/bomb_side', 'side': 'explosives:block/bomb_side', 'top': 'explosives:block/bomb_top',
                     'nose': 'explosives:block/bomb_nose', 'tail': 'explosives:block/bomb_tail'},
        'elements': [
            element((2, 3, 1), (14, 9, 13), body, uv='world'),
            element((3, 1, 1), (13, 11, 13), body, uv='world'),
            element((5, 0, 1), (11, 12, 13), body, uv='world'),
            element((4, 2, 0), (12, 10, 1), {'all': 'nose'}, uv='world'),
            element((5, 3, 13), (11, 9, 16), tail),
            element((1, 5.5, 13.5), (15, 6.5, 16), tail),
            element((7.5, 0, 13.5), (8.5, 12, 16), tail),
            element((2, 11, 14), (14, 12, 16), tail),
            element((2, 0, 14), (14, 1, 16), tail),
            element((2, 1, 14), (3, 11, 16), tail),
            element((13, 1, 14), (14, 11, 16), tail),
        ],
    })


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--vanilla', default=DEFAULT_JAR, help='client jar or extracted folder with vanilla TNT textures')
    args = parser.parse_args()
    super_tnt(args.vanilla)
    c4()
    bomb()
    grenade()
    particles()
    models()
    print('wrote assets to', os.path.normpath(ROOT))


if __name__ == '__main__':
    main()
