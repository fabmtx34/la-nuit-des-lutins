"""Builds the skins of the new elves by recolouring the three original ones.

Each new elf starts from an existing skin (same pixels, same style) and swaps its
palette. The item model, equipment layers and textures are written to assets/noel.
Run from the repository root:  python tools/skins.py
"""
import json, os, sys
sys.path.insert(0, os.path.dirname(__file__))
import minipng

A = 'assets/noel'
# Palettes of the originals (hex RGB): coat, shade, trim, highlights...
SKINS = {
    # Yellow and red suit, red buttons: throws explosive gifts.
    'artificier': ('coureur', {
        'cf2437': 'e2a521', '83182e': '9a6512', '60162b': '6b4310', 'f84a47': 'ffd35c',
        '167953': 'c0262f', '34b975': 'ff6a5a', 'ffc343': 'e43b3b', 'fff297': 'ff9a8a'}),
    # Ice blue suit, frosty hair, pale skin, cyan eyes: witch-like potion thrower.
    'glace': ('traqueur', {
        '188052': '6fc3e8', '08533d': '2f7fb0', '062f32': '1d4f73', '30ae68': 'a8e6ff',
        'b72030': 'e8f8ff', 'ff5141': 'ffffff', '76172d': '9cc9e0',
        '301c26': 'd9eef7', '543036': 'a9c7d6',
        'e69970': 'bcd7e6', 'ab5325': '8fb0c8', 'c57258': 'a3c2d6', 'f31433': '3fe0ff'}),
    # Black and gold suit: steals the item in hand and runs away.
    'voleur': ('coureur', {
        'cf2437': '2b2b33', '83182e': '15151b', '60162b': '0c0c10', 'f84a47': '4a4a56',
        '167953': 'c9a227', '34b975': 'f0d470'}),
    # Orange work suit with grey trim: breaks barricades.
    'demolisseur': ('colosse', {
        '584383': 'c56a1c', '30284d': '7a3d10', '231937': '4a2408', '8965b6': 'e89a4a',
        'be2036': '5a5a5a', 'fb413e': '9a9a9a'}),
    # Corrupted Santa: red suit, white beard, pale skin, red eyes kept.
    'perenoel': ('colosse', {
        '584383': 'c8102e', '30284d': '7a0a1d', '231937': '4a0712', '8965b6': 'e8384f',
        'be2036': '1d1a1a', 'fb413e': '3a3434',
        '46323c': 'e6e6e6', '795361': 'ffffff',
        'e69970': 'd2a898', 'ab5325': 'a07868', 'c57258': 'b88a7a'}),
}
LAYERS = ('textures/item', 'textures/entity/equipment/humanoid', 'textures/entity/equipment/humanoid_leggings')

def hexrgb(h): return tuple(int(h[i:i+2], 16) for i in (0, 2, 4))

for new, (base, swap) in SKINS.items():
    table = {hexrgb(k): hexrgb(v) for k, v in swap.items()}
    for layer in LAYERS:
        w, h, px = minipng.read(f'{A}/{layer}/{base}.png')
        missing = {k for k in table if not any(p[:3] == k for p in px)}
        out = [table.get(p[:3], p[:3]) + (p[3],) if p[3] else p for p in px]
        minipng.write(f'{A}/{layer}/{new}.png', w, h, out)
    model = json.load(open(f'{A}/models/item/{base}.json', encoding='utf-8-sig'))
    model['textures'] = {'particle': f'noel:item/{new}', 'skin': f'noel:item/{new}'}
    json.dump(model, open(f'{A}/models/item/{new}.json', 'w', encoding='utf-8', newline='\n'), indent=2)
    json.dump({'model': {'model': f'noel:item/{new}', 'type': 'minecraft:model'}},
              open(f'{A}/items/{new}.json', 'w', encoding='utf-8', newline='\n'), indent=2)
    layer = [{'texture': f'noel:{new}'}]
    json.dump({'layers': {'humanoid': layer, 'humanoid_leggings': layer}},
              open(f'{A}/equipment/{new}.json', 'w', encoding='utf-8', newline='\n'), indent=2)
    print(new, 'from', base, '| colours absent from the item texture:', sorted('%02x%02x%02x' % c for c in missing) or 'none')
