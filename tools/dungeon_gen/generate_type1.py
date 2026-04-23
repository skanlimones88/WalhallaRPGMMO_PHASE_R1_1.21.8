#!/usr/bin/env python3
"""
WalhallaMMO - Type 1 Dungeon Generator (v2)
Generates a Sponge Schematic v2 (.schem) for Type 1 contested dungeons.

Design principle: every room connects to the main path through FULL-WIDTH
openings at floor level. No narrow doorways. No floating geometry.

Outputs:
  <blueprints>/type1/<name>.schem           - the schematic
  <blueprints>/type1/<name>.spawns.yml      - spawn points companion
  <blueprints>/type1/<name>.floorplan.txt   - ASCII floor plan

No external dependencies. Writes raw gzipped NBT.
"""

import gzip
import random
import struct
import sys
from io import BytesIO
from pathlib import Path

# ===================== Config =====================
WIDTH = 48
HEIGHT = 16
LENGTH = 64
DATA_VERSION = 3953  # MC 1.21.0 - MC upgrades forward on paste

PALETTE_LIST = [
    "minecraft:air",
    "minecraft:cobblestone",
    "minecraft:stone_bricks",
    "minecraft:mossy_stone_bricks",
    "minecraft:cracked_stone_bricks",
    "minecraft:chiseled_stone_bricks",
    "minecraft:polished_andesite",
    "minecraft:oak_log[axis=y]",
    "minecraft:dark_oak_planks",
    "minecraft:oak_planks",
    "minecraft:torch",
    "minecraft:soul_lantern[hanging=false,waterlogged=false]",
    "minecraft:soul_fire",
    "minecraft:soul_sand",
    "minecraft:stone_brick_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]",
    "minecraft:stone_brick_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]",
    "minecraft:stone_brick_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]",
    "minecraft:stone_brick_stairs[facing=west,half=bottom,shape=straight,waterlogged=false]",
    "minecraft:bookshelf",
    "minecraft:cobweb",
    "minecraft:iron_bars[east=true,north=false,south=false,waterlogged=false,west=true]",
    "minecraft:soul_torch",
    "minecraft:stone_brick_wall",
]
P = {name: idx for idx, name in enumerate(PALETTE_LIST)}

ALIASES = {
    "air": "minecraft:air",
    "cobble": "minecraft:cobblestone",
    "stone": "minecraft:stone_bricks",
    "mossy": "minecraft:mossy_stone_bricks",
    "cracked": "minecraft:cracked_stone_bricks",
    "chiseled": "minecraft:chiseled_stone_bricks",
    "andesite": "minecraft:polished_andesite",
    "log": "minecraft:oak_log[axis=y]",
    "dark_planks": "minecraft:dark_oak_planks",
    "planks": "minecraft:oak_planks",
    "torch": "minecraft:torch",
    "lantern": "minecraft:soul_lantern[hanging=false,waterlogged=false]",
    "soul_fire": "minecraft:soul_fire",
    "soul_sand": "minecraft:soul_sand",
    "stairs_s": "minecraft:stone_brick_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]",
    "stairs_n": "minecraft:stone_brick_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]",
    "stairs_e": "minecraft:stone_brick_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]",
    "stairs_w": "minecraft:stone_brick_stairs[facing=west,half=bottom,shape=straight,waterlogged=false]",
    "bookshelf": "minecraft:bookshelf",
    "cobweb": "minecraft:cobweb",
    "bars": "minecraft:iron_bars[east=true,north=false,south=false,waterlogged=false,west=true]",
    "soul_torch": "minecraft:soul_torch",
    "wall": "minecraft:stone_brick_wall",
}
def B(a): return P[ALIASES[a]]


# ===================== Grid =====================
def make_grid():
    return [[[P["minecraft:air"]] * LENGTH for _ in range(HEIGHT)] for _ in range(WIDTH)]


def fill_box(g, x1, y1, z1, x2, y2, z2, bid):
    for x in range(min(x1, x2), max(x1, x2) + 1):
        for y in range(min(y1, y2), max(y1, y2) + 1):
            for z in range(min(z1, z2), max(z1, z2) + 1):
                if 0 <= x < WIDTH and 0 <= y < HEIGHT and 0 <= z < LENGTH:
                    g[x][y][z] = bid


def set_block(g, x, y, z, bid):
    if 0 <= x < WIDTH and 0 <= y < HEIGHT and 0 <= z < LENGTH:
        g[x][y][z] = bid


def hollow_rectangle_frame(g, x1, y, z1, x2, z2, bid):
    """Place bid on the rectangular outline at y."""
    for x in range(x1, x2 + 1):
        set_block(g, x, y, z1, bid)
        set_block(g, x, y, z2, bid)
    for z in range(z1, z2 + 1):
        set_block(g, x1, y, z, bid)
        set_block(g, x2, y, z, bid)


# ===================== Design =====================
#
# Z-axis layout (south -> north):
#   0..2    Facade           (entry archway, x=20..27)
#   3..14   Grand Atrium     (x=14..33, tall vaulted hall with 4 pillars)
#   15..20  Choke corridor   (x=21..26, narrow hallway with torches)
#   21..34  Central Hub      (x=14..33, with side vaults bulging east/west)
#   21..30  + W Vault        (x=3..13) fully open into hub
#   21..30  + E Vault        (x=34..44) fully open into hub
#   35..46  Ossuary corridor (x=21..26, niches with sarcophagi)
#   47..63  Throne Hall      (x=6..41, 12 tall, massive, dais at north)
#
# Y-axis:
#   0       foundation (cobble)
#   1       floor (stone_bricks + andesite accents)
#   2..     playable air
#   top     ceiling stone, with dark_planks beams where appropriate
#
# Connection invariant: every room opens to the main path at floor level
# with no thin walls between carved spaces.

ROOMS = {
    # name:             (x1, y1, z1, x2, y2, z2)
    "facade":           (20, 2, 0,  27, 6, 2),
    "atrium":           (14, 2, 3,  33, 11, 14),
    "choke":            (21, 2, 15, 26, 6, 20),
    "hub":              (14, 2, 21, 33, 9, 34),
    "west_vault":       (3,  2, 21, 13, 9, 30),
    "east_vault":       (34, 2, 21, 44, 9, 30),
    "ossuary":          (21, 2, 35, 26, 6, 46),
    "throne_hall":      (6,  2, 47, 41, 13, 63),
}


def build_dungeon():
    rng = random.Random(4242)
    g = make_grid()

    # --- Solid mass ---
    fill_box(g, 0, 0, 0, WIDTH - 1, 0, LENGTH - 1, B("cobble"))
    fill_box(g, 0, 1, 0, WIDTH - 1, HEIGHT - 1, LENGTH - 1, B("stone"))

    # Weathering on stone before carving
    for x in range(WIDTH):
        for y in range(1, HEIGHT):
            for z in range(LENGTH):
                if g[x][y][z] == B("stone"):
                    r = rng.random()
                    if r < 0.08:
                        g[x][y][z] = B("mossy")
                    elif r < 0.12:
                        g[x][y][z] = B("cracked")

    # --- Carve all rooms ---
    for name, box in ROOMS.items():
        fill_box(g, *box, B("air"))

    # --- Floor restoration: every carved room needs a floor at y=1 ---
    # (carve overwrote y=2+ which is fine; y=1 is already floor stone)
    # Add andesite patterns:
    # Atrium: checker floor
    for x in range(14, 34):
        for z in range(3, 15):
            if (x + z) % 2 == 0:
                set_block(g, x, 1, z, B("andesite"))

    # Hub: circular-ish andesite ring
    cx, cz = 23, 27
    for x in range(14, 34):
        for z in range(21, 35):
            dx, dz = x - cx, z - cz
            d2 = dx * dx + dz * dz
            if 24 <= d2 <= 42:
                set_block(g, x, 1, z, B("andesite"))

    # Throne hall: processional banded floor
    for x in range(6, 42):
        for z in range(47, 64):
            if z % 4 == 0:
                set_block(g, x, 1, z, B("andesite"))
            elif z % 4 == 2 and (x % 6 == 0):
                set_block(g, x, 1, z, B("chiseled"))

    # Throne hall center runner (red carpet substitute: andesite band)
    for z in range(47, 64):
        set_block(g, 23, 1, z, B("andesite"))
        set_block(g, 24, 1, z, B("andesite"))

    # --- Facade decorations ---
    # Arch posts and lintel
    for y in range(2, 6):
        set_block(g, 19, y, 0, B("chiseled"))
        set_block(g, 28, y, 0, B("chiseled"))
    for x in range(19, 29):
        set_block(g, x, 6, 0, B("chiseled"))
    # Flanking soul torches
    set_block(g, 19, 5, 1, B("soul_torch"))
    set_block(g, 28, 5, 1, B("soul_torch"))

    # --- Atrium pillars and beams ---
    for (px, pz) in [(16, 5), (31, 5), (16, 12), (31, 12)]:
        for y in range(2, 11):
            set_block(g, px, y, pz, B("log"))
        # capital
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                set_block(g, px + dx, 11, pz + dz, B("dark_planks"))
    # Ceiling beams every 3 z
    for z in range(5, 14, 3):
        for x in range(14, 34):
            set_block(g, x, 11, z, B("dark_planks"))
    # Atrium torches on walls
    for z in (4, 7, 10, 13):
        set_block(g, 14, 5, z, B("torch"))
        set_block(g, 33, 5, z, B("torch"))
    # Atrium altar at north wall (z=13-14)
    fill_box(g, 22, 2, 13, 25, 2, 14, B("chiseled"))
    set_block(g, 23, 3, 14, B("soul_sand"))
    set_block(g, 24, 3, 14, B("soul_sand"))
    set_block(g, 23, 4, 14, B("soul_fire"))
    set_block(g, 24, 4, 14, B("soul_fire"))

    # --- Choke corridor ---
    # Wall torches every 2 z
    for z in range(16, 20):
        if z % 2 == 0:
            set_block(g, 21, 4, z, B("torch"))
            set_block(g, 26, 4, z, B("torch"))
    # Chiseled lintel at both ends
    for x in range(21, 27):
        set_block(g, x, 6, 15, B("chiseled"))
        set_block(g, x, 6, 20, B("chiseled"))

    # --- Central Hub ---
    # 4 pillars arranged in a square
    for (px, pz) in [(17, 24), (30, 24), (17, 31), (30, 31)]:
        for y in range(2, 9):
            set_block(g, px, y, pz, B("log"))
        set_block(g, px, 9, pz, B("dark_planks"))
    # Center medallion
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            set_block(g, 23 + dx, 1, 27 + dz, B("chiseled"))
    set_block(g, 23, 1, 27, B("soul_sand"))
    set_block(g, 24, 1, 27, B("soul_sand"))
    # Overhead lanterns
    set_block(g, 23, 8, 27, B("lantern"))
    set_block(g, 24, 8, 27, B("lantern"))
    # Ceiling beams
    for z in (22, 26, 30, 33):
        for x in range(14, 34):
            set_block(g, x, 9, z, B("dark_planks"))

    # --- West Vault (library) ---
    # Bookshelf walls
    for z in range(22, 30):
        for y in range(2, 5):
            set_block(g, 3, y, z, B("bookshelf"))
    for x in range(3, 13):
        for y in range(2, 5):
            if x % 2 == 0:
                set_block(g, x, y, 21, B("bookshelf"))
                set_block(g, x, y, 30, B("bookshelf"))
    # Reading table
    fill_box(g, 7, 2, 25, 9, 2, 26, B("dark_planks"))
    set_block(g, 8, 3, 25, B("torch"))
    # Lanterns
    set_block(g, 5, 8, 25, B("lantern"))
    set_block(g, 11, 8, 25, B("lantern"))
    # Cobwebs in corners
    for c in [(3, 8, 21), (3, 8, 30), (12, 8, 21)]:
        set_block(g, *c, B("cobweb"))

    # --- East Vault (armory) ---
    # Weapon racks (oak_log vertical) against east wall
    for z in range(22, 30):
        if z % 2 == 0:
            for y in range(2, 5):
                set_block(g, 44, y, z, B("log"))
    # Central table
    fill_box(g, 38, 2, 25, 41, 2, 26, B("dark_planks"))
    # Torches along walls
    for z in (22, 26, 30):
        set_block(g, 34, 5, z, B("torch"))
    set_block(g, 44, 5, 22, B("torch"))
    set_block(g, 44, 5, 30, B("torch"))
    # Lanterns
    set_block(g, 37, 8, 26, B("lantern"))
    set_block(g, 42, 8, 26, B("lantern"))
    # Decorative chiseled trophy
    set_block(g, 39, 3, 29, B("chiseled"))
    set_block(g, 40, 3, 29, B("chiseled"))

    # --- Transition lintels between rooms (visual quality) ---
    # Atrium -> Choke (z=14..15): atrium ceiling y=11, choke ceiling y=6. Add chiseled banner drop.
    for x in range(21, 27):
        for y in range(7, 11):
            set_block(g, x, y, 14, B("chiseled"))
    # Choke -> Hub (z=20..21): choke ceiling y=6, hub ceiling y=9. Banner at hub side.
    for x in range(21, 27):
        for y in range(7, 9):
            set_block(g, x, y, 21, B("chiseled"))
    # Hub -> Ossuary (z=34..35): hub y=9, ossuary y=6. Banner at ossuary side.
    for x in range(21, 27):
        for y in range(7, 9):
            set_block(g, x, y, 34, B("chiseled"))
    # Ossuary -> Throne (z=46..47): ossuary y=6, throne y=13. Banner at throne side.
    for x in range(21, 27):
        for y in range(7, 13):
            set_block(g, x, y, 46, B("chiseled"))
    # Side shoulders of the throne hall entry (solid stone above ossuary entry framing)
    for x in range(6, 21):
        for y in range(7, 13):
            set_block(g, x, y, 46, B("stone"))
    for x in range(27, 42):
        for y in range(7, 13):
            set_block(g, x, y, 46, B("stone"))

    # --- Ossuary corridor ---
    # Carve side niches (sarcophagi) every 3 z, both walls
    for nz in range(36, 46, 3):
        # West niche
        fill_box(g, 19, 2, nz, 20, 3, nz + 1, B("air"))
        fill_box(g, 19, 2, nz, 20, 2, nz + 1, B("chiseled"))  # sarcophagus slab
        set_block(g, 19, 3, nz, B("cobweb"))
        # East niche
        fill_box(g, 27, 2, nz, 28, 3, nz + 1, B("air"))
        fill_box(g, 27, 2, nz, 28, 2, nz + 1, B("chiseled"))
        set_block(g, 28, 3, nz + 1, B("cobweb"))
    # Ceiling lanterns
    for z in (37, 41, 45):
        set_block(g, 23, 6, z, B("lantern"))
        set_block(g, 24, 6, z, B("lantern"))

    # --- Throne Hall ---
    # Grand columns: 2 rows, 4 per row, oak_log massive
    for pz in (50, 54, 58, 61):
        for px in (10, 37):
            for y in range(2, 13):
                set_block(g, px, y, pz, B("log"))
            # Capital crown
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    set_block(g, px + dx, 13, pz + dz, B("dark_planks"))

    # Ceiling beam grid
    for z in range(48, 64, 4):
        for x in range(6, 42):
            set_block(g, x, 13, z, B("dark_planks"))
    for x in range(8, 41, 8):
        for z in range(47, 64):
            set_block(g, x, 13, z, B("dark_planks"))

    # Wall torches along both sides
    for z in range(48, 63, 3):
        set_block(g, 6, 6, z, B("torch"))
        set_block(g, 41, 6, z, B("torch"))

    # Wall-mounted lanterns (soul)
    for z in (49, 53, 57, 61):
        set_block(g, 6, 10, z, B("lantern"))
        set_block(g, 41, 10, z, B("lantern"))

    # Side alcoves framed with chiseled blocks (decorative)
    for z in (51, 57):
        for y in range(2, 6):
            set_block(g, 7, y, z, B("chiseled"))
            set_block(g, 40, y, z, B("chiseled"))

    # --- Throne dais (ascending steps to the throne) ---
    # Step 1 (wider)
    fill_box(g, 14, 2, 58, 33, 2, 60, B("chiseled"))
    # Step 2
    fill_box(g, 16, 3, 59, 31, 3, 61, B("chiseled"))
    # Step 3
    fill_box(g, 18, 4, 60, 29, 4, 62, B("chiseled"))
    # Platform (throne floor)
    fill_box(g, 20, 5, 60, 27, 5, 63, B("chiseled"))

    # Stair faces (south-facing) at each step
    for x in range(14, 34):
        set_block(g, x, 2, 57, B("stairs_s"))
    for x in range(16, 32):
        set_block(g, x, 3, 58, B("stairs_s"))
    for x in range(18, 30):
        set_block(g, x, 4, 59, B("stairs_s"))
    for x in range(20, 28):
        set_block(g, x, 5, 59, B("stairs_s"))

    # Throne itself
    set_block(g, 23, 6, 62, B("dark_planks"))
    set_block(g, 24, 6, 62, B("dark_planks"))
    # Throne back
    for y in range(7, 11):
        set_block(g, 23, y, 63, B("dark_planks"))
        set_block(g, 24, y, 63, B("dark_planks"))
    # Armrests / wings
    for y in range(6, 9):
        set_block(g, 22, y, 63, B("chiseled"))
        set_block(g, 25, y, 63, B("chiseled"))
    set_block(g, 22, 6, 62, B("chiseled"))
    set_block(g, 25, 6, 62, B("chiseled"))

    # Braziers flanking throne
    for bx in (20, 27):
        set_block(g, bx, 6, 62, B("soul_sand"))
        set_block(g, bx, 7, 62, B("soul_fire"))

    # Banner-like soul torches above throne
    set_block(g, 23, 10, 63, B("soul_torch"))
    set_block(g, 24, 10, 63, B("soul_torch"))

    # --- Final ambience: scattered cobwebs in dark corners, cracked patches ---
    cobweb_spots = [
        (14, 10, 3), (33, 10, 3), (14, 10, 14), (33, 10, 14),
        (3, 8, 22), (44, 8, 22), (3, 8, 29), (44, 8, 29),
        (21, 5, 35), (26, 5, 46),
        (6, 12, 47), (41, 12, 47), (6, 12, 63), (41, 12, 63),
    ]
    for c in cobweb_spots:
        set_block(g, *c, B("cobweb"))

    return g


# ===================== NBT Writer =====================
def write_nbt(buf, grid):
    w = buf.write

    def s_short(n):
        w(struct.pack('>H', len(n.encode('utf-8'))))
        w(n.encode('utf-8'))

    def tag(tid, name):
        w(bytes([tid]))
        s_short(name)

    def ti(name, v): tag(3, name); w(struct.pack('>i', v))
    def tsh(name, v): tag(2, name); w(struct.pack('>h', v))

    tag(10, "Schematic")
    ti("Version", 2)
    ti("DataVersion", DATA_VERSION)
    tsh("Width", WIDTH)
    tsh("Height", HEIGHT)
    tsh("Length", LENGTH)

    tag(11, "Offset")
    w(struct.pack('>i', 3))
    w(struct.pack('>i', 0))
    w(struct.pack('>i', 0))
    w(struct.pack('>i', 0))

    tag(10, "Metadata")
    ti("WEOffsetX", 0)
    ti("WEOffsetY", 0)
    ti("WEOffsetZ", 0)
    w(b'\x00')

    tag(10, "Palette")
    for block_state, block_id in P.items():
        ti(block_state, block_id)
    w(b'\x00')

    ti("PaletteMax", len(P))

    block_data = bytearray()
    for y in range(HEIGHT):
        for z in range(LENGTH):
            for x in range(WIDTH):
                v = grid[x][y][z]
                while True:
                    if (v & ~0x7F) == 0:
                        block_data.append(v & 0x7F)
                        break
                    block_data.append((v & 0x7F) | 0x80)
                    v >>= 7

    tag(7, "BlockData")
    w(struct.pack('>i', len(block_data)))
    w(bytes(block_data))

    tag(9, "BlockEntities")
    w(struct.pack('>b', 10))
    w(struct.pack('>i', 0))

    w(b'\x00')


# ===================== ASCII floorplan =====================
def ascii_floorplan(grid, y=2):
    legend = {
        B("air"): ".", B("stone"): "#", B("mossy"): "m", B("cracked"): "c",
        B("chiseled"): "H", B("cobble"): "C", B("andesite"): "a",
        B("log"): "O", B("dark_planks"): "D", B("planks"): "P",
        B("torch"): "t", B("lantern"): "L", B("soul_fire"): "F",
        B("soul_sand"): "s", B("stairs_s"): "v", B("stairs_n"): "^",
        B("stairs_e"): ">", B("stairs_w"): "<", B("bookshelf"): "b",
        B("cobweb"): "w", B("soul_torch"): "T", B("wall"): "|",
    }
    lines = [f"Floorplan at y={y} (N at bottom, S at top)"]
    for z in range(LENGTH):
        row = []
        for x in range(WIDTH):
            bid = grid[x][y][z]
            row.append(legend.get(bid, "?"))
        lines.append("".join(row))
    return "\n".join(lines)


# ===================== Spawn Points =====================
SPAWNS_YML_TEMPLATE = """# Spawn points for {name}
# Coordinates relative to schematic origin (min corner = 0,0,0).
# Plugin adds these to paste origin for world coords.
# Generated by tools/dungeon_gen/generate_type1.py (v2)

dungeon:
  id: {name}
  display-name: "{display}"
  type: CONTESTED
  size:
    width: {w}
    height: {h}
    length: {l}

  entry:
    x: 23.5
    y: 2.0
    z: 1.5
    yaw: 0.0
    pitch: 0.0

  boss:
    id: jarl_bjorn
    x: 23.5
    y: 6.0
    z: 61.5
    yaw: 180.0
    pitch: 0.0

  mobs:
    - wave: atrium
      entries:
        - {{type: SKELETON, x: 17, y: 2, z: 8}}
        - {{type: SKELETON, x: 30, y: 2, z: 8}}
        - {{type: ZOMBIE, x: 23, y: 2, z: 11}}

    - wave: west_vault
      entries:
        - {{type: STRAY, x: 8, y: 2, z: 25}}
        - {{type: STRAY, x: 11, y: 2, z: 27}}

    - wave: east_vault
      entries:
        - {{type: WITHER_SKELETON, x: 38, y: 2, z: 26}}
        - {{type: HUSK, x: 42, y: 2, z: 26}}

    - wave: hub
      entries:
        - {{type: ZOMBIE, x: 20, y: 2, z: 27}}
        - {{type: ZOMBIE, x: 27, y: 2, z: 27}}
        - {{type: SPIDER, x: 23, y: 2, z: 30}}

    - wave: ossuary
      entries:
        - {{type: SKELETON, x: 22, y: 2, z: 38}}
        - {{type: SKELETON, x: 25, y: 2, z: 41}}
        - {{type: HUSK, x: 23, y: 2, z: 44}}

    - wave: throne_hall_approach
      entries:
        - {{type: ZOMBIE, x: 12, y: 2, z: 50}}
        - {{type: ZOMBIE, x: 35, y: 2, z: 50}}
        - {{type: SPIDER, x: 23, y: 2, z: 52}}
        - {{type: WITHER_SKELETON, x: 18, y: 2, z: 55}}
        - {{type: WITHER_SKELETON, x: 29, y: 2, z: 55}}

  loot_chests:
    - {{x: 8, y: 2, z: 26, tier: minor}}      # west vault reading table
    - {{x: 40, y: 2, z: 26, tier: minor}}     # east vault armory
    - {{x: 23, y: 4, z: 44, tier: medium}}    # ossuary north niche
    - {{x: 23, y: 6, z: 63, tier: boss}}      # behind throne

  triggers:
    - name: hub_entry
      box: [14, 2, 21, 33, 9, 22]
      spawn_wave: hub

    - name: vault_west
      box: [3, 2, 21, 13, 9, 30]
      spawn_wave: west_vault

    - name: vault_east
      box: [34, 2, 21, 44, 9, 30]
      spawn_wave: east_vault

    - name: ossuary_entry
      box: [21, 2, 35, 26, 6, 37]
      spawn_wave: ossuary

    - name: throne_approach
      box: [6, 2, 47, 41, 13, 49]
      spawn_wave: throne_hall_approach

    - name: boss_activate
      box: [18, 2, 55, 29, 13, 60]
      spawn_boss: true
"""


# ===================== Main =====================
def main():
    name = "hollow_crypt_bjorn"
    display = "The Hollow Crypt of Bjorn"

    default_out = Path(r"C:\WalhallaFreshTest\server\plugins\WalhallaDungeons\blueprints\type1")
    out_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else default_out
    out_dir.mkdir(parents=True, exist_ok=True)

    schem_path = out_dir / f"{name}.schem"
    yml_path = out_dir / f"{name}.spawns.yml"
    floor_path = out_dir / f"{name}.floorplan.txt"

    grid = build_dungeon()

    buf = BytesIO()
    write_nbt(buf, grid)
    raw = buf.getvalue()

    with gzip.open(schem_path, 'wb', compresslevel=6) as f:
        f.write(raw)

    yml = SPAWNS_YML_TEMPLATE.format(
        name=name, display=display,
        w=WIDTH, h=HEIGHT, l=LENGTH
    )
    yml_path.write_text(yml, encoding='utf-8')

    plan_lines = [
        ascii_floorplan(grid, y=2),
        "",
        ascii_floorplan(grid, y=5),
    ]
    floor_path.write_text("\n\n".join(plan_lines), encoding='utf-8')

    print(f"[OK] schematic  -> {schem_path} ({schem_path.stat().st_size} bytes)")
    print(f"[OK] spawns yml -> {yml_path}")
    print(f"[OK] floorplan  -> {floor_path}")
    print(f"     dims {WIDTH}x{HEIGHT}x{LENGTH} blocks = {WIDTH*HEIGHT*LENGTH} total")
    print(f"     raw NBT size {len(raw)} bytes")


if __name__ == "__main__":
    main()
