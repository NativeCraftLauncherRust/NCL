#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
cd "$(dirname "$0")"
javac -source 8 -target 8 Probe.java
printf 'Premain-Class: Probe\nMain-Class: Probe\n\n' > agent.mf
jar cfm probe.jar agent.mf Probe.class
