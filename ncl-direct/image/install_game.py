# SPDX-License-Identifier: GPL-2.0-or-later
"""Pinned vanilla 1.16.5 installer. No account credentials in download requests."""
from concurrent.futures import ThreadPoolExecutor, as_completed
import hashlib
import http.client
import json
import os
from pathlib import Path
import re
import ssl
import threading
import time

HERE = Path(__file__).resolve().parent
INDEX = "assets/indexes/1.16.json"
CLIENT = "versions/1.16.5/1.16.5.jar"
PINS = json.loads((HERE / "checksums.json").read_bytes())
LOCAL = threading.local()
TLS = ssl.create_default_context()


def location(name, sha):
    if name == CLIENT:
        return "piston-data.mojang.com", f"/v1/objects/{sha}/client.jar"
    if name == INDEX:
        return "piston-meta.mojang.com", f"/v1/packages/{sha}/1.16.json"
    if name.startswith("libraries/"):
        return "libraries.minecraft.net", "/" + name[len("libraries/"):]
    return "resources.download.minecraft.net", f"/{sha[:2]}/{sha}"


def fetch(name, sha, output):
    host, path = location(name, sha)
    connections = LOCAL.__dict__.setdefault("connections", {})
    conn = connections.get(host)
    if not conn:
        conn = http.client.HTTPSConnection(host, timeout=40, context=TLS)
        connections[host] = conn
    try:
        conn.request("GET", path, headers={"User-Agent": "NCL/1.16.5"})
        with conn.getresponse() as response:
            if response.status != 200:
                raise OSError(f"{host} HTTP {response.status}")
            size = 0
            while block := response.read(128 * 1024):
                size += len(block)
                if size > 128 * 1024 * 1024:
                    raise OSError("Oversized game file")
                output.write(block)
    except Exception:
        connections.pop(host).close()
        raise


def ensure(root, name, sha, get):
    dst = root / name
    if dst.is_file():
        with dst.open("rb") as stream:
            if hashlib.file_digest(stream, "sha1").hexdigest() == sha:
                return
    dst.parent.mkdir(parents=True, exist_ok=True)
    temp = dst.with_name(dst.name + ".part")
    for attempt in range(4):
        try:
            with temp.open("wb") as stream:
                get(name, sha, stream)
            with temp.open("rb") as stream:
                if hashlib.file_digest(stream, "sha1").hexdigest() != sha:
                    raise OSError("Checksum mismatch")
            os.replace(temp, dst)
            return
        except (OSError, http.client.HTTPException) as exc:
            temp.unlink(missing_ok=True)
            if attempt == 3 or getattr(exc, "errno", 0) == 28:
                raise RuntimeError(f"{name}: {exc}") from None
            time.sleep(2 ** attempt)


def install(root, notify, get=fetch, pins=PINS):
    notify("Checking Minecraft 1.16.5 index...")
    ensure(root, INDEX, pins[INDEX], get)
    assets = json.loads((root / INDEX).read_bytes())["objects"]
    files = dict(pins)
    del files[INDEX]
    for obj in assets.values():
        sha = obj["hash"]
        if not re.fullmatch("[0-9a-f]{40}", sha):
            raise ValueError("Invalid asset ID")
        files[f"assets/objects/{sha[:2]}/{sha}"] = sha
    with ThreadPoolExecutor(max_workers=5) as pool:
        jobs = [pool.submit(ensure, root, path, sha, get) for path, sha in files.items()]
        try:
            for i, job in enumerate(as_completed(jobs), 1):
                job.result()
                if i == 1 or i % 10 == 0 or i == len(files):
                    notify(f"Checking / downloading files: {i} of {len(files)}")
        except Exception:
            for job in jobs:
                job.cancel()
            raise
