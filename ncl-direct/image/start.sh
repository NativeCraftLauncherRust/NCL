#!/bin/bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -eu
export MC_HOME=/opt/minecraft JAVA8_HOME=/opt/java/openjdk
export LIBSEAT_BACKEND=logind WLR_NO_HARDWARE_CURSORS=1
export XDG_RUNTIME_DIR=${XDG_RUNTIME_DIR:-/run/user/$(id -u)}
/opt/ncl/launch.sh --check
pulseaudio --start || echo "NCL: PulseAudio unavailable"
echo "NCL: starting Minecraft 1.16.5 demo"
exec /usr/bin/cage -- /opt/ncl/launch.sh
