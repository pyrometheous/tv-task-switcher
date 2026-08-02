#!/usr/bin/env bash
# Tails logcat filtered to this app's log lines only (tag prefix "Recents/").
#
# Usage:
#   ./scripts/logcat.sh [device-serial-or-ip:port]
set -euo pipefail

DEVICE="${1:-192.168.50.248:5555}"

adb connect "$DEVICE" || true
adb -s "$DEVICE" logcat -v time | grep --line-buffered "Recents/"
