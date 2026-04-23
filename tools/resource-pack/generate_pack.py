#!/usr/bin/env python3
"""
Generate the Walhalla resource pack weapon assets.

Produces:
  - assets/minecraft/models/item/<base>.json  (overrides per vanilla base material)
  - assets/walhalla/models/item/weapon_<id>.json  (per-weapon model)
  - assets/walhalla/textures/item/weapon_<id>.png (16x16 placeholder, unique color)
  - pack.png  (16x16 placeholder)

Reads the CMD mapping from WalhallaWeapons/src/main/resources/weapon_cmd.yml
and the weapon -> base material pairing from the table embedded below
(mirroring WeaponRegistry.java).

Pure stdlib — zero external deps. PNGs are encoded by hand (struct + zlib + CRC32).
"""

from __future__ import annotations

import hashlib
import json
import struct
import sys
import zlib
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
PACK_ROOT = REPO_ROOT / "resource-pack" / "walhalla-pack"
CMD_YML   = REPO_ROOT / "WalhallaMMO" / "WalhallaWeapons" / "src" / "main" / "resources" / "weapon_cmd.yml"

# Mapping weapon_id -> (vanilla_base_material, parent_model, layer0_texture)
# vanilla_base_material is the file name under assets/minecraft/models/item/
# Parent + layer0 mirror the vanilla default so the override still renders
# correctly for non-custom items.
WEAPON_BASE = {
    # Swords
    "iron_longsword":    ("iron_sword",      "item/handheld",       "item/iron_sword"),
    "steel_blade":       ("iron_sword",      "item/handheld",       "item/iron_sword"),
    "crimson_edge":      ("diamond_sword",   "item/handheld",       "item/diamond_sword"),
    "soul_reaper":       ("diamond_sword",   "item/handheld",       "item/diamond_sword"),
    "valkyrie_fang":     ("netherite_sword", "item/handheld",       "item/netherite_sword"),
    # Axes
    "iron_hatchet":      ("iron_axe",        "item/handheld",       "item/iron_axe"),
    "war_cleaver":       ("iron_axe",        "item/handheld",       "item/iron_axe"),
    "executioner_axe":   ("diamond_axe",     "item/handheld",       "item/diamond_axe"),
    "berserker_cleaver": ("diamond_axe",     "item/handheld",       "item/diamond_axe"),
    "ragnarok_axe":      ("netherite_axe",   "item/handheld",       "item/netherite_axe"),
    # Hammers (vanilla Mace)
    "stone_maul":        ("mace",            "item/handheld_mace",  "item/mace"),
    "iron_warhammer":    ("mace",            "item/handheld_mace",  "item/mace"),
    "stonecrusher":      ("mace",            "item/handheld_mace",  "item/mace"),
    "guardian_bulwark":  ("mace",            "item/handheld_mace",  "item/mace"),
    "mjolnir":           ("mace",            "item/handheld_mace",  "item/mace"),
    # Bows / Crossbow
    "hunters_bow":       ("bow",             "item/generated",      "item/bow"),
    "recurve_bow":       ("bow",             "item/generated",      "item/bow"),
    "shadowshot":        ("bow",             "item/generated",      "item/bow"),
    "phantom_crossbow":  ("crossbow",        "item/generated",      "item/crossbow_standby"),
    "yggdrasil_bow":     ("bow",             "item/generated",      "item/bow"),
    # Staves (Blaze Rod)
    "apprentice_staff":  ("blaze_rod",       "item/handheld",       "item/blaze_rod"),
    "channeling_rod":    ("blaze_rod",       "item/handheld",       "item/blaze_rod"),
    "arcane_focus":      ("blaze_rod",       "item/handheld",       "item/blaze_rod"),
    "void_scepter":      ("blaze_rod",       "item/handheld",       "item/blaze_rod"),
    "staff_of_ymir":     ("blaze_rod",       "item/handheld",       "item/blaze_rod"),
}


def parse_weapon_cmd(path: Path) -> dict[str, int]:
    """Minimal parser for weapon_cmd.yml (pure stdlib, no pyyaml)."""
    mapping: dict[str, int] = {}
    in_section = False
    with path.open("r", encoding="utf-8") as fh:
        for raw in fh:
            line = raw.rstrip("\n")
            stripped = line.strip()
            if not stripped or stripped.startswith("#"):
                continue
            if stripped.startswith("weapons:"):
                in_section = True
                continue
            if not in_section:
                continue
            if not line.startswith((" ", "\t")):
                in_section = False
                continue
            if ":" not in stripped:
                continue
            key, _, val = stripped.partition(":")
            try:
                mapping[key.strip().lower()] = int(val.strip())
            except ValueError:
                continue
    return mapping


# ── PNG writer (stdlib only) ─────────────────────────────────────────────

def _png_chunk(tag: bytes, data: bytes) -> bytes:
    crc = zlib.crc32(tag + data) & 0xFFFFFFFF
    return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)


def write_solid_png(path: Path, width: int, height: int, rgba: tuple[int, int, int, int]) -> None:
    """Write a solid-color RGBA PNG, stdlib only."""
    r, g, b, a = rgba
    signature = b"\x89PNG\r\n\x1a\n"
    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)  # 8-bit RGBA
    # Raw scanlines: filter byte 0 + RGBA*width per row
    row = bytes([0]) + bytes([r, g, b, a]) * width
    raw = row * height
    idat = zlib.compress(raw, 9)
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("wb") as fh:
        fh.write(signature)
        fh.write(_png_chunk(b"IHDR", ihdr))
        fh.write(_png_chunk(b"IDAT", idat))
        fh.write(_png_chunk(b"IEND", b""))


def color_for(weapon_id: str) -> tuple[int, int, int, int]:
    """Deterministic bright color per weapon id, alpha = 255."""
    h = hashlib.sha1(weapon_id.encode("utf-8")).digest()
    # Pull hue-ish components; keep each at least 80 so icons are visible on dark GUIs.
    r = 80 + (h[0] % 176)
    g = 80 + (h[1] % 176)
    b = 80 + (h[2] % 176)
    return (r, g, b, 255)


# ── Generation ────────────────────────────────────────────────────────────

def main() -> int:
    if not CMD_YML.exists():
        print(f"ERROR: {CMD_YML} not found", file=sys.stderr)
        return 1

    cmd_map = parse_weapon_cmd(CMD_YML)
    if len(cmd_map) != 25:
        print(f"WARNING: expected 25 weapons in weapon_cmd.yml, got {len(cmd_map)}", file=sys.stderr)

    missing = [wid for wid in cmd_map if wid not in WEAPON_BASE]
    unknown = [wid for wid in WEAPON_BASE if wid not in cmd_map]
    if missing:
        print(f"ERROR: weapons in YML without base mapping: {missing}", file=sys.stderr)
        return 1
    if unknown:
        print(f"ERROR: base-mapped weapons missing from YML: {unknown}", file=sys.stderr)
        return 1

    # 1. pack.png placeholder (16x16, solid deep blue)
    write_solid_png(PACK_ROOT / "pack.png", 16, 16, (28, 46, 96, 255))

    # 2. Per-weapon texture + model
    textures_dir = PACK_ROOT / "assets" / "walhalla" / "textures" / "item"
    models_dir   = PACK_ROOT / "assets" / "walhalla" / "models" / "item"
    textures_dir.mkdir(parents=True, exist_ok=True)
    models_dir.mkdir(parents=True, exist_ok=True)

    for wid in cmd_map:
        write_solid_png(textures_dir / f"weapon_{wid}.png", 16, 16, color_for(wid))
        model_json = {
            "parent": WEAPON_BASE[wid][1],
            "textures": {"layer0": f"walhalla:item/weapon_{wid}"},
        }
        (models_dir / f"weapon_{wid}.json").write_text(
            json.dumps(model_json, indent=2) + "\n", encoding="utf-8"
        )

    # 3. Override JSONs per base material
    overrides_dir = PACK_ROOT / "assets" / "minecraft" / "models" / "item"
    overrides_dir.mkdir(parents=True, exist_ok=True)

    by_base: dict[str, list[tuple[str, int, str, str]]] = {}
    for wid, (base, parent, layer0) in WEAPON_BASE.items():
        by_base.setdefault(base, []).append((wid, cmd_map[wid], parent, layer0))

    for base, entries in by_base.items():
        entries.sort(key=lambda e: e[1])  # stable ordering by CMD
        parent = entries[0][2]
        layer0 = entries[0][3]
        overrides = [
            {
                "predicate": {"custom_model_data": cmd},
                "model": f"walhalla:item/weapon_{wid}",
            }
            for (wid, cmd, _p, _l) in entries
        ]
        doc = {
            "parent": parent,
            "textures": {"layer0": layer0},
            "overrides": overrides,
        }
        (overrides_dir / f"{base}.json").write_text(
            json.dumps(doc, indent=2) + "\n", encoding="utf-8"
        )

    print(f"Generated resource pack under: {PACK_ROOT}")
    print(f"  Weapons: {len(cmd_map)}")
    print(f"  Base overrides: {len(by_base)}  ({', '.join(sorted(by_base))})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
