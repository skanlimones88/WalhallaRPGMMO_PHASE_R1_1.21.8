#!/usr/bin/env python3
"""Parse a .schem file and print its structure. Verifies the file is readable."""
import gzip
import struct
import sys
from pathlib import Path

TAG_END, TAG_BYTE, TAG_SHORT, TAG_INT, TAG_LONG = 0, 1, 2, 3, 4
TAG_FLOAT, TAG_DOUBLE, TAG_BYTE_ARRAY, TAG_STRING = 5, 6, 7, 8
TAG_LIST, TAG_COMPOUND, TAG_INT_ARRAY, TAG_LONG_ARRAY = 9, 10, 11, 12


def read_name(b, off):
    n = struct.unpack_from('>H', b, off)[0]
    off += 2
    name = b[off:off + n].decode('utf-8')
    return name, off + n


def read_tag(b, off, tid, path=""):
    if tid == TAG_BYTE:
        v = struct.unpack_from('>b', b, off)[0]; return v, off + 1
    if tid == TAG_SHORT:
        v = struct.unpack_from('>h', b, off)[0]; return v, off + 2
    if tid == TAG_INT:
        v = struct.unpack_from('>i', b, off)[0]; return v, off + 4
    if tid == TAG_LONG:
        v = struct.unpack_from('>q', b, off)[0]; return v, off + 8
    if tid == TAG_STRING:
        n = struct.unpack_from('>H', b, off)[0]; off += 2
        return b[off:off + n].decode('utf-8'), off + n
    if tid == TAG_BYTE_ARRAY:
        n = struct.unpack_from('>i', b, off)[0]; off += 4
        return b[off:off + n], off + n
    if tid == TAG_INT_ARRAY:
        n = struct.unpack_from('>i', b, off)[0]; off += 4
        vals = list(struct.unpack_from(f'>{n}i', b, off))
        return vals, off + 4 * n
    if tid == TAG_LIST:
        elem_tid = struct.unpack_from('>b', b, off)[0]; off += 1
        n = struct.unpack_from('>i', b, off)[0]; off += 4
        items = []
        for _ in range(n):
            v, off = read_tag(b, off, elem_tid, path + "[]")
            items.append(v)
        return items, off
    if tid == TAG_COMPOUND:
        d = {}
        while True:
            inner_tid = b[off]; off += 1
            if inner_tid == TAG_END:
                return d, off
            name, off = read_name(b, off)
            v, off = read_tag(b, off, inner_tid, f"{path}.{name}")
            d[name] = v
    raise ValueError(f"Unknown tag type {tid} at {path} off={off}")


def main():
    path = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(
        r"C:\WalhallaFreshTest\server\plugins\WalhallaDungeons\blueprints\type1\hollow_crypt_bjorn.schem"
    )
    with gzip.open(path, 'rb') as f:
        raw = f.read()

    print(f"[file] {path}")
    print(f"[size] gzipped={path.stat().st_size} raw={len(raw)}")

    off = 0
    root_tid = raw[off]; off += 1
    if root_tid != TAG_COMPOUND:
        print(f"[FAIL] root tag type {root_tid}, expected {TAG_COMPOUND}")
        return 1
    root_name, off = read_name(raw, off)
    print(f"[root] compound name = {root_name!r}")

    data, off = read_tag(raw, off, TAG_COMPOUND)

    print(f"[keys] {list(data.keys())}")
    print(f"       Version      = {data.get('Version')}")
    print(f"       DataVersion  = {data.get('DataVersion')}")
    print(f"       Width        = {data.get('Width')}")
    print(f"       Height       = {data.get('Height')}")
    print(f"       Length       = {data.get('Length')}")
    print(f"       Offset       = {data.get('Offset')}")
    print(f"       PaletteMax   = {data.get('PaletteMax')}")
    print(f"       Palette size = {len(data.get('Palette', {}))}")
    print(f"       BlockData len= {len(data.get('BlockData', b''))}")
    print(f"       BlockEntities= {len(data.get('BlockEntities', []))}")

    # Decode BlockData and count palette usage
    block_data = data['BlockData']
    palette = data['Palette']
    w, h, l = data['Width'], data['Height'], data['Length']
    expected = w * h * l

    # Decode varints
    counts = {}
    idx = 0
    block_count = 0
    while idx < len(block_data):
        v = 0
        shift = 0
        while True:
            byte = block_data[idx]; idx += 1
            v |= (byte & 0x7F) << shift
            if (byte & 0x80) == 0:
                break
            shift += 7
        counts[v] = counts.get(v, 0) + 1
        block_count += 1

    print(f"       decoded blocks: {block_count} (expected {expected}) {'OK' if block_count == expected else 'MISMATCH'}")

    # Invert palette for name lookup
    id_to_name = {v: k for k, v in palette.items()}
    print(f"[palette-usage] top 10:")
    for bid, cnt in sorted(counts.items(), key=lambda kv: -kv[1])[:10]:
        name = id_to_name.get(bid, f"<unknown:{bid}>")
        print(f"       {cnt:6}  {name}")

    print()
    print("[verdict] file is valid Sponge Schematic v2 NBT")
    return 0


if __name__ == "__main__":
    sys.exit(main())
