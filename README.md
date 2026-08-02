# TV Task Switcher

A lightweight, keyboard-first Recents replacement for Android TV builds
(LineageOS TV and similar) that no longer ship a SystemUI Recents UI.

Built for extremely low-end hardware (target: Dell Inspiron 11 3180, AMD
A9-9420e, 4 GB RAM) with a hard focus on startup latency, memory footprint,
and idle CPU usage over visual polish.

> **Disclaimer:** This project is almost entirely "vibe coded" - built
> iteratively with an AI coding agent, then reviewed and verified by hand
> on real hardware (not just assumed to work). It comes with no warranty
> (see [LICENSE](LICENSE)) and may have rough edges or bugs that weren't
> caught during testing. If you find something broken, missing, or worth
> improving, **pull requests are very welcome** - fixes, enhancements,
> device compatibility, anything. Issues/reports are welcome too, even if
> you can't submit a fix yourself.

## What it does

Press a single mapped key (e.g. `Delete`, via [Key Mapper](https://github.com/keymapperorg/KeyMapper))
and instantly see a horizontal carousel of recently used apps. Navigate with
arrow keys, launch with Enter, close tasks with Delete, force-stop with
Shift+Delete, pin/hide apps, and the switcher exits immediately after any
action - just like the Shield TV's task switcher.

See [docs/KEYBOARD_SHORTCUTS.md](docs/KEYBOARD_SHORTCUTS.md) for the full
key reference.

## Design goals

| Goal | Approach |
|---|---|
| Cold launch < 250ms | Translucent, animation-free theme; no DI framework; lazy icon loading |
| Memory < 30MB | No bitmap caching, 32-entry icon `LruCache`, no Room, `ListAdapter`/DiffUtil |
| APK < 10MB (target <5MB) | No Compose/Glide/Coil/RxJava/Hilt/AppCompat; R8 + resource shrinking |
| Idle CPU ~0% | No background service, no polling; data is fetched once per invocation |

Release build currently produces a **~1.2 MB** APK (see
[docs/BUILD.md](docs/BUILD.md)).

## Architecture

MVVM with plain constructor injection (no Hilt/Dagger). See
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the full breakdown of the
`model` / `system` / `repository` / `ui` / `util` packages and the recents
data-source fallback chain (ActivityManager -> UsageStatsManager ->
PackageManager).

## Installation

### Option 1: Install the release APK

1. Download the latest `tv-task-switcher-*.apk` from the
   [Releases page](../../releases).
2. Sideload it onto your Android TV device. The easiest way on a TV
   (no touchscreen file manager) is via ADB from a computer on the same
   network:

   ```bash
   adb connect <tv-ip-address>:5555
   adb -s <tv-ip-address>:5555 install -r tv-task-switcher-v1.0.0.apk
   ```

   (Enable ADB debugging on the TV first: Settings > Device Preferences >
   About > click Build multiple times to unlock Developer Options, then
   Settings > Device Preferences > Developer Options > enable USB/Network
   debugging.)
3. Grant the permissions below, then map a key to launch it (see
   [Set up a launch key](#set-up-a-launch-key)).

### Option 2: Build it yourself

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:assembleDebug      # app-debug.apk
./gradlew :app:assembleRelease    # app-release.apk (R8 + resource shrinking)
```

Full instructions, including a from-scratch toolchain setup, are in
[docs/BUILD.md](docs/BUILD.md). Note the release APK in the Releases page
is signed with the default Android **debug** key (this project has no
private release-signing key), which is fine for sideloading but means you
should rebuild and re-sign it yourself if you need a stable upgrade
signature across your own releases.

### Granting permissions after install

```bash
# Usage Access - required, drives the "recently used" list/ordering
adb -s <tv-ip-address>:5555 shell appops set com.recents.switcher android:get_usage_stats allow

# Or manually: Settings > Apps > Special app access > Usage access > TV Task Switcher > Allow
```

For genuine Close/Force Stop of other apps (optional but recommended -
see [Known platform limitations](#known-platform-limitations)), install
[Shizuku](https://shizuku.rikka.app), start it via the ADB command it
shows in its own app, then open this app's Settings card and grant it
Shizuku permission there.

### Set up a launch key

This app has no launcher icon interaction of its own beyond opening the
switcher - map a remote/keyboard key to it with
[Key Mapper](https://github.com/keymapperorg/KeyMapper) (or similar),
targeting the `com.recents.switcher.SHOW` intent action on
`com.recents.switcher/.ui.MainActivity`. See
[docs/ADB_TESTING.md](docs/ADB_TESTING.md) for the full ADB workflow,
including granting Usage Access and setting up Key Mapper.

## Testing on the target device

```bash
./scripts/install.sh                 # installs debug APK to 192.168.50.248:5555
./scripts/launch.sh                  # opens the switcher
./scripts/logcat.sh                  # tails this app's log lines
```

See [docs/ADB_TESTING.md](docs/ADB_TESTING.md) for the full ADB workflow,
including granting Usage Access and setting up Key Mapper.

## Permissions

- `PACKAGE_USAGE_STATS` (special access, granted via Settings > Apps >
  Special app access > Usage access) - primary source of "recently used"
  ordering.
- `QUERY_ALL_PACKAGES` - needed because this app's entire purpose is to
  enumerate other installed apps. Not distributed via Play Store.
- `KILL_BACKGROUND_PROCESSES`, `GET_TASKS`, `REORDER_TASKS` - best-effort,
  gracefully degrade if restricted.
- **Shizuku** (not a normal permission - a separate companion app, see
  below) - needed to genuinely close/force-stop *other* apps and to
  accurately detect whether they're still running. Without it (and
  without root), Close/Force Stop will honestly report failure instead of
  pretending to work.

The app never crashes on missing permissions - every system call is wrapped
and falls back to the next strategy or reports the failure via a toast.

## Known platform limitations

Modern Android restricts most `ActivityManager` task/process introspection
and control APIs to an app's own process for non-privileged, non-system
apps - there is no public API for a normal app to force-stop, or even
reliably check the running state of, another app. On a stock (non-system)
install, expect:

- The **UsageStatsManager** source to be the primary driver of the recents
  list and ordering (requires the user to grant Usage Access once).
- **Force Stop** and the strongest tier of **Close Task** to require either
  [Shizuku](https://shizuku.rikka.app) (no root needed - install the
  companion app, start it via the ADB command it shows you, then grant
  this app permission from the Settings card) or root. Without either,
  the app tells you honestly instead of failing silently, crashing, or
  falsely reporting success - if the target app isn't actually confirmed
  stopped, it stays in the list.
- Shizuku must be restarted (its one ADB command) after every device
  reboot unless you have root, since it isn't a persistent system service
  on a non-rooted device.

If you install this app as a privileged **system app** on your LineageOS
build (e.g. pushed to `/system/priv-app`), the OS may grant it a broader
view of running tasks via `ActivityManager`, which this app will
automatically take advantage of since it is tried first in the source
priority chain.

## Contributing

This started as a personal itch-scratch project for one specific device,
so testing coverage on other hardware/Android versions is limited. Pull
requests for bug fixes, compatibility fixes, or new features are welcome
- please open an issue first for anything larger than a small fix so it
can be discussed before you put in the work.

## License

[MIT](LICENSE)
