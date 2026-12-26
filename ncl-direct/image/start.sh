#!/bin/bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -eu
export MC_HOME=/mnt/ncl/minecraft JAVA8_HOME=/opt/java/openjdk
export NCL_GAME=/mnt/ncl/game
export LIBSEAT_BACKEND=logind WLR_NO_HARDWARE_CURSORS=1
export XDG_RUNTIME_DIR=${XDG_RUNTIME_DIR:-/run/user/$(id -u)}
pulseaudio --start || echo "NCL: PulseAudio unavailable"
exec /usr/bin/cage -- /usr/bin/python3 -B /opt/ncl/launcher.py
