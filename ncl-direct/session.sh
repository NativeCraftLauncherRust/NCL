#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
cd "$(dirname "$0")"
[[ $(id -un) == uml && $PWD == /home/uml/ncl-direct ]] || exit 2
for cmd in cage Xwayland sudo; do command -v "$cmd"; done
./launch.sh --check
session=/usr/share/wayland-sessions/ncl-direct.desktop
conf=/etc/sddm.conf.d/zzz-ncl-direct.conf
[[ ! -e $session && ! -e $conf ]] || { echo 'Already configured'; exit 2; }
sudo tee "$session" >/dev/null <<'EOF'
[Desktop Entry]
Name=NCL Direct
Type=Application
Exec=/usr/bin/cage -- /home/uml/ncl-direct/launch.sh
EOF
sudo tee "$conf" >/dev/null <<'EOF'
[Autologin]
User=uml
Session=ncl-direct
Relogin=false
EOF
echo 'Session installed. Log out or reboot when ready.'
