# /// High Three

**High Three** is a phone app for calibrating and recording wearable sensors, built as the group project of
**HCI BLG 551E (Human–Computer Interaction), Istanbul Technical University, Fall 2026**.

The target hardware is a textile sensor glove. While the glove input is still being built, the phone camera stands
in for it: MediaPipe tracks the hand (and arms and legs), and the app turns the landmarks into the same five finger
channels the glove will deliver. The whole clinician workflow runs on that data: guided calibration, patients,
sessions and live tracking.

**Team:** Ahmet Hakan Yıldız · Ahmed Alhammami · Yunus Karatepe

| Home | Patients | Sessions | Settings |
|---|---|---|---|
| ![Home](docs/screens/01_home.png) | ![Patients](docs/screens/03_patients.png) | ![Sessions](docs/screens/04_sessions.png) | ![Settings](docs/screens/05_settings.png) |

## Features

- **Information architecture:** five tabs (Home · Track · Patients · Sessions · Settings). Every sub-page has the
  same "‹ Back" bar, single choices are radio chips, and the app uses one accent colour.
- **Guided 5-pose calibration:** open hand → fist → half bend → pinch → reopen (arms and legs have their own five
  poses). Each pose is captured after a 1.5 s stable hold and judged per finger against a target range. If one finger
  fails (out of range, moved, or left the frame), a **named warning** appears ("Index finger moved …"). You can
  inspect its trace and **retry only that finger**, which keeps the other readings, or skip it. The results screen
  shows 5/5 channels and their range of motion, and you pick a patient before saving.
- **Per-joint hand calibration:** the open and fist poses set two points per joint (the median over the hold
  window, not a single frame). Implausible points are rejected and fall back to defaults. Readings are clamped to
  anatomical limits.
- **Patients:** list, add (with ID validation), a patient's history, and a comparison of two sessions.
- **Sessions:** saved calibrations and recordings, each with an event **timeline** (start, captures, warnings,
  retries, save).
- **Track:** live camera view with a skeleton overlay and joint angles; body part Auto / Hand L/R / Arm L/R / Leg
  L/R; five glove-channel readings or all 14 hand joints; fps and model latency.
- **Wearable demo · Squat:** a real recording of a textile capacitive leg sleeve (knee + hip sensors) during six
  squats, replayed in sync with a face-blurred video. A two-pose calibration (stand upright, deep squat; 1.5 s steady
  hold each, captured automatically) maps each sensor's capacitance to degrees; the live view compares the calibrated
  sensor, MediaPipe Pose and the skin-marker reference (knee r 0.92 / hip r 0.91 sensor vs markers). Open it from Home
  or from Track with a leg selected.
- **EN / TR:** the main labels (tabs, titles, buttons) are available in English and Turkish.
- **Settings:** language, model (lite/full pose), GPU/CPU delegate, camera, smoothing, and resetting the calibration.

Under the hood, MediaPipe runs in LIVE_STREAM mode on CameraX frames (GPU with a CPU fallback). Angles are
smoothed with a One-Euro filter. A thumb-depth gate rides over MediaPipe's brief thumb flips, and a handedness
smoother stops the left/right label from flickering.

## Try it

### Web demo (no install)
**https://highthree.ahyildiz.com** is a browser copy of the app with the same screens and flow. A recorded video of a
real hand plays the role of the camera. Its MediaPipe hand landmarks were precomputed for every frame, and the
joint angles, calibration and warnings are computed **live** in the browser with the app's own maths ported 1:1.

### Android app
Download the APK from this repository's **[Releases](../../releases)** page.
- Android 8.0 (API 26) or newer, 64-bit ARM (arm64-v8a).
- Allow installs from unknown sources for your browser or file manager, then open the APK.
- Grant the camera permission when asked.

## Build

Requirements: JDK 17 and Android SDK 34 (set `ANDROID_HOME`, or write `sdk.dir=...` into `local.properties`).

```bash
./gradlew assembleDebug          # -> app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # JVM unit tests (angles, filter, calibration, protocol, store, overlay maths)
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Every native library in the APK is 16 KB page-aligned. To check: `python tools/check_so_align.py app/build/outputs/apk/debug/app-debug.apk`.

### On-device self-test
```bash
adb shell am start -n edu.itu.softsensors.highthree/.MainActivity --ez autotest true
adb shell cat /sdcard/Android/data/edu.itu.softsensors.highthree/files/autotest.log   # ends with AUTOTEST DONE
```
The self-test loads the models and runs detection on the bundled test images. It also measures the pose, hand and
overlay timings (avg/p95) and the live fps, and checks the palm-normal sign when a hand is in view. It writes the
same lines to logcat (`adb logcat -s HT`). `tools/phone.ps1` (PowerShell) wraps install / autotest / pull over USB
or Wireless debugging.

## Web demo: run locally

```bash
cd web
python -m http.server 8000      # then open http://localhost:8000/
```
- `http://localhost:8000/?autotest=1` (add `&fast=1` to play the clips at 2× speed) clicks through the whole
  flow and ends with `AUTOTEST PASS`. To run the same test headless with Edge or Chromium:
  `bash web_src/run_autotest.sh` (set `BROWSER=` to the browser executable).
- To regenerate the landmarks: `pip install -r web_src/requirements.txt`, then `python web_src/extract_landmarks.py`.
  This runs the app's `hand_landmarker.task` on every frame of `web/media/*.mp4` and writes `web/landmarks/*.json`.
  `web_src/analyze.html` dumps the per-frame angles that were used to choose the capture windows in `web/clips.json`.
- See [`web/README.md`](web/README.md) for details.

## Project structure

```
app/                         Android app (Kotlin, Jetpack Compose, CameraX, MediaPipe tasks-vision)
  src/main/java/.../highthree/
    vision/                  landmark engine, joint angles, hand calibration, filters, body parts
    calib/                   guided 5-pose protocol (pure state machine) + session glue
    data/                    patients, sessions, settings (JSON in app storage)
    sensor/                  interface for the future glove source
    ui/                      screens, overlay, components, theme, EN/TR strings
  src/main/assets/           MediaPipe models + self-test images
  src/test/                  JVM unit tests + recorded-hand fixtures
web/                         static browser demo (HTML/CSS/JS, clips, precomputed landmarks)
web_src/                     tools that produced the web demo (landmark extraction, squat build, autotest, screenshots)
tools/                       APK alignment check, calibration-from-CSV, phone helper script
docs/data/                   joint-angle recordings behind the default calibration and the test fixtures
docs/screens/                screenshots
```

## What is real and what is sample data

- **Real:** camera tracking, joint angles, calibration, the guided protocol with its warnings and retries, and
  storage of the sessions you save.
- **Recorded, not live:** the squat demo replays one recorded textile-sensor session (Participant S-01, face
  blurred); its calibration runs on that recording.
- **Not built yet:** the textile glove input. The camera-based finger channels stand in for it (`sensor/SensorSource.kt`
  is where the glove source will plug in).
- **Sample data:** the seeded patients (P-07, P-12, P-18) and, in the web demo, the glove pairing and the past
  sessions. They are marked "sample". The default hand calibration comes from recordings of a single person
  (`docs/data/`).
- This is a course prototype, **not a medical device**.

## Credits and licenses

- Code: [MIT](LICENSE) © 2026 the High Three team.
- **MediaPipe** (Google): the `tasks-vision` library and the model files `hand_landmarker.task`,
  `pose_landmarker_full.task` and `pose_landmarker_lite.task` in `app/src/main/assets/` are under the
  [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) (see [NOTICE](NOTICE)).
- AndroidX / Jetpack Compose, CameraX, Navigation and kotlinx.serialization are under the Apache License 2.0.
- The demo clips, screenshots and joint recordings are the team's own.
