#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
src=${1:-"$HOME/Library/Application Support/minecraft"}
out=${2:-"$here/out"}
if [[ "$src" != --smoke ]]; then
    [[ -f "$src/versions/1.16.5/1.16.5.jar" && -d "$src/assets/objects" ]] ||
        { echo "Usage: bash build.sh /path/to/.minecraft [output-directory]" >&2; exit 2; }
    src=$(cd "$src" && pwd)
fi
mkdir -p "$out"
out=$(cd "$out" && pwd)
args=()
mode=()
if [[ "$src" == --smoke ]]; then
    mode=(--smoke)
else
    for p in versions/1.16.5 libraries assets; do
        args+=(--mount "type=bind,src=$src/$p,dst=/source/$p,readonly")
    done
fi
docker build --platform linux/arm64 -t ncl-pack:1165 "$here"
docker run --rm --network none --platform linux/arm64 "${args[@]}" \
    --mount "type=bind,src=$out,dst=/out" ncl-pack:1165 "${mode[@]}"
