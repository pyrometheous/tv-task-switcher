#!/usr/bin/env bash
# Installs the app on the connected/network-connected Android TV device and
# grants it as much of the special access it needs as adb allows.
#
# Usage:
#   ./scripts/install.sh [path-to-apk] [device-serial-or-ip:port]
#
# Defaults to the debug APK and the Dell Inspiron dev unit at
# 192.168.50.248:5555 (adb connect target from the project brief).
set -euo pipefail

APK="${1:-app/build/outputs/apk/debug/app-debug.apk}"
DEVICE="${2:-192.168.50.248:5555}"

if [[ ! -f "$APK" ]]; then
  echo "APK not found: $APK" >&2
  echo "Build it first, e.g.: ./gradlew :app:assembleDebug" >&2
  exit 1
fi

echo "==> Connecting to $DEVICE"
adb connect "$DEVICE" || true

echo "==> Installing $APK"
adb -s "$DEVICE" install -r "$APK"

PACKAGE=$(basename "$APK" .apk | grep -q debug && echo "com.recents.switcher.debug" || echo "com.recents.switcher")

echo "==> Reminder: usage access must be granted manually (special permission)."
echo "    adb -s $DEVICE shell am start -a android.settings.USAGE_ACCESS_SETTINGS"
echo ""
echo "==> Install complete. Launch with:"
echo "    ./scripts/launch.sh $DEVICE"
