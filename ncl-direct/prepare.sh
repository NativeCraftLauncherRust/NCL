#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p lib
fetch() {
    local url="https://repo.maven.apache.org/maven2/$1" file="lib/${1##*/}"
    if [[ ! -s $file ]]; then
        curl -fsSL --retry 3 "$url" -o "$file.part"
        unzip -tq "$file.part" >/dev/null
        mv "$file.part" "$file"
    fi
}
for m in lwjgl lwjgl-glfw lwjgl-jemalloc lwjgl-openal lwjgl-opengl lwjgl-stb lwjgl-tinyfd; do
    for suffix in '' -natives-linux-arm64; do
        fetch "org/lwjgl/$m/3.3.3/$m-3.3.3$suffix.jar"
    done
done
for m in log4j-api log4j-core; do
    fetch "org/apache/logging/log4j/$m/2.24.3/$m-2.24.3.jar"
done
