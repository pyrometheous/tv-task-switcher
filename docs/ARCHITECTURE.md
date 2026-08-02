# Architecture

## Layers

```
ui/            Activities, ViewModel, RecyclerView adapter - Android/Kotlin only, no business logic beyond presentation
repository/    Combines system-layer sources into what the UI needs; owns SharedPreferences
system/        Thin wrappers around Android system APIs (ActivityManager, UsageStatsManager, PackageManager, root shell, icon cache)
model/         Plain data classes / enums / sealed classes - no Android dependencies
util/          Application class (manual service locator), logging
```

Dependency direction is strictly `ui -> repository -> system -> model`.
Nothing in `system` or `repository` references `ui`.

## Dependency injection

No Hilt/Dagger. `RecentsApplication` (in `util/`) constructs every
repository/system object exactly once in `onCreate()` and exposes them as
properties. `ui.ViewModelFactory` is a plain
`ViewModelProvider.Factory` that takes those objects as constructor
parameters and builds `RecentsViewModel`. This keeps the object graph
readable in one file and avoids the extra APK size / build time of a DI
framework, which matters on this project's size and performance budget.

## Recents data source priority chain

`RecentAppsRepository.loadRecentApps()` tries, in order, until one returns a
non-empty result:

1. **`ActivityManagerTaskSource`** - `ActivityManager.getAppTasks()`. On
   stock non-privileged installs this is normally restricted to the
   caller's own task(s) by the OS, so it is usually empty here - but it's
   free, requires no permission dialog, and may return more on a
   privileged/system install, so it's still tried first.
2. **`UsageStatsTaskSource`** - `UsageStatsManager.queryUsageStats()`. This
   is the **realistic primary source** for a normal app: it returns real
   `lastTimeUsed` timestamps for every app the user has actually used
   recently. Requires the special `PACKAGE_USAGE_STATS` app-op, which can
   only be granted via Settings > Apps > Special app access > Usage
   access - there is no runtime permission dialog for it, so the UI shows
   a persistent but unobtrusive banner instead of ever repeatedly
   prompting.
3. **`PackageManagerTaskSource`** - lists every launchable app with no
   recency data at all. Permission-free, always succeeds, guarantees the
   switcher is never empty. Sorted alphabetically since there's no
   recency signal.

Whichever source wins, the result is then enriched with a best-effort
running-state guess from `ActivityManager.getRunningAppProcesses()` (only
ever reliably reports this app's own process on modern Android, but costs
nothing extra to attempt), filtered against pinned/hidden sets and
system-app/launcher visibility settings, and sorted:

```
pinned (desc) -> running-state weight (desc) -> lastUsedTime (desc) -> label (asc)
```

## Closing / force-stopping apps

See `system/TaskTerminator.kt`. Normal (non-system) Android apps have **no
public API to force-stop, or even reliably check the running state of,
another app's task/process** - this was progressively locked down for
privacy since Android 5. Confirmed on real hardware: `ActivityManager
.killBackgroundProcesses()` gives no feedback about whether it did
anything at all (it's a best-effort hint to the OS, not a command), so an
earlier version of this class treated "no exception thrown" as proof an
app was closed - which is exactly why apps could appear to close in the
UI while remaining fully alive in the background. This class now **never**
reports success without an unambiguous, verified answer.

The terminator tries, in order:

1. `AppTask.finishAndRemoveTask()` for any task this app is actually
   allowed to see/manage (its own, or more on a privileged install). If
   this genuinely finds and finishes a matching task, that's trusted
   immediately - no further verification needed, since the OS only lets us
   see tasks we're actually allowed to control.
2. A verified force-stop via whichever [`ElevatedShell`](../app/src/main/java/com/recents/switcher/system/ElevatedShell.kt)
   is available:
   - **`ShizukuShell`** (primary) - runs `am force-stop <pkg>` inside a
     Shizuku `UserService` process (`ShellUserService.kt`), which Shizuku
     spawns with ADB-shell (uid 2000) or root identity depending on how
     the user started it. Confirmed on real hardware that the plain
     shell user - no root at all - can force-stop arbitrary third-party
     apps this way; this is the realistic path for most users, via a
     free companion app (https://shizuku.rikka.app) rather than rooting
     the device.
   - **`RootShell`** (fallback) - the same idea via `su`, for devices that
     are rooted but don't have Shizuku set up.
3. Whichever shell ran the command is then asked to verify with a single
   wrapped command that **always exits 0** and prints an unambiguous
   `RUNNING`/`STOPPED` marker
   (`if pidof <pkg> >/dev/null 2>&1; then echo RUNNING; else echo STOPPED; fi`).
   This distinguishes "confirmed not running" from "the shell connection
   itself failed" - collapsing those two cases into one boolean (as the
   old code did) is precisely how a false "success" could happen. Only an
   explicit `STOPPED` reply counts as success; anything else - including
   `RUNNING` or a broken connection - is reported as a failure and the app
   stays in the list.

If neither Shizuku nor root is available, the failure message tells the
user exactly that, instead of silently doing nothing or lying about the
outcome.

"Force Stop" (Shift+Delete) skips straight to the verified-elevated-shell
strategy, matching what Android Settings' own Force Stop button does.

### A note on R8/release builds

`ShellUserService` is instantiated **by class name, via reflection, in a
separate process Shizuku spawns** - R8 renaming or stripping it (which it
will do by default, since nothing in the app's own code appears to
reference it that way) breaks this silently in release builds only, and
in the worst case the spawned process crash-loops repeatedly enough that
Android's own "app keeps stopping" safety net force-stops the whole app.
See the `-keep` rules for `ShellUserService`/`IShellService` in
`proguard-rules.pro` - if you add more Shizuku `UserService`-based
features, keep rules for those classes must be added here too.

## Recently-closed suppression

`UsageStatsManager` (and especially the permission-free `PackageManager`
fallback) have no concept of "the user just closed this" - they reflect
*usage history*, not *currently open tasks*, so without extra handling an
app you just closed could immediately reappear the next time the switcher
opens (most noticeably on the `PackageManager` fallback, which
unconditionally lists every installed app every time). To fix this,
`RecentsViewModel.removeAppFromList()` calls
`PreferencesRepository.markRecentlyClosed()` whenever a close/force-stop
(single or bulk) succeeds, and `RecentAppsRepository.loadRecentApps()`
filters out any package closed within the last
`PreferencesRepository.RECENTLY_CLOSED_SUPPRESSION_MS` (10 minutes) -
*unless* its real usage timestamp shows it's been used again since, in
which case it reappears immediately rather than waiting out the timer.

## Real running-state detection

`RecentAppsRepository.getRealRunningPackages()` also prefers an
`ElevatedShell` when one is available, running `ps -A -o NAME` to get a
genuine, system-wide list of running processes (confirmed on real
hardware - something a normal app fundamentally cannot get any other way,
per the platform limitation above). Only if no elevated shell is
available does it fall back to `ActivityManagerTaskSource
.getRunningPackages()`, which - without elevated access - normally only
ever reports this app's own process on modern Android.


## Quick switch (double-invoke alt-tab)

`RecentsViewModel.resolveQuickSwitch()` runs on every activity start
(`onCreate`/`onNewIntent`, since `MainActivity` is `singleTask`). It reads
the last invocation timestamp from `PreferencesRepository` - if the gap is
under one second, this invocation is treated as a rapid re-press: the app
at `cursor % list.size` (cursor incrementing each rapid press) is launched
immediately with **no UI shown at all**, emulating desktop Alt+Tab
cycling. Otherwise the cursor resets and the full carousel is shown, with
the top of the list (the app used immediately before the switcher opened)
pre-focused.

## Threading

All PackageManager/UsageStatsManager/sorting work happens on
`Dispatchers.Default`/`Dispatchers.IO` inside the `system`/`repository`
layers via suspend functions; `RecentsViewModel` only launches coroutines
in `viewModelScope` and publishes results through a `StateFlow`. The UI
thread only ever touches navigation, view binding and drawing.

## Testability / future plugins

Every system-facing class is a small, single-purpose, constructor-injected
class with no static state (except the necessarily-static `RootShell`
process execution). This is intentional so future features - thumbnail
capture, an accessibility-service-based data source, overlay mode,
split-screen, memory/CPU/battery stats - can be added as new
`RecentTaskSource` or repository implementations without touching existing
code.
