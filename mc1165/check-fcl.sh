#!/bin/sh
# SPDX-License-Identifier: GPL-2.0-or-later
set -eu
if [ "$#" -ne 2 ]; then
    echo "Usage: sh check-fcl.sh host.log fcl.log" >&2
    exit 2
fi
for file in "$@"; do test -r "$file" || exit 2; done
host=0
if grep -Fq 'MC1165 Android host engine=gadgets jit_budget=0' "$1"; then
    host=1
fi
LC_ALL=C awk -v host="$host" '
/[0-9]+[[:space:]]+[0-9]+[[:space:]]+[%!bsn ]*1[[:space:]]+[^ ]+::[^ ]+.*\([0-9]+ bytes\)/ && !/made not entrant|made zombie|COMPILE SKIPPED/ {
    compiled++
    if (/net[.\/]minecraft[.\/]/) game++
    if (/org[.\/]lwjgl[.\/]/) lwjgl++
}
END {
    print "Android gadgets request:",host
    print "C1 level 1 records:",compiled+0
    print "net.minecraft records:",game+0,"LWJGL records:",lwjgl+0
    if (!host || !compiled) exit 1
}' "$2"
