"""Front view of the elves built from the pack textures (no lighting, no depth).

Head and hat come from the item texture (same boxes as the head item model),
body, arms and legs from the equipment layers. Output: dist/apercu-lutins.png
"""
import os, sys
sys.path.insert(0, os.path.dirname(__file__))
import minipng

A = 'assets/noel/textures'
ELVES = [('coureur', .79), ('traqueur', .93), ('colosse', 1.11), ('artificier', .85), ('glace', .93),
         ('voleur', .8), ('demolisseur', 1.1), ('perenoel', 1.6)]
UNIT = 6          # screen pixels per model unit at scale 1
PAD = 24
BG = (32, 40, 56, 255)

def load(path):
    w, h, px = minipng.read(path)
    return lambda x, y: px[y * w + x]

def face(get, tx, ty, tw, th):
    """Texture region as rows of pixels."""
    return [[get(tx + i, ty + j) for i in range(tw)] for j in range(th)]

def blit(canvas, cw, region, x0, y0, sx, sy, mirror=False):
    th, tw = len(region), len(region[0])
    for j in range(int(th * sy)):
        for i in range(int(tw * sx)):
            p = region[int(j / sy)][int(i / sx)]
            if mirror: p = region[int(j / sy)][tw - 1 - int(i / sx)]
            if p[3] < 128: continue
            x, y = x0 + i, y0 + j
            if 0 <= x < cw and 0 <= y < len(canvas) // cw: canvas[y * cw + x] = p

def figure(canvas, cw, name, scale, left, ground):
    item = load(f'{A}/item/{name}.png')
    armor = load(f'{A}/entity/equipment/humanoid/{name}.png')
    legs = load(f'{A}/entity/equipment/humanoid_leggings/{name}.png')
    u = UNIT * scale
    # Model units: legs 12, body 12, head 8 (head item scaled 1.69 by the game, the hat sticks out).
    cx = left + int(8 * u)
    def at(x, y, w, h, region, mirror=False):
        blit(canvas, cw, region, int(cx + x * u), int(ground - (y + h) * u), u * w / len(region[0]), u * h / len(region), mirror)
    at(-4, 0, 4, 12, face(legs, 8, 40, 8, 24))
    at(0, 0, 4, 12, face(legs, 8, 40, 8, 24), True)
    at(-4, 0, 4, 12, face(armor, 8, 40, 8, 24))
    at(0, 0, 4, 12, face(armor, 8, 40, 8, 24), True)
    at(-8, 12, 4, 12, face(armor, 88, 40, 8, 24))
    at(4, 12, 4, 12, face(armor, 88, 40, 8, 24), True)
    at(-4, 12, 8, 12, face(armor, 40, 40, 16, 24))
    # Head item: boxes of the item model, texture pixel = 2 x box uv units.
    k = 1.69 * 8 / 8          # one head box unit on screen, in model units
    def box(x, y, w, h, d, uu, vv):
        region = face(item, 2 * (uu + d), 2 * (vv + d), int(2 * w), int(2 * h))
        blit(canvas, cw, region, int(cx + x * k * u), int(ground - (24 + 4 + (y + h) * k) * u),
             k * u * w / len(region[0]), k * u * h / len(region), False)
    box(-4, -4, 8, 8, 8, 0, 0)
    box(-4.5, 2, 9, 2, 9, 0, 32)
    box(-4, 4, 8, 2, 8, 0, 44)
    box(-2, 6, 6, 2, 6, 32, 44)
    box(1, 7, 4, 2, 4, 32, 44)
    box(4, 6, 3, 3, 3, 40, 32)

widths = [int(16 * UNIT * s) + PAD for _, s in ELVES]
cw = sum(widths) + PAD
ch = int(48 * UNIT * 1.6) + 2 * PAD
canvas = [BG] * (cw * ch)
x = PAD
for (name, s), w in zip(ELVES, widths):
    figure(canvas, cw, name, s, x, ch - PAD)
    x += w
os.makedirs('dist', exist_ok=True)
minipng.write('dist/apercu-lutins.png', cw, ch, canvas)
print('dist/apercu-lutins.png', cw, ch, [n for n, _ in ELVES])
