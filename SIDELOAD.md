# PaceGuard — Sideload & Wireless ADB Setup Guide

Both `:mobile` and `:wear` share `applicationId = "dev.paceguard.app"` and the shared debug keystore (`signing/paceguard-debug.jks`), enabling Google Play Services Wearable Data Layer communication out-of-the-box for sideloaded builds.

---

## 1. Prerequisites (Windows PowerShell)

Ensure Android SDK `platform-tools` (`adb.exe`) is available:

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb version
```

---

## 2. Build Matching-Signature APKs

From the repository root (`PaceGuard`):

```powershell
.\gradlew.bat assembleDebug
```

Generated APKs:
- Phone: `mobile\build\outputs\apk\debug\mobile-debug.apk`
- Watch: `wear\build\outputs\apk\debug\wear-debug.apk`

---

## 3. Install Phone Companion (`:mobile`) via USB ADB

1. Enable **USB Debugging** on your Android phone and connect via USB.
2. Verify device connection and install:

```powershell
& $adb devices
& $adb install -r mobile\build\outputs\apk\debug\mobile-debug.apk
```

---

## 4. Install Wear OS App (`:wear`) via Wireless ADB

1. On the watch (e.g., **OnePlus Watch 3**):
   - Open **Settings → System → About** and tap **Build number** 7 times to unlock Developer Options.
   - Open **Settings → Developer options**:
     - Enable **ADB debugging**.
     - Enable **Wireless debugging** (keep the watch on the same Wi-Fi network as your PC).
2. Tap **Wireless debugging → Pair new device** on the watch to see `<IP>:<PAIR_PORT>` and the 6-digit pairing code:

```powershell
& $adb pair <WATCH_IP>:<PAIR_PORT> <6_DIGIT_CODE>
```

3. Connect to the main Wireless debugging `<IP>:<CONNECT_PORT>` shown on the Wireless debugging screen:

```powershell
& $adb connect <WATCH_IP>:<CONNECT_PORT>
& $adb devices
```

4. Install the Wear APK targeting the watch serial `<WATCH_IP>:<CONNECT_PORT>`:

```powershell
& $adb -s <WATCH_IP>:<CONNECT_PORT> install -r wear\build\outputs\apk\debug\wear-debug.apk
```

5. Disable **Wireless debugging** when finished to conserve watch battery.

---

## 5. Verify Signature Parity & Data Layer Handshake

Confirm both devices installed `dev.paceguard.app` with matching signatures:

```powershell
& $adb shell dumpsys package dev.paceguard.app | Select-String "signatures"
```

Then open **PaceGuard** on the phone → **WATCH** tab → tap **PING** and **PUSH PROFILE + WORKOUTS**. The watch badge should update to `SYNCED HH:MM`.

---

## 6. OnePlus Watch 3 & OHealth Sidecar Checklist

Before your first run:

1. **Watch Permissions (in PaceGuard → Watch Readiness):**
   - **Location:** `Allow all the time` (Fine + Background Location).
   - **Heart Rate / Sensors:** Granted (`BODY_SENSORS` on Wear OS 4/5 API ≤ 35; `READ_HEART_RATE` on Wear OS 6+ API ≥ 36).
   - **Activity Recognition & Notifications:** Allowed.
2. **Watch Battery Optimization:**
   - **Settings → Apps → PaceGuard → Battery → Unrestricted** (prevents dual-chip RTOS suspension when wrist is down).
3. **Spotify-Safe Audio Ducking:**
   - In **Wear OS Settings → General / Apps** (or OHealth Watch Settings), disable **Auto-launch media controls** so Spotify does not cover the PaceGuard cockpit when voice cues duck audio.
4. **OHealth → Google Health Connect Sync:**
   - In **OHealth (Phone) → Profile / Settings → Health Connect**, enable syncing workouts, heart rate, route, and biometrics.
5. **Running in Sidecar Mode (Default):**
   - Start your outdoor run in **OHealth** on the watch first.
   - Open **PaceGuard** (kept on `SIDECAR` mode) and launch your structured workout or `FREE HR-CAPPED RUN`.
   - After finishing both, tap **SYNC** on the PaceGuard phone **RUNS** tab to ingest the OHealth Health Connect session and merge PaceGuard's interval splits & guardrail alerts.
