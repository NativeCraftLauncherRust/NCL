#!/bin/bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
name=ncl-1165.erofs
if [[ ${1:-} == --smoke ]]; then
    name=ncl-base-test.erofs
else
    python3 /tools/import.py /source /rootfs/opt/minecraft
    test -s /rootfs/opt/minecraft/versions/1.16.5/1.16.5.jar
fi
test -L /rootfs/etc/systemd/system/graphical.target.wants/ncl.service
test -x /rootfs/opt/java/openjdk/bin/java
test ! -e /rootfs/usr/bin/plasmashell
test ! -e /rootfs/usr/bin/sddm
test ! -e "/out/$name"
mkfs.erofs -zlz4hc /tmp/root.erofs /rootfs
fsck.erofs --extract /tmp/root.erofs
cp /tmp/root.erofs "/out/$name"
cd /out
sha256sum "$name" | tee "$name.sha256"
du -h "$name"
