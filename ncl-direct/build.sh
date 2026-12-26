#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
out=${1:-"$here/out"}
mkdir -p "$out"
out=$(cd "$out" && pwd)
docker build --platform linux/arm64 -t ncl-pack:1165 "$here"
docker run --rm --network none --platform linux/arm64 \
    --mount "type=bind,src=$out,dst=/out" ncl-pack:1165
