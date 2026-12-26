# SPDX-License-Identifier: GPL-2.0-or-later
"""Import only files referenced by the pinned vanilla manifest and asset index."""
import hashlib
import json
from pathlib import Path
import re
import sys


def copy_verified(src, dst, relative, expected):
    if not re.fullmatch("[a-f0-9]{40}", expected):
        raise ValueError("Invalid digest")
    path = src / relative
    if not path.resolve().is_relative_to(src.resolve()) or not path.is_file():
        raise ValueError(f"Missing or unsafe input: {relative}")
    target = dst / relative
    target.parent.mkdir(parents=True, exist_ok=True)
    digest = hashlib.sha1()
    with path.open("rb") as inp, target.open("xb") as out:
        for block in iter(lambda: inp.read(1024 * 1024), b""):
            digest.update(block)
            out.write(block)
    if digest.hexdigest() != expected:
        target.unlink()
        raise ValueError(f"Checksum mismatch: {relative}")


def assemble(src, dst, manifest):
    for name, sha in manifest.items():
        copy_verified(src, dst, name, sha)
    index = json.loads((dst / "assets/indexes/1.16.json").read_bytes())
    hashes = {obj["hash"] for obj in index["objects"].values()}
    for sha in sorted(hashes):
        copy_verified(src, dst, f"assets/objects/{sha[:2]}/{sha}", sha)
    print(f"Verified {len(manifest)} pinned files and {len(hashes)} asset objects")


if __name__ == "__main__":
    assemble(Path(sys.argv[1]), Path(sys.argv[2]),
             json.loads(Path(__file__).with_name("checksums.json").read_bytes()))
