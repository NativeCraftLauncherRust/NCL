#!/bin/bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
disk=/dev/ubdc
for i in {1..100}; do [[ -b $disk ]] && break; sleep .1; done
[[ -b $disk && $(blockdev --getsize64 "$disk") == 4294967296 ]] || exit 1
if [[ $(head -c 16 "$disk" | tr -d '\000') == NCL1165-EMPTY-v1 ]]; then
    # Consume the unique provisioning marker before creating the filesystem.
    dd if=/dev/zero of="$disk" bs=512 count=1 conv=fsync,notrunc
    mkfs.ext4 -q -m 0 -E nodiscard -L NCL1165 "$disk"
fi
[[ $(blkid -p -s LABEL -o value "$disk") == NCL1165 ]] || exit 1
mount -t ext4 -o nodev,nosuid,noatime "$disk" /mnt
install -d -o uml -g uml -m 700 /mnt/ncl
printf 'nameserver 10.0.2.3\n' >/etc/resolv.conf
