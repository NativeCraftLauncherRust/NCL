#!/bin/bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
name=ncl-runtime.erofs
test -L /rootfs/etc/systemd/system/graphical.target.wants/ncl.service
test -x /rootfs/opt/java/openjdk/bin/java
test -f /rootfs/opt/ncl/launcher.py
test ! -e /rootfs/usr/bin/plasmashell
test ! -e /rootfs/usr/bin/sddm
test ! -e /rootfs/opt/minecraft
test -z "$(find /rootfs -name '1.16.5.jar' -o -name launcher_accounts.json)"
mkfs.erofs -zlz4hc /tmp/root.erofs /rootfs
fsck.erofs --extract /tmp/root.erofs
cd /out
cp /tmp/root.erofs "$name.part"
mv -f "$name.part" "$name"
sha256sum "$name" | tee "$name.sha256"
du -h "$name"
