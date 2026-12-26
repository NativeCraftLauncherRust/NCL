#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
mc=${MC_HOME:-$HOME/.minecraft}
game="${NCL_GAME:-$HOME/.ncl/1165-demo}"
java=${JAVA8_HOME:+$JAVA8_HOME/bin/}java
missing=0
need() { if [[ ! -s "$1" ]]; then echo "Missing: $1" >&2; missing=1; fi; }
client="$mc/versions/1.16.5/1.16.5.jar"
need "$client"
need "$mc/assets/indexes/1.16.json"
[[ -d "$mc/assets/objects" ]] || { echo "Missing asset objects" >&2; missing=1; }
cp="$client"
while IFS= read -r jar || [[ -n $jar ]]; do
    need "$mc/libraries/$jar"
    cp+=":$mc/libraries/$jar"
done < "$here/libraries.txt"
for m in lwjgl lwjgl-glfw lwjgl-jemalloc lwjgl-openal lwjgl-opengl lwjgl-stb lwjgl-tinyfd; do
    for suffix in '' -natives-linux-arm64; do
        # Java descriptors still reference LWJGL types, but the Metal-only game has no GL JNI.
        if [[ ${NCL_METAL:-0} == 3 && $m == lwjgl-opengl && -n $suffix ]]; then continue; fi
        jar="$here/lib/$m-3.3.3$suffix.jar"
        need "$jar"; cp+=":$jar"
    done
done
for m in log4j-api log4j-core; do
    jar="$here/lib/$m-2.24.3.jar"
    need "$jar"; cp+=":$jar"
done
(( missing == 0 )) || exit 2
[[ $(uname -sm) == 'Linux aarch64' ]] || { echo 'Requires Linux aarch64'; exit 2; }
info=$("$java" -XshowSettings:properties -version 2>&1)
grep -q 'java.specification.version = 1.8' <<< "$info"
grep -q 'os.arch = aarch64' <<< "$info"
echo '37fd3c903861eeff3bc24b71eed48f828b5269c8  '"$client" | sha1sum -c -
if [[ ${1:-} == --check ]]; then echo 'Preflight OK (graphics untested)'; exit; fi
[[ -n ${DISPLAY:-} ]] || { echo 'Requires X11 or XWayland'; exit 2; }
mkdir -p "$game"
cd "$game"
flags=()
if [[ ${1:-} == --jit-log ]]; then
    flags=(-XX:+UseCompiler -XX:+TieredCompilation -XX:TieredStopAtLevel=1 -XX:+PrintCompilation)
fi
if [[ ${NCL_METAL:-0} == 3 ]]; then
    flags+=("-Dncl.only=true" "-Dncl.direct=true" "-javaagent:$here/ncl-agent.jar")
elif [[ ${NCL_METAL:-0} == 2 ]]; then
    flags+=("-Dncl.direct=true" "-javaagent:$here/ncl-agent.jar")
elif [[ ${NCL_METAL:-0} == 1 ]]; then
    flags+=("-javaagent:$here/ncl-agent.jar")
fi
if [[ ${NCL_STATS:-0} == 1 ]]; then
    flags+=("-Dncl.stats=true")
    if [[ ${NCL_METAL:-0} == 0 ]]; then
        flags+=("-Dncl.monitorOnly=true" "-javaagent:$here/ncl-agent.jar")
    fi
fi
account=(--demo --username Player --uuid 00000000000000000000000000000000 --accessToken 0 --userType legacy)
if [[ ${NCL_MODE:-demo} == licensed ]]; then
    account=(--username "${NCL_NAME:?}" --uuid "${NCL_ID:?}" --accessToken "${NCL_TOKEN:?}" --userType msa)
    unset NCL_TOKEN
fi
exec "$java" -Xms128m "-Xmx${NCL_HEAP:-1024m}" "${flags[@]}" -cp "$cp" \
    net.minecraft.client.main.Main "${account[@]}" --version 1.16.5 --versionType release \
    --gameDir "$game" --assetsDir "$mc/assets" --assetIndex 1.16 \
    --width 854 --height 480
