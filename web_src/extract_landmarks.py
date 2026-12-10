"""Offline MediaPipe hand landmarks for the web demo.

Runs the app's own hand_landmarker.task (VIDEO mode, same thresholds as LandmarkEngine: 2 hands, 0.5/0.5/0.5)
on every frame of each clip in web/media/ and writes web/landmarks/<clip>.json:

  {"clip": "fist", "fps": 30.0, "w": 720, "h": 1280, "n": 213,
   "frames": [[t_ms, label, score, [x,y,z]*21 flat, [wx,wy,wz]*21 flat] | [t_ms, null], ...]}

label = MediaPipe's raw handedness label ("Left"/"Right", selfie convention); the page swaps it once for the
un-mirrored rear-camera clips, like LandmarkEngine.convertHands(imageMirrored = false). When MediaPipe returns
more than one hand, the highest-scoring one is kept. Numbers are rounded to 4 decimals.

Usage (from the repo root, after `pip install -r web_src/requirements.txt`):
    python web_src/extract_landmarks.py [clip ...]
"""
import json
import pathlib
import sys
import time

import cv2
import mediapipe as mp
from mediapipe.tasks import python as mp_python
from mediapipe.tasks.python import vision

ROOT = pathlib.Path(__file__).resolve().parents[1]
MEDIA = ROOT / "web" / "media"
OUT = ROOT / "web" / "landmarks"
MODEL = ROOT / "app" / "src" / "main" / "assets" / "hand_landmarker.task"


def r4(v):
    return round(float(v), 4)


def make_landmarker():
    opts = vision.HandLandmarkerOptions(
        base_options=mp_python.BaseOptions(model_asset_path=str(MODEL)),
        running_mode=vision.RunningMode.VIDEO,
        num_hands=2,
        min_hand_detection_confidence=0.5,
        min_hand_presence_confidence=0.5,
        min_tracking_confidence=0.5,
    )
    return vision.HandLandmarker.create_from_options(opts)


def extract(path: pathlib.Path):
    cap = cv2.VideoCapture(str(path))
    fps = cap.get(cv2.CAP_PROP_FPS) or 30.0
    w = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH)); h = int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT))
    frames = []
    det = 0
    infer_ms = 0.0
    lm = make_landmarker()  # fresh tracker per clip (VIDEO mode needs increasing timestamps)
    i = 0
    while True:
        ok, bgr = cap.read()
        if not ok:
            break
        t_ms = int(round(i * 1000.0 / fps))
        rgb = cv2.cvtColor(bgr, cv2.COLOR_BGR2RGB)
        img = mp.Image(image_format=mp.ImageFormat.SRGB, data=rgb)
        t0 = time.perf_counter()
        res = lm.detect_for_video(img, t_ms)
        infer_ms += (time.perf_counter() - t0) * 1000
        if res.hand_landmarks:
            k = max(range(len(res.hand_landmarks)), key=lambda j: res.handedness[j][0].score)
            cat = res.handedness[k][0]
            img_pts = [r4(c) for p in res.hand_landmarks[k] for c in (p.x, p.y, p.z)]
            wld_pts = [r4(c) for p in res.hand_world_landmarks[k] for c in (p.x, p.y, p.z)]
            frames.append([t_ms, cat.category_name, r4(cat.score), img_pts, wld_pts])
            det += 1
        else:
            frames.append([t_ms, None])
        i += 1
    cap.release()
    lm.close()
    return {"clip": path.stem, "fps": r4(fps), "w": w, "h": h, "n": len(frames), "frames": frames}, det, infer_ms


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    clips = sys.argv[1:] or sorted(p.stem for p in MEDIA.glob("*.mp4"))
    lines = []
    for name in clips:
        data, det, ms = extract(MEDIA / f"{name}.mp4")
        (OUT / f"{name}.json").write_text(json.dumps(data, separators=(",", ":")), encoding="utf-8")
        n = data["n"]
        line = f"{name}: {n} frames, detection {100.0 * det / max(n, 1):.1f}%, {ms / max(n, 1):.1f} ms/frame"
        print(line, flush=True)
        lines.append(line)
    print("summary: " + "; ".join(lines), flush=True)


if __name__ == "__main__":
    main()
