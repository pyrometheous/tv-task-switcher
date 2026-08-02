
# Persisting Shizuku on Boot (LineageOS / Android x86)

This guide documents how to make Shizuku automatically start on boot when `/system` is mounted as a read-only loop device (`/dev/loop0`) and standard `userinit` scripts are unavailable.

---

## Prerequisites
* Root access via ADB (`adb root`).
* Shizuku installed and configured on the target device.

---

## Step 1: Identify the Dynamic Shizuku Library Path
Locate the absolute path to `libshizuku.so` on your device:

```bash
adb root
adb shell "ls /data/app/~~*/moe.shizuku.privileged.api-*/lib/x86_64/libshizuku.so"

```

> **Note:** Save this path string. In the commands below, replace the `/data/app/~~...` path with your specific dynamic path if it differs.

---

## Step 2: Back Up the Native Executable

Copy the original `libshizuku.so` binary to a persistent, root-accessible directory (`/data/adb/`):

```bash
adb shell "cp /data/app/~~1uI4ahWABRmWsZqQt91ZQA==/moe.shizuku.privileged.api-zIFIfHMiE-b1VZXgaaM65w==/lib/x86_64/libshizuku.so /data/adb/libshizuku.so.bak"

```

---

## Step 3: Replace the Library with a Boot-Delay Wrapper

Because `init` attempts to invoke `libshizuku.so` before the `/data` filesystem is fully initialized and decrypted, replace the target executable path with a shell script wrapper. The wrapper holds execution until `sys.boot_completed` equals `1` before passing control back to the original binary:

```bash
adb shell 'cat << "EOF" > /data/app/~~1uI4ahWABRmWsZqQt91ZQA==/moe.shizuku.privileged.api-zIFIfHMiE-b1VZXgaaM65w==/lib/x86_64/libshizuku.so
#!/system/bin/sh
while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 2
done
exec /data/adb/libshizuku.so.bak "$@"
EOF
chmod 755 /data/app/~~1uI4ahWABRmWsZqQt91ZQA==/moe.shizuku.privileged.api-zIFIfHMiE-b1VZXgaaM65w==/lib/x86_64/libshizuku.so'

```

---

## Step 4: Verify Process State

Reboot the device to confirm the service triggers automatically:

```bash
adb reboot

```

After reconnecting ADB, check if `shizuku_server` is running under `root`:

```bash
adb shell "ps -A | grep shizuku"

```

### Expected Output

```text
u0_a91         1833    723   16334968 106652 do_freezer_trap    0 S moe.shizuku.privileged.api
root           2604      1   15262008 143864 do_epoll_wait      0 S shizuku_server

```
