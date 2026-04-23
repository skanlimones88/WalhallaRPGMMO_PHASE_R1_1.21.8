#!/usr/bin/env python3
"""
Zip and hash the Walhalla resource pack.

Usage:
  python -B -X utf8 tools/resource-pack/build_pack.py

Outputs:
  resource-pack/walhalla-pack.zip  (deterministic ordering)

Prints the zip path, size (bytes + human-readable) and SHA-1 hex digest.
Stdlib only.
"""

from __future__ import annotations

import hashlib
import sys
import zipfile
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
PACK_DIR  = REPO_ROOT / "resource-pack" / "walhalla-pack"
ZIP_OUT   = REPO_ROOT / "resource-pack" / "walhalla-pack.zip"


def human(n: int) -> str:
    step = 1024.0
    for unit in ("B", "KiB", "MiB", "GiB"):
        if n < step:
            return f"{n:.2f} {unit}" if unit != "B" else f"{n} {unit}"
        n /= step
    return f"{n:.2f} TiB"


def main() -> int:
    if not PACK_DIR.is_dir():
        print(f"ERROR: pack directory not found: {PACK_DIR}", file=sys.stderr)
        return 1

    # Collect files deterministically.
    files = sorted(p for p in PACK_DIR.rglob("*") if p.is_file())
    if not files:
        print(f"ERROR: no files under {PACK_DIR}", file=sys.stderr)
        return 1

    ZIP_OUT.parent.mkdir(parents=True, exist_ok=True)
    if ZIP_OUT.exists():
        ZIP_OUT.unlink()

    with zipfile.ZipFile(ZIP_OUT, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        for f in files:
            arc = f.relative_to(PACK_DIR).as_posix()
            # Fixed timestamp so the zip is byte-stable across runs.
            zi = zipfile.ZipInfo(filename=arc, date_time=(1980, 1, 1, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            zi.external_attr = (0o644 & 0xFFFF) << 16
            zf.writestr(zi, f.read_bytes())

    data = ZIP_OUT.read_bytes()
    size = len(data)
    sha1 = hashlib.sha1(data).hexdigest()

    print(f"zip:   {ZIP_OUT}")
    print(f"size:  {size} bytes ({human(size)})")
    print(f"sha1:  {sha1}")
    print(f"files: {len(files)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
