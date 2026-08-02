#!/usr/bin/env bash
# Uninstalls both the debug and release/production variants, ignoring
# errors for whichever isn't installed.
#
# Usage:
#   ./scripts/uninstall.sh [device-serial-or-ip:port]
set -euo pipefail

DEVICE="${1:-192.168.50.248:5555}"

adb connect "$DEVICE" || true
adb -s "$DEVICE" uninstall com.recents.switcher.debug || true
adb -s "$DEVICE" uninstall com.recents.switcher || true
