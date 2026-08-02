# Build Instructions

## Requirements

- JDK 17
- Android SDK with `platform-tools`, `platforms;android-34`,
  `build-tools;34.0.0`
- Network access on first build (Gradle wrapper downloads its own Gradle
  8.7 distribution)

If you don't have Android Studio, a minimal portable toolchain works fine:

```bash
# JDK 17 (Temurin)
curl -L -o jdk17.tar.gz \
  https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.13%2B11/OpenJDK17U-jdk_x64_linux_hotspot_17.0.13_11.tar.gz
tar xzf jdk17.tar.gz

# Android command-line tools
curl -L -o cmdline-tools.zip \
  https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
mkdir -p sdk/cmdline-tools && unzip -q cmdline-tools.zip -d sdk/cmdline-tools/
mv sdk/cmdline-tools/cmdline-tools sdk/cmdline-tools/latest

export JAVA_HOME="$PWD/jdk-17.0.13+11"
export PATH="$JAVA_HOME/bin:$PATH"
export ANDROID_HOME="$PWD/sdk"
yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$ANDROID_HOME" \
  "platform-tools" "platforms;android-34" "build-tools;34.0.0"
```

## Building

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
cd "Android TV Task Switcher (Lineage TV OS)"

./gradlew :app:assembleDebug      # -> app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease    # -> app/build/outputs/apk/release/app-release.apk
```

The release build type has `minifyEnabled`/`shrinkResources` on (R8 +
resource shrinking) and is signed with the **debug keystore** so it can be
sideloaded directly during development - see
[RELEASE_CHECKLIST.md](RELEASE_CHECKLIST.md) before distributing a real
release build.

Measured release APK size at last build: **~1.2 MB** (target was <5 MB
preferred, <10 MB maximum).

## Project structure

```
app/
  build.gradle.kts
  src/main/
    AndroidManifest.xml
    java/com/recents/switcher/
      model/          data classes, enums, sealed classes
      system/         ActivityManager/UsageStatsManager/PackageManager/root-shell/icon-cache wrappers
      repository/     combines system sources + SharedPreferences
      ui/             MainActivity, ViewModel, adapter, SettingsActivity
      util/           Application class, logging
    res/
scripts/            adb install/launch/logcat/uninstall helpers
docs/               this file + architecture/testing/shortcuts/release docs
```
