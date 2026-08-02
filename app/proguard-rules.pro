# Add project specific ProGuard/R8 rules here.

# Keep line numbers for readable stack traces in crash logs.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# AppInfo and other data models are safe to keep as-is (no reflection-based
# serialization is used), but keep them from being incorrectly stripped if a
# future feature adds Parcelable/Gson.
-keep class com.recents.switcher.model.** { *; }

# Shizuku's UserService mechanism instantiates ShellUserService by class
# name via reflection, in a completely separate process it spawns - R8
# renaming/stripping it (as happened without this rule: the class got
# renamed and the spawned process crash-looped on every attempt, which in
# turn triggered Android's own "app keeps stopping" force-stop of the whole
# app) breaks this silently in release builds only, since debug builds
# aren't minified. The AIDL-generated IShellService/Stub also must survive
# intact since Shizuku's binder plumbing resolves it by name too.
-keep class com.recents.switcher.system.ShellUserService {
    public <init>();
    *;
}
-keep class com.recents.switcher.system.IShellService { *; }
-keep class com.recents.switcher.system.IShellService$* { *; }

# Shizuku/Sui's own reflective use of hidden framework APIs.
-keep class rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**
