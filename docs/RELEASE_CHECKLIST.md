# Release Checklist

Before distributing a build beyond your own test device:

- [ ] Replace the release `signingConfig` in `app/build.gradle.kts` (currently
      the debug keystore, for sideload convenience during development) with
      a dedicated release keystore, kept out of version control.
- [ ] Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
- [ ] Run `./gradlew :app:assembleRelease` and confirm:
  - [ ] APK size is under the 10MB hard limit (5MB preferred).
  - [ ] `lint`/`lintVitalRelease` passes (runs automatically as part of
        `assembleRelease`).
- [ ] Install the release APK fresh (not an upgrade from debug) on the
      target device and manually verify:
  - [ ] Cold launch feels instant (subjectively under ~250ms).
  - [ ] Usage Access banner appears/disappears correctly.
  - [ ] Launch, Close Task, Force Stop, Pin, Hide, App Info all work.
  - [ ] Ctrl+Delete and Ctrl+Shift+Delete confirmations appear and execute.
  - [ ] Quick switch (double-press) works.
  - [ ] Settings screen changes (card size, max apps, toggles) take effect.
  - [ ] `adb shell dumpsys meminfo <package>` shows a reasonable footprint
        while the switcher is open.
- [ ] Update `README.md`'s measured APK size if it changed meaningfully.
- [ ] Tag the release in version control.
