#!/usr/bin/env bash
# Launches the task switcher directly, exactly the way Key Mapper (or any
# other intent-based trigger) would.
#
# Usage:
#   ./scripts/launch.sh [device-serial-or-ip:port] [debug|release]
set -euo pipefail

DEVICE="${1:-192.168.50.248:5555}"
VARIANT="${2:-debug}"

if [[ "$VARIANT" == "debug" ]]; then
  PACKAGE="com.recents.switcher.debug"
else
  PACKAGE="com.recents.switcher"
fi

adb connect "$DEVICE" || true
adb -s "$DEVICE" shell am start -a com.recents.switcher.SHOW -n "$PACKAGE/com.recents.switcher.ui.MainActivity"
