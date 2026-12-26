#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
test "$(basename "$1")" = ncl-runtime.erofs
test "$(basename "$2")" = ncl-runtime.erofs
expected=$(awk 'NR==1 {print $1}' "$1.sha256")
[[ $expected =~ ^[a-f0-9]{64}$ ]]
actual=$(shasum -a 256 "$1" | cut -d ' ' -f 1)
[[ $expected == "$actual" ]] || { echo 'error: NCL image checksum mismatch' >&2; exit 1; }
mkdir -p "$(dirname "$2")"
cp -f "$1" "$2"
