#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
umask 077
dir=$(cd "$(dirname "$0")" && pwd)
[[ $(uname -sm) == "Linux aarch64" ]] || { echo "Requires Linux aarch64 guest"; exit 2; }
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS JDK_JAVA_OPTIONS
java=${1:-java}
if (( $# )); then shift; fi
log=$(mktemp -d "$HOME/mc1165.XXXXXXXX")
echo "MC1165 logs: $log"
flags=(-XX:+UseCompiler -XX:+TieredCompilation -XX:TieredStopAtLevel=1 -XX:+PrintCompilation -XX:CompileCommand=dontinline,Probe.hot)
check() {
    grep -q '^PROBE Linux aarch64 ' "$1" &&
    grep -q '^RESULT=218527594' "$1" &&
    grep -Eq '^[[:space:]]*[0-9]+[[:space:]]+[0-9]+.*Probe::hot .*bytes' "$1"
}
if (( $# == 0 )); then
    "$java" -Xint -jar "$dir/probe.jar" > "$log/int" 2>&1
    grep -q '^RESULT=218527594' "$log/int"
    "$java" -Xbatch "${flags[@]}" -jar "$dir/probe.jar" > "$log/c1" 2>&1
    check "$log/c1" || { echo 'C1 unconfirmed'; exit 1; }
    echo 'Guest C1 compilation confirmed. Game not tested.'
else
    # Prism wrapper passes the selected Java binary followed by its full argv.
    status=0
    "$java" "${flags[@]}" "-javaagent:$dir/probe.jar" "$@" 2>&1 |
        awk -v out="$log/game" '
            /^(PROBE |RESULT=)|Probe::hot|^[[:space:]]*[0-9]+[[:space:]]+[0-9]+.*net[./]minecraft[./].*bytes/ {
                print >> out; fflush(out)
            }
            !/^[[:space:]]*[0-9]+[[:space:]]+[0-9]+.*bytes/ {print; fflush()}
        ' || status=$?
    check "$log/game" || { echo 'Game JVM C1 unconfirmed'; exit 1; }
    echo 'Game JVM compiled Probe.hot. Check game rendering separately.'
    exit "$status"
fi
