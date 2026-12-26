# SPDX-License-Identifier: GPL-2.0-or-later
import hashlib
import json
from pathlib import Path
import runpy
import tempfile

here = Path(__file__).resolve().parent
assemble = runpy.run_path(str(here / "import.py"))["assemble"]
manifest = json.loads((here / "checksums.json").read_bytes())
assert {p[10:] for p in manifest if p.startswith("libraries/")} == set(
    (here.parent / "libraries.txt").read_text().splitlines())
with tempfile.TemporaryDirectory() as tmp:
    src = Path(tmp) / "src"
    target = Path(tmp) / "out"
    sha = hashlib.sha1(b"test").hexdigest()
    obj = Path("assets/objects") / sha[:2] / sha
    (src / obj).parent.mkdir(parents=True)
    (src / obj).write_bytes(b"test")
    name = "assets/indexes/1.16.json"
    (src / name).parent.mkdir()
    (src / name).write_text(json.dumps({"objects": {"a": {"hash": sha}, "b": {"hash": sha}}}))
    (src / "launcher_accounts.json").write_text("excluded")
    pinned = {name: hashlib.sha1((src / name).read_bytes()).hexdigest()}
    assemble(src, target, pinned)
    assert (target / obj).read_bytes() == b"test"
    assert not (target / "launcher_accounts.json").exists()
    (src / obj).write_bytes(b"bad")
    for case in ("corrupt", "missing"):
        try:
            assemble(src, Path(tmp) / case, pinned)
        except ValueError:
            pass
        else:
            raise AssertionError(case)
        (src / obj).unlink(missing_ok=True)
print("Import tests passed")
