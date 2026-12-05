# PaceGuard

**PaceGuard** is an Android and Wear OS running coach, structured interval pacer, and Google Health Connect telemetry companion built in Kotlin and Jetpack Compose.

It solves a practical limitation of native smartwatch fitness apps (such as OnePlus OHealth, Samsung Health, or Fitbit): OEM trackers capture hardware biomechanics well, but offer limited custom interval builders and weak live pacing/heart-rate guardrails. PaceGuard gives runners deterministic interval control, smoothed GPS pacing alerts, HR zone ceilings, and post-run efficiency analytics—without forcing you to give up your native tracker or Google Health Connect ecosystem.

---

## Dual-Mode Architecture & How It Works with Wear OS and Other Apps

### 1. Sidecar Mode (Default — Coexists with OHealth / Native Trackers)
- On Wear OS, calling Google Wear Health Services `ExerciseClient` claims exclusive workout control and terminates an active OHealth, Samsung Health, or Fitbit session.
- **PaceGuard never calls `ExerciseClient`.** Instead, `PaceGuardRunService` runs inside a resilient `ForegroundService` (`location|health`) with a Wear OS `OngoingActivity` and a bounded `PARTIAL_WAKE_LOCK`, reading raw `FusedLocationProviderClient` fixes and `SensorManager` (`TYPE_HEART_RATE`, `TYPE_STEP_DETECTOR`) directly.
- You start your run in **OHealth** (or your native watch tracker) as usual, then start **PaceGuard** in `SIDECAR` mode. PaceGuard coaches you live with voice/haptic alerts and logs your interval splits.
- After the run, the phone companion ingests the completed workout from **Google Health Connect** and automatically merges PaceGuard's interval splits and guardrail alerts onto the matching run (`RunMergeCoordinator`).

### 2. Standalone Mode (Pure Health Connect — No Native Tracker Required)
- Toggle the mode pill on the watch to `STANDALONE` before starting a run.
- The watch records the complete session locally (GPS route points, heart rate series, speed series, cadence series, total distance, and structured interval laps/segments), transfers a compressed bundle over the Play Services Wearable Data Layer (`Asset`), and the phone companion writes it directly into **Google Health Connect** (`ExerciseSessionRecord` with `laps`, `segments`, `ExerciseRoute`, `HeartRateRecord`, `SpeedRecord`, `DistanceRecord`, and `StepsCadenceRecord`) using deterministic `clientRecordId`s so retries never create duplicates.

### 3. Multi-App Health Connect Deduplication & Single-Origin Accuracy
If multiple fitness apps (e.g., OHealth, Strava, Health Sync, Google Fit) write the same run into Google Health Connect:
- **Single-Origin Metric Aggregation:** `HealthConnectManager` queries `DistanceRecord.DISTANCE_TOTAL` and `ExerciseSessionRecord.EXERCISE_DURATION_TOTAL` scoped strictly to the session's `dataOrigin` (with laps / Health Connect deduplicated aggregate fallback), and reads HR, speed, and cadence series from a single authoritative origin—preventing cross-app distance summing or mixed-sample distortion.
- **Cross-App Session Deduplication (`RunDeduplicator`):** Overlapping sessions from different apps for the same physical run are merged into a single canonical run card prioritized by origin (`PaceGuard` > OEM watch trackers like `OHealth`/`Garmin`/`Coros`/`Samsung Health`/`Fitbit` > `Strava`/`Nike` > aggregators like `Google Fit`/`Health Sync`), backfilling missing titles/cadence while preserving your subjective logs and Sidecar splits.

### 4. Wear OS 4/5 & Wear OS 6+ Compatibility
- `WearPermissionProvider` adapts at runtime:
  - **Wear OS 6+ (API ≥ 36):** requests `android.permission.health.READ_HEART_RATE` and `android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND`.
  - **Wear OS 4/5 (API ≤ 35, e.g., OnePlus Watch 3):** requests `BODY_SENSORS` and `BODY_SENSORS_BACKGROUND`.

### 5. Live Signal Processing & Spotify-Safe Coaching
- **15s Rolling GPS Pace Smoother:** Discards fixes with `accuracy > 15 m` and teleport spikes `> 7.5 m/s` before computing smoothed pace (`/km`).
- **10s Rolling Cadence Estimator:** Computes live cadence (`spm`) from hardware step-detector timestamps.
- **Alert Hysteresis & Priority Engine:** Requires continuous breach (default `12 s`) before alerting, enforces per-metric cooldowns (default `45 s`), and resolves simultaneous alerts by priority: `Interval Transition > HR Ceiling > Pace Too Fast > Pace Too Slow > Cadence Low`.
- **Spotify-Safe Audio Ducking & Haptics:** Requests `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` right before `TextToSpeech` utterances and abandons focus immediately on completion/error so music lowers smoothly without pausing. Distinct `VibrationEffect` waveforms let you run headphone-free:
  - *Run block start:* 2 ascending pulses
  - *Walk / recovery start:* 1 long + 1 short descending pulse
  - *Pace too fast ("Brake"):* 3 rapid sharp taps
  - *HR ceiling breached:* 2 heavy sustained pulses

### 6. Intervals.icu Day-by-Day Training Plan & Zone Sync
- **Encrypted Credentials:** Authenticates directly with your personal Intervals.icu API key stored encrypted on-device via Android Keystore AES-256-GCM (`SecretCipher`); the key is never pushed to the watch or included in AI Coach exports.
- **Daily Schedule Sync:** Fetches planned running workouts (`category=WORKOUT&resolve=true`) across a configurable `7D`–`30D` horizon and converts `workout_doc` steps, repeat groups, resolved HR ceilings, pace windows, and cadence floors into PaceGuard workouts (`IntervalsIcuMapper`). Moved or deleted events are automatically reconciled without touching custom or starter workouts.
- **Profile & Zone Import:** Syncs Run `sportSettings` (LTHR, Max HR, Threshold Pace, and HR zones mapped to Z1–Z5) plus wellness resting HR and weight, runs periodic background `WorkManager` syncs every 6 hours, and optionally auto-pushes updates to the watch.

---

## User Guide

### Step 1: Install & Complete the Readiness Checklist
1. Generate the local debug keystore once (it is excluded by `.gitignore`) and build/sideload `:mobile` and `:wear` onto your phone and watch following [SIDELOAD.md](SIDELOAD.md). Both apps share `applicationId = "dev.paceguard.app"` and the same debug keystore so Wearable Data Layer sync works automatically.
2. **Phone Launch & Readability:** Opening the mobile app displays a brief **Paceguard (powered by NovaByte)** launch overlay, and all mobile screens adapt cleanly across system font scales (`0.85x`–`2.0x`).
3. **On your Watch:** Open **PaceGuard → Watch Readiness** and verify all items show **GRANTED / UNRESTRICTED**:
   - Location set to **Allow all the time**
   - Heart Rate / Body Sensors granted
   - Activity Recognition & Notifications granted
   - Battery Optimization set to **Unrestricted**
   - Disable **Auto-launch media controls** in Wear settings so Spotify does not cover PaceGuard during audio ducking.
4. **On your Phone:** Open the **WATCH** tab to confirm node connectivity (`PING WATCH`), and check Health Connect + phone battery readiness.

### Step 2: Configure Your Athlete Profile, Intervals.icu & Shoe Rotation (**PROFILE** Tab)
1. **ATHLETE PHYSIOLOGY** starts collapsed with a quick summary (source tags, optional Threshold Pace badge, age/height/weight, HR baselines, cadence floor, and stride ceiling); tap **EDIT** to update **Age, Height, Weight, Resting HR, Max HR**, optional **LTHR**, **Cadence Floor** (`spm`), **Stride Ceiling** (`m`), footstrike/injury notes, primary goal, and alert **Breach / Cooldown** durations.
2. Review your calibrated **Karvonen Heart Rate Reserve (HRR)** or **Intervals.icu** zones (Z1–Z5), or tap **EDIT ZONES** to set manual bounds.
3. Under **INTERVALS.ICU TRAINING SYNC**, tap **CONFIGURE** to enter your Intervals.icu **API Key** and **Athlete ID** (default `0`), choose a `7D`/`14D`/`21D`/`30D` plan horizon, toggle **Import Run LTHR, Zones & Threshold Pace** and **Auto-Push Synced Plan to Watch**, then tap **SYNC NOW**.
4. Add shoes in **SHOE ROTATION** (model, stack height, heel drop, torsional feel, prior km); mileage accumulates automatically as you tag runs.

### Step 3: Build Workouts, Sync Schedule & Push to Watch (**WORKOUTS** Tab)
1. View your chronological **TRAINING SCHEDULE** (with **TODAY** highlighted and `INTERVALS.ICU` badges) above your **WORKOUT LIBRARY** (including 3 starter templates: *Continuous Aerobic Base*, *Progressive Run/Walk Intervals*, and *HR-Capped Easy Run*), or tap **NEW WORKOUT**.
2. Compose ordered blocks (`WARMUP`, `RUN`, `WALK`, `RECOVERY`, `COOLDOWN`) and nested `REPEAT (Nx)` groups.
3. For each block, configure:
   - **Trigger:** Time (`seconds`), Distance (`meters`), or `OPEN` (manual lap skip)
   - **Targets (optional):** Pace window (`min–max sec/km`), HR ceiling or target zone (Z1–Z5), cadence floor, and breathing cue (e.g., `3:2 rhythm`)
4. Tap **SYNC INTERVALS.ICU** (when configured) to refresh your calendar plan, or **PUSH TO WATCH** and wait for the badge to update (`SYNCED HH:MM`).

### Step 4: Run with PaceGuard on Your Watch
1. Select **MODE: SIDECAR** (with OHealth/native tracker started first) or **MODE: STANDALONE**.
2. Pick a workout from **TODAY'S PLAN**, **UPCOMING**, or **WORKOUTS**, or tap **FREE HR-CAPPED RUN** for an open Z2-guarded run.
3. Swipe between the 3 pages during your run:
   - **Page 1 (Primary Cockpit):** Outer progress/zone bezel arc, live HR + Zone badge, huge tabular Pace or Countdown timer, and Cadence/Distance.
   - **Page 2 (Telemetry Detail):** Elapsed active time, distance, average HR, current block, and next block preview.
   - **Page 3 (Controls):** **PAUSE/RESUME**, **NEXT** (skip block), **VOICE ON/MUTED** (keeps haptics active), and **HOLD TO END RUN** (1.5-second continuous press prevents accidental stops).
4. **Ambient Mode:** When the watch dims, PaceGuard switches to a pure `#000000` low-power display showing static high-contrast HR, pace, minutes, and distance.

### Step 5: Sync & Analyze Runs (**RUNS** Tab)
1. Tap **GRANT** (first run) to grant Health Connect read/write/history permissions, then tap **SYNC** (or **RE-SYNC** to force a full historical refresh).
2. Tap any run card to inspect:
   - **Core Metrics & Active Duration**
   - **Aerobic Efficiency Factor (EF)**, **Cardiac Drift (%)**, and **Estimated Stride Length** (with **OVERSTRIDE FLAG** if above your configured ceiling)
   - **HR Zone Distribution Bar**, **Pace vs. HR Dual Sparkline**, and **Structured Interval Splits**
   - **Post-Run Subjective Log:** Select pain/soreness areas (`NONE`, `CALVES`, `OUTER ANKLE`, `ACHILLES`, `KNEES`, `BREATHING`), **RPE (1–10)**, **Footwear**, and notes.
3. Tap **COPY TELEMETRY PROMPT** to copy a structured Markdown + JSON summary of your athlete profile, zones, shoe specs, run metrics, splits, alerts, and subjective notes to your clipboard for Gemini, NotebookLM, or any AI coach.

---

## Project Structure & Developer Commands

| Module | Package / Role |
| :--- | :--- |
| `:shared` | `dev.paceguard.shared` — `@Serializable` models, Data Layer constants, `IntervalsIcuMapper`, Karvonen HRR math, GPS pace smoother, cadence estimator, interval state machine, alert hysteresis engine |
| `:mobile` | `dev.paceguard.app` — Font-scale-adaptive Jetpack Compose M3 companion, `AppLoadingOverlay`, Room DB, encrypted DataStore, WorkManager, Intervals.icu API sync, Health Connect read/write/dedup, Wearable Data Layer bridge, Canvas charts |
| `:wear` | `dev.paceguard.app` — Wear Compose M3 watch app (`TODAY'S PLAN`, `UPCOMING`, and workout library), `PaceGuardRunService` (`FusedLocationProviderClient` + `SensorManager`), audio-ducking TTS, waveform haptics, Ambient mode |

### Build & Test (Windows PowerShell)

On a fresh clone, generate the local debug keystore once (required so `:mobile` and `:wear` share matching signatures for Wearable Data Layer sync):
```powershell
keytool -genkeypair -v -keystore signing/paceguard-debug.jks -storetype PKCS12 -alias paceguard -keyalg RSA -keysize 2048 -validity 10000 -storepass paceguard -keypass paceguard -dname "CN=PaceGuard Debug, O=PaceGuard, C=US"
```

Then build and run all unit tests:
```powershell
.\gradlew.bat assembleDebug testDebugUnitTest
```

See [SIDELOAD.md](SIDELOAD.md) for USB and Wireless ADB installation instructions on physical phones and Wear OS watches.
