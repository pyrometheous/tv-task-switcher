# Keyboard / Remote / Gamepad Shortcuts

| Key | Action |
|---|---|
| Left / Right | Cycle the carousel selection (loops at both ends) - works no matter which of the 3 zones has focus |
| Up | Move focus to the **Close All** button |
| Down | Move focus to the **Close &lt;selected app&gt;** button |
| Enter / D-pad center / Space | Context-sensitive: launches the selected app (Carousel focused), closes just that app (Close Selected focused), or closes every non-pinned app with no extra confirmation (Close All focused) |
| Delete (forward delete) | Close the selected app's task (keyboard shortcut, works regardless of zone) |
| Shift + Delete | Force-stop the selected app (requires [Shizuku](https://shizuku.rikka.app) or root; see [ARCHITECTURE.md](ARCHITECTURE.md)) |
| Ctrl + Delete | Close every non-pinned app's task (confirmation dialog) |
| Ctrl + Shift + Delete | Force-stop every app except the launcher, System UI, keyboards, accessibility services, and this app (confirmation dialog) |
| I | Open App Info for the selected app |
| P | Pin / unpin the selected app |
| H | Hide the selected app from the switcher |
| Escape / Back / Backspace | Close the switcher without doing anything |
| Home | Return to the launcher (only while the switcher itself is already open and has this app in focus - see the note below about the physical Home button) |
| F5 | Refresh the list |
| Menu | Open Settings |
| Any letter/number | Start incremental search (filters the list as you type; resets automatically after 2 seconds of no typing) |

## Quick switch (double-tap alt-tab)

Press the switcher's trigger key twice within one second to instantly jump
back to the previous app with no UI shown at all - like desktop Alt+Tab.
Keep pressing rapidly to cycle further back through the recent-apps list.
Wait more than a second (or let the carousel show and pick something) to
reset the cycle.

## About the physical Home button

Android reserves the physical/hardware **Home** button for the system
itself - it never reaches a normal app's code, so this app (or any regular
app) cannot detect a Home press, let alone a double-press of it, on its
own. This is why Key Mapper exists: it uses an Accessibility Service (or
root/Shizuku) to intercept hardware keys, including Home, before the
system's default handling, and can then launch another app in response.

## Setting up "double-tap Home to open the switcher"

This is configured entirely in Key Mapper - no changes to this app are
needed, and it works the same way whether the double-tap comes from a
remote or a keyboard's Home key, since Key Mapper's default key-device
scope ("this device") matches Home presses from *any* connected input
source.

1. Install [Key Mapper](https://github.com/keymapperorg/KeyMapper) and
   enable its Accessibility Service (Key Mapper will prompt you to do this
   on first run; see their [ADB Permissions guide](https://keymapper.app/user-guide/adb-permissions/)
   if your device's manufacturer blocks it from the in-app prompt).
2. Create a new key map and record **Home** as the trigger key.
3. Set the key's click type to **Double Press** (tap the 3-dot button on
   the key, or use the click-type selector - default double-press window
   is 300ms, adjustable in Key Mapper's settings).
   - Leave "Do not remap" **off** so Key Mapper actually intercepts the
     double-press. A *single* press of Home is untouched by this key map
     and continues to behave normally (goes to your launcher) - Key Mapper
     only acts when it detects the double-press pattern you configured.
4. Set the action to **"Send Intent"** (more reliable than "Open app" here
   since it works even if you later enable this app's "Hide this app from
   the launcher" setting):
   - Intent action: `com.recents.switcher.SHOW`
   - Package/component: `com.recents.switcher` (or
     `com.recents.switcher.debug` for the debug build)
5. Save the key map. Test with a real double-tap of Home on both your
   remote and your keyboard - single taps should still go to your launcher
   as normal.

If Key Mapper's accessibility method can't reliably catch the Home key on
your ROM, grant it `WRITE_SECURE_SETTINGS` (or set up Shizuku) per their
[ADB Permissions guide](https://keymapper.app/user-guide/adb-permissions/) -
this is a one-time step and persists across reboots.

