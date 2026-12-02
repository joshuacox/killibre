# Killibre

**Killibre** (`com.killibre.app`) is an Android app for **FreeStyle Libre 3** users that:

1. **Enforces a permanent AppOps audio block (`PLAY_AUDIO deny`)** on your regional FreeStyle Libre 3 package (plus optional `VIBRATE deny`) directly on-device via **Shizuku** or **Root (`su`)**, or from a PC via `adb`.
2. **Replaces Libre 3's piercing media-stream siren** with customizable per-category alerts (`Urgent Low`, `Low Glucose`, `High Glucose`, `Signal Loss`, `Sensor & Other`) driven by Android's `NotificationListenerService`.

> **Medical Safety Notice**
> FreeStyle Libre 3 is a medical Continuous Glucose Monitoring (CGM) app. Blocking `PLAY_AUDIO` permanently silences Libre 3's built-in direct media audio siren. Always test your replacement alarms after configuring Killibre or updating Android/Libre, keep **Notification Access** and **Unrestricted Battery** enabled, and make sure your device Alarm volume is audible if you enable **Bypass Do Not Disturb**.

---

## Features

- **Automatic Regional Package Detection** — Finds `com.freestylelibre3.app.us`, `.de`, `.gb`, `.ca`, `.eu`, `com.abbott.adc.freestyle.libre.*`, and other variants, or accepts any custom package name.
- **On-Device AppOps Override + Verification** — Uses Shizuku (`UserService` running as shell UID 2000) or Root (`su`), and verifies `appops get <pkg> PLAY_AUDIO` after every toggle.
- **PC ADB Fallback + Helper Script** — Copyable one-liners inside the app and [`scripts/killibre-adb.sh`](scripts/killibre-adb.sh) for desktop setup.
- **Custom Alert Replacement Engine**:
  - Built-in synthesized musical chimes (`Gentle Chime`, `Soft Pulse`, `Urgent Triad`) plus Android system/custom ringtone picker and silent mode.
  - Independent target volume sliders + smooth **Gentle-to-Loud Escalation** ramps.
  - **Spoken Glucose (TTS)** readouts (e.g., `"Low glucose, 68"` or `"Urgent low glucose, 52"`) parsed from `mg/dL` and `mmol/L` notifications.
  - Custom vibration patterns (`Gentle Pulse`, `Double Tap`, `Urgent Cadence`).
  - Per-category **Bypass Do Not Disturb** (`USAGE_ALARM`), repeat cooldowns, and interactive **Dismiss / Snooze 15m / Snooze 1h** notifications.
  - **Quiet Hours** schedule with independent overrides for `Urgent Low` and `Low Glucose`.
  - **Ongoing Status Filtering** so routine 1-minute CGM status notifications don't trigger false alarms, while urgent alarms still fire even if flagged ongoing.
  - **Notification Simulator & Activity Inspector** to test rules and inspect exact notification channels/text.

---

## Pixel 7 Setup Guide

### 1. Block Libre 3's Direct Media Audio (`PLAY_AUDIO deny`)

Choose either **Shizuku (no PC required after pairing)** or **PC ADB**:

#### Option A: On-Device via Shizuku
1. Install **Shizuku** on your Pixel 7 and enable **Developer options** (`Settings > About phone > tap Build number 7 times`).
2. Turn on **Wireless debugging** and start Shizuku.
3. Open **Killibre**, tap **Grant Shizuku Permission**, confirm your detected Libre package, and tap **Force Block PLAY_AUDIO (Deny)**.

#### Option B: Via PC ADB Script
Connect your Pixel 7 with USB debugging enabled and run:

```bash
./scripts/killibre-adb.sh block
```

Or run the raw ADB commands directly:

```bash
adb shell pm list packages | grep libre
adb shell appops set <your-package-name> PLAY_AUDIO deny
adb shell appops get <your-package-name> PLAY_AUDIO
```

### 2. Enable Killibre's Alert Replacement Engine
1. In Killibre's **Control** tab, grant **Notification Access** (`NotificationListenerService`), **Notification Permission**, and **Unrestricted Battery**.
2. On **Android 15+** (including Pixel Android 16/17), grant `RECEIVE_SENSITIVE_NOTIFICATIONS` so Android does not withhold or redact medical/alert notification payloads from a sideloaded listener:
   ```bash
   ./scripts/killibre-adb.sh grant-listener
   ```
   *(Or manually run `adb shell appops set com.killibre.app RECEIVE_SENSITIVE_NOTIFICATIONS allow`.)*
3. Tap **Silence Libre 3 Channels** in Killibre to open Android's Notification Settings for FreeStyle Libre (`com.freestylelibre3.app.*` or `com.abbott.adc.freestyle.libre.us`)—keep the notification channels **ON** and set their **Sound** to **None / Silent** (turning the channels OFF prevents Killibre from intercepting them).
4. Open the **Alerts** tab to customize sounds, escalation ramps, TTS spoken glucose, DND bypass, and Quiet Hours—then use **Test** or **Activity > Notification Simulator** (and **Live Listener Diagnostics**) to verify every alarm.

---

## Companion ADB Script

```bash
./scripts/killibre-adb.sh status
./scripts/killibre-adb.sh block --package com.freestylelibre3.app.us --vibrate
./scripts/killibre-adb.sh unblock
./scripts/killibre-adb.sh grant-listener
./scripts/killibre-adb.sh diagnose
```

If multiple ADB devices are attached (for example a Pixel Watch alongside your phone), pass `--serial <adb-serial>` explicitly.

---

## Building from Source

Requires Android SDK (API 35) and **JDK 17** (`JAVA_HOME=/usr/lib/jvm/java-17-openjdk`):

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk ./gradlew testDebugUnitTest assembleDebug lintDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.
