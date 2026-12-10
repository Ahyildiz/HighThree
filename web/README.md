# High Three — browser demo (HCI BLG 551E, Project 3)

An interactive copy of the High Three Android app that runs in any desktop browser. It uses the same screens,
wording, colours, "/// High Three" brand, "‹ Back" bar and radio chips. On a PC it is shown inside a phone frame;
on a narrow screen it fills the viewport. It is served as plain static files (relative URLs only, no build step,
no npm, no CDN, no WASM at runtime), e.g. at `https://highthree.ahyildiz.com/` or from any subpath.

## What is real and what is sample data
- **Camera feed = recorded video.** Wherever the app uses the camera, a clip of a real right hand (rear camera,
  720×1280, 30 fps) is played, labelled "Recorded camera feed (demo)".
- **Hand tracking is real but precomputed.** `web_src/extract_landmarks.py` ran MediaPipe Hand Landmarker (VIDEO
  mode, the app's own `app/src/main/assets/hand_landmarker.task`, same thresholds as the app) on **every frame** of
  each clip and wrote `landmarks/<clip>.json`. In the browser, the landmark frame for the video's current time is
  looked up (requestVideoFrameCallback, else requestAnimationFrame), the 21-point overlay is drawn on a canvas,
  and the angles are computed **live** from those landmarks.
- **The maths is ported 1:1 from the app** (`js/handmath.js`): `JointAngles` (PALM_FLEXION MCPs, thumb = MCP+IP,
  3-point PIP/DIP), the right-handed-geometry sign rule and handedness swap for un-mirrored rear-camera input,
  `ThumbDepthGate`, the One-Euro filter (Medium), and `HandCalibration` (two-point open/fist, per-joint median over
  the 1.5 s hold, validate rules, clamps). The five glove channels are thumb, index, middle, ring and little.
- **Sample data:** the textile glove (pairing, "5 sensors online", battery), the patients P-07 / P-12 / P-18 and
  P-07's two past "Open–close test" sessions (avg close time 2.1 s → 1.8 s, 5/5 reps both). They are marked
  "sample" in the UI.
- Calibrations, sessions, patients and settings persist in `localStorage`. **Reset demo** (beside the phone, or
  in Settings) clears them.

## Guided calibration
Five poses: open hand, fist, half bend, pinch, then a final open-hand hold. Each pose plays its clip in a loop. You
press **Capture**, a short lead-in counts down, and then the 1.5 s hold window from `clips.json` is judged on the
real landmark data:
- Open and fist set the per-joint open / fist calibration points (median over the hold, validated like the app).
  Half bend, pinch and the final hold are then judged with that calibration against the app's pose targets
  (`PoseProtocol.kt`). A target whose lower bound is 0 also accepts readings below 0, because readings clamp at −10°.
- A finger fails if its channel **moves more than the limit during the hold** (max − min): 30° for the fingers
  and 40° for the thumb. If exactly one finger fails, a named warning appears, and the other four readings are kept.
- Every guided run starts from the app's default calibration, so the result is the same each time.

**Tuning on the real clips (honest note):** a limit of about 15° was the first idea. On these recordings even
steady holds move 8–26° on the fingers and up to 34° on the thumb, because of MediaPipe frame-to-frame jitter and
the known thumb depth flips. A 15° limit would therefore fail almost every capture. The drifting pinch clip moves the
index by 36° over its hold window, so 30° (fingers) / 40° (thumb) separates the two cases: the index warning
comes from the data, and every other capture passes. The margin is real but not large (index 36° vs. limit 30°;
the largest pass is the thumb's 34° in the half bend, limit 40°). The windows were picked with
`web_src/analyze.html`, which dumps the per-frame angles.

| step | clip | window (s) | result on the real data |
|---|---|---|---|
| open hand | open.mp4 | 2.0–3.5 | pass |
| fist | fist.mp4 | 3.8–5.3 | pass |
| half bend | half.mp4 | 0.6–2.1 | pass |
| pinch | pinch_drift.mp4 | 3.7–5.2 | **index warning** (moved 36°) |
| retry index | pinch_retry.mp4 | 4.2–5.7 | pass (14°) |
| final hold | hold.mp4 | 0.8–2.3 | pass |
| Track | sequence.mp4 | loop | live readings |

To swap clips, put them in `media/`, run `python web_src/extract_landmarks.py` (after `pip install -r web_src/requirements.txt`), and edit
`clips.json`.

## Demo flow
1. Devices › Textile glove › Pair device › Right hand › pairing › "Device connected" › Later. Home now shows
   the glove.
2. Home › Start calibration › preparation (patient, glove side, phone placement) › Camera access › five poses.
   The pinch warns on the index finger.
3. Inspect the reading (index trace with the "moved" mark) › Back › Retry index only › final hold › Results 5/5.
4. Change patient › P-12 › Save calibration › Open Sessions. The latest glove record shows P-12 and the
   timeline (warning, retry, save).
5. Patients › P-07 › Compare two sessions. Use + Patient to add one; the new patient shows "No activity yet".
6. Track: `sequence.mp4` in a loop with the overlay and the five live glove-channel readings (or all 14 joints).
7. Home › Wearable demo · Squat (or Track › Leg R › "See it with a real textile sensor"): the recorded textile
   leg-sleeve squat (`squat/squat.mp4`, face blurred, + `squat/squat.json`). Calibrate: stand upright, then deep
   squat, each captured automatically after a 1.5 s steady hold; an implausible span warns with Retry deep squat.
   The live view shows calibrated sensor vs camera (MediaPipe) vs reference markers per joint, with r / MAE over
   the clip; Save stores it as a "Squat · textile sensors" session. Built by `../web_src/build_squat.py` from the
   private `squat_src/` folder (not published).

Exercises open "Under development". Settings has the language (EN/TR main labels), Reset calibration and
Reset demo.

## Run locally
```
cd web
python -m http.server 8000
```
Open `http://localhost:8000/`. It must be served over HTTP; opening the file directly cannot load the JSON.

## Self-test
`http://localhost:8000/?autotest=1` (add `&fast=1` for 2× clips) drives the whole flow by clicking the real buttons.
It writes a report into `<pre id="autotest">` and console.log (landmark load ms; per clip: frames, detection rate,
maths ms/frame avg/p95; every capture with per-finger values; the index warning; retry; Results 5/5; P-12 in
Sessions; P-07 comparison; Track fps over 5 s; total ms). The report ends in `AUTOTEST PASS` or
`AUTOTEST FAIL <reasons>`. It uses its own localStorage key, so your demo state is untouched.

Headless (no GPU), from the repo root: `bash web_src/run_autotest.sh [fast] [timeronly] [tickms=N]`, which uses Edge/Chromium
headless and prints the report. Screenshots of each step: `python web_src/shots.py <dir>`,
while `web/` is served on 127.0.0.1:8766.

Frame timing: the feed is driven by a 30 Hz timer that reads `video.currentTime` and processes every landmark frame
up to it; requestVideoFrameCallback / requestAnimationFrame only add smoother drawing. Tracking and captures
therefore depend on video time alone and also work in a throttled (background / occluded) browser window. A video
that stops advancing for 2 s is restarted. Test-only flags: `&timeronly=1` disables rVFC/rAF (simulates throttling),
`&tickms=N` changes the timer period. The Track self-test reports landmark frames processed per video second
(pass >= 25) and presented fps as info.

Notes: `python -m http.server` does not support HTTP Range requests, so a seek outside the buffered part of a clip
is skipped and the clip plays into the capture window instead (up to one clip length of waiting). nginx supports
Range requests, so this does not happen when the site is deployed.

## Files
`index.html`, `styles.css`, `clips.json`, `js/app.js` (screens, navigation, guided logic, storage),
`js/feed.js` (video + landmark lookup + overlay + capture window), `js/handmath.js` (ported maths),
`js/squat.js` (squat data, sensor calibration, video feed), `js/autotest.js`, `media/` (clips), `squat/`, `landmarks/` (precomputed MediaPipe output). Tools in `../web_src/`.
