# DualShock 4 Bluetooth rumble on Android — DS4Vibe

Notes and a small test app kept here after getting a DualShock 4 to vibrate on
Android. The controller used was a third-party DS4-compatible pad (`VID_054C`,
`PID_09CC`, Bluetooth MAC `85:54:32:34:42:AA`), paired to the phone directly
from Android's Bluetooth settings. Most Wanted's own rumble goes through SDL3;
this folder documents the Android HID Host path that a DS4 understands over
Bluetooth, which is useful when SDL3's rumble does not reach a particular pad.

| File | What it is |
| --- | --- |
| `DS4Vibe.apk` | Test app (`com.ds4vibe`, debug-signed, arm64-v8a, Android 6+). On launch it sends a vibration sequence to the paired DS4. |
| `INSTRUCCIONES_ES.txt` | The original instructions in Spanish, including the full source and build notes. |
| `src/` | Source of the app: `AndroidManifest.xml`, `MainActivity.java`, `jni/ds4send.cpp`, `build.ps1`. |

APK SHA-256: `1A8BFF921831646BF2C5053435838C2C277C710D9F4FB0B8E332B3329C934C07`

## Using the test app

1. Pair the controller to the phone from **Settings → Bluetooth** (hold **PS +
   Share** until the light bar flashes). It must be bonded as an input device.
2. Install `DS4Vibe.apk` and open **DS4 Vibe**.
3. On Android 12+, grant the **Nearby devices** (`BLUETOOTH_CONNECT`) permission.
4. The app runs the sequence automatically and prints each phase on screen:
   both motors at full for 1 s, right motor for 0.5 s, left motor for 0.5 s,
   both again for 0.8 s, with 0.25 s pauses. `Fase 255/255 -> True` means the
   phone accepted the report.

The controller must be connected to the phone over **Bluetooth**; USB is a
different path (see below). The MAC is hardcoded in `MainActivity.java`
(`TARGET_MAC`); change it and rebuild for another pad.

## How it works

Android exposes the Bluetooth **HID Host** profile (the phone acts as the HID
host, as a PC does). The app obtains the profile proxy with
`BluetoothProfile.HID_HOST` (`4`) and calls its hidden method:

```java
boolean sendData(android.bluetooth.BluetoothDevice device, String data)
```

`data` is the HID output report as uppercase hex, without `0x` or spaces
(78 bytes → 156 characters). The app first tries reflection; if that is
blocked it calls the same method through JNI (`libds4send.so`), which is why
the APK carries a native library.

The report is the DS4 Bluetooth output report `0x11`, 78 bytes:

| Byte | Value | Meaning |
| --- | --- | --- |
| 0 | `0x11` | report ID (Bluetooth output report) |
| 1 | `0xC0` | fixed header |
| 2 | `0x00` | reserved |
| 3 | `0x07` | flags: enable rumble and LED |
| 4 | `0x04` | extra flags (LED/light bar) |
| 5 | `0x00` | reserved |
| 6 | 0–255 | small/fast motor (right) |
| 7 | 0–255 | large/slow motor (left) |
| 8–10 | R,G,B | light bar colour (the app uses blue) |
| 11–73 | `0x00` | padding |
| 74–77 | CRC-32 | little-endian CRC of the 75 bytes `0xA2` + bytes 0–73 |

The CRC is mandatory: the pad ignores `0x11` reports whose CRC is wrong. The
`0xA2` prefix is the seed the DS4 firmware expects. The app resends the same
report every 60 ms while a phase lasts; a DS4 stops vibrating if the report is
not refreshed.

## USB vs Bluetooth

On USB the pad takes output report `0x05` (32 bytes, **no CRC**): byte 4 is the
right/small motor, byte 5 the left/large motor, bytes 6–8 the LED, and byte 1
is `0xFF` (DS4Windows) or `0x07` (Steam/SDL). On Windows it is sent with
`HidD_SetOutputReport`/`WriteFile`. Over Bluetooth the `0x11` report above with
the CRC is the one that works.

## Rebuilding

`src/build.ps1` builds the APK with the Android SDK build-tools 35, platform
android-35, NDK 27.2 (`aarch64-linux-android35-clang++`) and a debug keystore:
it compiles the `.so`, links the manifest with `aapt2`, compiles with `javac`,
converts to `classes.dex` with `d8`, packages `classes.dex` and
`lib/arm64-v8a/libds4send.so`, then runs `zipalign` and `apksigner`. Adjust the
paths at the top of the script for your machine.

The code here is offered under the same licence as this repository (GPL-3.0).
