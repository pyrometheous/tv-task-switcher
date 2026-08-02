# ADB Testing Guide

## Connect to the device

```bash
adb connect 192.168.50.248:5555
adb devices    # confirm it shows up as "device", not "unauthorized"
```

If it shows `unauthorized`, accept the RSA key prompt on the TV once (or
re-enable "USB debugging (Network)" / re-authorize in Developer Options).

## Install

```bash
./scripts/install.sh                                  # debug build, default device
./scripts/install.sh app/build/outputs/apk/release/app-release.apk
```

or manually:

```bash
adb -s 192.168.50.248:5555 install -r app/build/outputs/apk/debug/app-debug.apk
```

## Grant Usage Access (do this once)

`PACKAGE_USAGE_STATS` cannot be granted via `pm grant` (it's a special
app-op, not a normal/runtime permission). Open it directly:

```bash
adb -s 192.168.50.248:5555 shell am start -a android.settings.USAGE_ACCESS_SETTINGS
```

Find "TV Task Switcher" in the list and enable it. The in-app banner will
disappear once granted (checked every time the switcher opens).

## Launch

```bash
./scripts/launch.sh
# or manually:
adb -s 192.168.50.248:5555 shell am start -a com.recents.switcher.SHOW \
  -n com.recents.switcher.debug/com.recents.switcher.ui.MainActivity
```

## Watch logs

```bash
./scripts/logcat.sh
# or manually:
adb -s 192.168.50.248:5555 logcat | grep "Recents/"
```

## Useful diagnostic commands

```bash
# Confirm the app is installed and see its version
adb -s 192.168.50.248:5555 shell dumpsys package com.recents.switcher.debug | grep versionName

# Check whether root/su is available (affects Force Stop / Close Task fallback)
adb -s 192.168.50.248:5555 shell su -c id

# Check current foreground activity, useful when testing quick-switch
adb -s 192.168.50.248:5555 shell dumpsys activity activities | grep -A2 "mResumedActivity"

# Memory usage of the switcher process (should be well under 30MB when idle - though
# since it exits immediately after use, "idle" mostly means "not running at all")
adb -s 192.168.50.248:5555 shell dumpsys meminfo com.recents.switcher.debug
```

## Uninstall

```bash
./scripts/uninstall.sh
```

## Key Mapper setup

See [KEYBOARD_SHORTCUTS.md](KEYBOARD_SHORTCUTS.md#setting-up-key-mapper).
