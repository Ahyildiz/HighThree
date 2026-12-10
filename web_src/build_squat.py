"""Builds the "Wearable demo · Squat" data from the private squat_src/ folder.

Inputs (squat_src/, private, never published):
  - the 30.6 s sagittal squat clip (WhatsApp copy, 478x850) + its full-resolution camera original (same 912 frames)
  - output/<clip>_angles.csv: marker positions + knee/hip flexion (raw + smooth5) from the lab's tracking tool
  - sensor_data_*.xlsx: textile capacitive sensors, board 2: S2_C0 = knee, S2_C2 = hip (pF)
  - joint_angle_tracker.py: the paper's tool; its align_sensor() is reused for the sensor <-> video alignment

Outputs:
  - web/squat/squat.mp4 + squat.json, copied to app/src/main/assets/squat/ (face-blurred clip, H.264, 720 px tall)
  - squat_src/check/blur_sheet.jpg (contact sheet of the shipped clip), squat_src/check/build_report.txt

Alignment: the paper's figures use the linear alignment sensor t = video t + 124.80 s (scale 1, no warp); that
reproduces r = 0.920 (knee) / 0.912 (hip), so it is used here. The auto-fit + per-rep warp of align_sensor() is
reported for information only.

Usage (from HighThree_Tracker/):  web_src/.venv/Scripts/python web_src/build_squat.py
"""
import importlib.util
import json
import pathlib
import shutil
import subprocess
import sys
import time

import cv2
import numpy as np
import pandas as pd

ROOT = pathlib.Path(__file__).resolve().parents[1]
SRC = ROOT / "squat_src"
CLIP = SRC / "WhatsApp Video 2026-11-02 at 15.26.11.mp4"          # 478x850, the clip the markers were tracked on
FULL = SRC / "20260928_141626.mp4"                                 # its 8K camera original (same 912 frames)
ANGLES = SRC / "output" / "WhatsApp_Video_2026-11-02_at_15.26.11_angles.csv"
SENSOR = SRC / "sensor_data_2026-02-25_14-46-42-SQUAD-2 (1).xlsx"
POSE_MODEL = ROOT / "app" / "src" / "main" / "assets" / "pose_landmarker_full.task"
OUT_WEB = ROOT / "web" / "squat"
OUT_APP = ROOT / "app" / "src" / "main" / "assets" / "squat"
CHECK = SRC / "check"

OFFSET_S = 124.80      # paper alignment: sensor time = video time + 124.80 s
SCALE = 1.0
OUT_H = 720            # shipped clip height
CRF = 26
POINTS = ["Shoulder", "Hip", "Knee", "Ankle", "Toe"]

# calibration protocol constants written into squat.json (shared by app + web)
HOLD_MS = 1500
# "inside the pose" is judged by the camera reference (marker) angles; the clip's standing phases last only
# ~1.2-1.5 s at < 35 deg, so the gates are wide and the 1.5 s steadiness is judged on the sensor signal itself
STAND_GATE = {"knee_max": 50.0, "hip_max": 50.0}      # reference angles inside "Stand upright"
SQUAT_GATE = {"knee_min": 90.0, "hip_min": 90.0}      # reference angles inside "Deep squat"
STEADY_FRAC = 0.15     # steady = pF range over the hold window <= 15 % of the expected stand->squat span
EXPECT_STAND, EXPECT_SQUAT = 25.0, 115.0              # strict angle bands for the expected pF levels/spans
MIN_SPAN_FRAC = 0.5    # plausible = captured span >= 50 % of the expected span (same sign)
CLAMP = {"min": -10.0, "knee_max": 155.0, "hip_max": 140.0}   # anatomical deep squat (knee 140, hip 125) + 15


def ffmpeg_exe():
    import imageio_ffmpeg
    return imageio_ffmpeg.get_ffmpeg_exe()


def load_paper_tool():
    spec = importlib.util.spec_from_file_location("jat", SRC / "joint_angle_tracker.py")
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


def corr(a, b):
    ok = np.isfinite(a) & np.isfinite(b)
    return float(np.corrcoef(a[ok], b[ok])[0, 1])


def mae(a, b):
    ok = np.isfinite(a) & np.isfinite(b)
    return float(np.mean(np.abs(a[ok] - b[ok])))


def bar(k, n, t0, what):
    el = time.perf_counter() - t0
    eta = el / max(k, 1) * (n - k)
    sys.stdout.write(f"\r  {what} [{'#' * (30 * k // n):30s}] {k}/{n}  {el:5.1f} s  eta {eta:4.0f} s ")
    sys.stdout.flush()
    if k == n:
        sys.stdout.write("\n")


# ------------------------------------------------------------------ MediaPipe Pose (offline, every frame)
def run_pose(path, n_expected):
    import mediapipe as mp
    from mediapipe.tasks import python as mp_python
    from mediapipe.tasks.python import vision
    opts = vision.PoseLandmarkerOptions(
        base_options=mp_python.BaseOptions(model_asset_path=str(POSE_MODEL)),
        running_mode=vision.RunningMode.VIDEO, num_poses=1,
        min_pose_detection_confidence=0.5, min_pose_presence_confidence=0.5, min_tracking_confidence=0.5)
    lm = vision.PoseLandmarker.create_from_options(opts)
    cap = cv2.VideoCapture(str(path))
    fps = cap.get(cv2.CAP_PROP_FPS)
    out = []          # per frame: (33, 4) x, y, z, visibility or None
    i = 0
    ms = []
    t0 = time.perf_counter()
    while True:
        ok, bgr = cap.read()
        if not ok:
            break
        img = mp.Image(image_format=mp.ImageFormat.SRGB, data=cv2.cvtColor(bgr, cv2.COLOR_BGR2RGB))
        ta = time.perf_counter()
        res = lm.detect_for_video(img, int(round(i * 1000.0 / fps)))
        ms.append((time.perf_counter() - ta) * 1000)
        out.append(np.array([[p.x, p.y, p.z, p.visibility] for p in res.pose_landmarks[0]], np.float64)
                   if res.pose_landmarks else None)
        i += 1
        if i % 50 == 0 or i == n_expected:
            bar(i, n_expected, t0, "MediaPipe pose")
    cap.release()
    lm.close()
    return out, float(np.mean(ms))


def inner(a, b, c):
    v1, v2 = a - b, c - b
    cross = v1[..., 0] * v2[..., 1] - v1[..., 1] * v2[..., 0]
    return np.degrees(np.arctan2(np.abs(cross), (v1 * v2).sum(-1)))


# ------------------------------------------------------------------ head box for the face blur
def head_boxes(pose, n, shoulder_px, w, h):
    """Per-frame blur box (x0, y0, x1, y1) in clip pixels covering the whole head plus the neck down to the shoulders.
    MediaPipe's head landmarks (0-10) sit on the face only (front of the profile), so the head is built from them:
    head unit s = max(landmark spread, 1.1 x face-to-shoulder distance, 8% of the frame height); the head reaches 1.1
    s behind the face (direction from nose vs ears) and 0.6 s above the eyes. Margins: 0.9 s further up, 0.6 s to the
    back and to the front, down to the lower shoulder. Frames without a detection keep the previous box; over time the
    box only grows within a 0.6 s window (min/max filter), then a light Gaussian."""
    raw = np.full((n, 4), np.nan)
    for i, p in enumerate(pose):
        if p is None:
            continue
        head = p[:11, :2] * [w, h]
        shs = p[11:13, :2] * [w, h]
        c = head.mean(0)
        s = max(np.ptp(head[:, 0]), np.ptp(head[:, 1]), 1.1 * np.linalg.norm(c - shs.mean(0)), 0.08 * h)
        facing = 1.0 if head[0, 0] >= head[7:9, 0].mean() else -1.0     # +1: face points to +x
        front = (head[:, 0].max() if facing > 0 else head[:, 0].min()) + facing * 0.6 * s
        back = (head[:, 0].min() if facing > 0 else head[:, 0].max()) - facing * (1.1 * s + 0.6 * s)
        x0, x1 = min(front, back), max(front, back)
        x0 = min(x0, shs[:, 0].min() - 0.2 * s); x1 = max(x1, shs[:, 0].max() + 0.2 * s)   # neck/shoulder line
        y0 = head[:, 1].min() - 0.6 * s - 0.9 * s
        y1 = max(shs[:, 1].max(), head[:, 1].max() + 0.8 * s) + 0.1 * s
        raw[i] = [x0, y0, x1, y1]
    last = None
    for i in range(n):
        if np.isfinite(raw[i, 0]):
            last = raw[i].copy()
        elif last is not None:
            raw[i] = last
    first = next(i for i in range(n) if np.isfinite(raw[i, 0]))
    raw[:first] = raw[first]
    from scipy.ndimage import gaussian_filter1d, maximum_filter1d, minimum_filter1d
    sm = np.empty_like(raw)
    sm[:, :2] = minimum_filter1d(raw[:, :2], 19, axis=0)
    sm[:, 2:] = maximum_filter1d(raw[:, 2:], 19, axis=0)
    sm = gaussian_filter1d(sm, 2.0, axis=0, mode="nearest")
    # Safety band from the skin marker on the shoulder: MediaPipe's head box sat too low when the participant leaned
    # forward (hair visible above it in the squat frames). The head is always above the shoulder marker, and the
    # background there is a blank wall, so everything from the top of the frame down to the shoulder marker
    # (+ margin), within +-0.35 frame widths of it, is blurred as well (union with the landmark box).
    sh = np.asarray(shoulder_px, float)
    band = np.stack([sh[:, 0] - 0.35 * w, np.zeros(n), sh[:, 0] + 0.35 * w, sh[:, 1] + 0.04 * h], axis=1)
    band[:, 2:] = maximum_filter1d(band[:, 2:], 19, axis=0)
    band[:, :1] = minimum_filter1d(band[:, :1], 19, axis=0)
    out = sm.copy()
    out[:, 0] = np.minimum(sm[:, 0], band[:, 0]); out[:, 1] = np.minimum(sm[:, 1], band[:, 1])
    out[:, 2] = np.maximum(sm[:, 2], band[:, 2]); out[:, 3] = np.maximum(sm[:, 3], band[:, 3])
    return out


BLOCK_PX = 48   # pixelation block in the 720 px output: the head becomes ~2x2 blocks (hair, ear and head shape not recognisable)


def blur_frame(img, box, k):
    """Strong pixelation (BLOCK_PX blocks) + Gaussian inside the head-and-neck box; box in clip pixels scaled by k."""
    H, W = img.shape[:2]
    x0, y0, x1, y1 = (int(round(v * k)) for v in box)
    x0, y0, x1, y1 = max(0, x0), max(0, y0), min(W, x1), min(H, y1)
    if x1 - x0 < 2 or y1 - y0 < 2:
        return img
    roi = img[y0:y1, x0:x1]
    bs = BLOCK_PX
    small = cv2.resize(roi, (max(1, roi.shape[1] // bs), max(1, roi.shape[0] // bs)), interpolation=cv2.INTER_AREA)
    pix = cv2.resize(small, (roi.shape[1], roi.shape[0]), interpolation=cv2.INTER_NEAREST)
    pix = cv2.GaussianBlur(pix, (0, 0), 14)
    img[y0:y1, x0:x1] = pix   # hard edge: no feathered fringe that could show the hair line
    return img


# ------------------------------------------------------------------ reference run of the two-pose calibration
def simulate_calibration(data):
    """Same rules as calib/SensorCalibration.kt and web/js/squat.js: feed the 30 Hz timeline from t = 0; a pose is
    captured when the reference angles are inside its gate and both pF signals stay within the steady range for
    hold_ms; the captured values are per-sensor medians (pF and reference angle) over that window."""
    M = data["meta"]["calibration"]
    t = np.array(data["t"]) * 1000
    pf = {j: np.array(data[f"{j}_pf"], float) for j in ("knee", "hip")}
    ref = {j: np.array(data[f"{j}_deg_video"], float) for j in ("knee", "hip")}
    steady = {j: abs(M["expected"][j]["span_pf"]) * M["steady_frac"] for j in pf}

    def inside(i, p):
        if p == "stand":
            return ref["knee"][i] < M["stand_gate"]["knee_max"] and ref["hip"][i] < M["stand_gate"]["hip_max"]
        return ref["knee"][i] > M["squat_gate"]["knee_min"] and ref["hip"][i] > M["squat_gate"]["hip_min"]
    caps, pose, win = {}, "stand", []
    for i in range(len(t)):
        if pose is None:
            break
        if not inside(i, pose):
            win = []
            continue
        win.append(i)
        while any(np.ptp(pf[j][win]) > steady[j] for j in pf):
            win.pop(0)
        if t[win[-1]] - t[win[0]] >= M["hold_ms"]:
            caps[pose] = {"t_s": round(t[i] / 1000, 3), "frame": i, **{f"{j}_pf": round(float(np.median(pf[j][win])), 2) for j in pf},
                          **{f"{j}_deg": round(float(np.median(ref[j][win])), 2) for j in pf}}
            pose, win = ("squat" if pose == "stand" else None), []
    assert len(caps) == 2, f"reference run captured only {list(caps)}"
    stats = {}
    for j in pf:
        a, b = caps["stand"], caps["squat"]
        deg = a[f"{j}_deg"] + (pf[j] - a[f"{j}_pf"]) / (b[f"{j}_pf"] - a[f"{j}_pf"]) * (b[f"{j}_deg"] - a[f"{j}_deg"])
        deg = np.clip(deg, M["clamp"]["min"], M["clamp"][f"{j}_max"])
        stats[j] = {"r": round(corr(deg, ref[j]), 3), "mae": round(mae(deg, ref[j]), 2)}
    return {**caps, "stats": stats}


# ------------------------------------------------------------------ main
def main():
    T = {}
    rep = []

    def say(s):
        print(s, flush=True)
        rep.append(s)

    t = time.perf_counter()
    jat = load_paper_tool()
    csv = pd.read_csv(ANGLES)
    cap = cv2.VideoCapture(str(CLIP))
    fps = cap.get(cv2.CAP_PROP_FPS)
    n = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
    cw, ch = int(cap.get(3)), int(cap.get(4))
    cap.release()
    assert len(csv) == n, f"angle CSV has {len(csv)} rows, clip {n} frames"
    tv = np.arange(n) / fps
    pts = np.stack([csv[[f"{p}_x", f"{p}_y"]].to_numpy(float) for p in POINTS], axis=1)   # (n, 5, 2) clip px
    knee_ref = csv["Knee flexion_smooth5_deg"].to_numpy(float)
    hip_ref = csv["Hip flexion_smooth5_deg"].to_numpy(float)
    say(f"clip: {CLIP.name} {cw}x{ch} {n} frames @ {fps:.4f} fps ({n / fps:.2f} s); angle CSV rows {len(csv)} (matches)")
    T["load"] = time.perf_counter() - t

    # ---- sensor alignment: paper (linear 124.80 s) + the tool's auto/warp for information
    t = time.perf_counter()
    ang = {"Knee flexion": knee_ref, "Hip flexion": hip_ref}
    sync = jat.align_sensor(str(SENSOR), tv, ang, offset=OFFSET_S, scale=SCALE, warp=False)
    knee_pf = np.interp(sync["tsf"], sync["ts"], sync["vals"]["Knee flexion"])
    hip_pf = np.interp(sync["tsf"], sync["ts"], sync["vals"]["Hip flexion"])
    r_knee, r_hip = corr(knee_pf, knee_ref), corr(hip_pf, hip_ref)
    auto = jat.align_sensor(str(SENSOR), tv, ang)
    ak = corr(np.interp(auto["tsf"], auto["ts"], auto["vals"]["Knee flexion"]), knee_ref)
    ah = corr(np.interp(auto["tsf"], auto["ts"], auto["vals"]["Hip flexion"]), hip_ref)
    say(f"sensor alignment (paper): sensor t = video t + {OFFSET_S:.2f} s, scale {SCALE}: r knee {r_knee:.3f}, hip {r_hip:.3f}")
    say(f"  (info) tool auto-fit + warp: offset {auto['offset']:.3f} s, scale {auto['scale']:.4f}: r knee {ak:.3f}, hip {ah:.3f}")
    T["align"] = time.perf_counter() - t

    # ---- MediaPipe Pose offline on the clip the markers were tracked on
    t = time.perf_counter()
    pose, pose_ms = run_pose(CLIP, n)
    det = sum(p is not None for p in pose)
    L = {"L": (11, 23, 25, 27), "R": (12, 24, 26, 28)}   # shoulder, hip, knee, ankle
    vis = {s: np.nanmean([p[list(ix), 3].mean() for p in pose if p is not None]) for s, ix in L.items()}
    side = max(vis, key=vis.get)
    ix = L[side]
    P = np.full((n, 4, 2), np.nan)
    for i, p in enumerate(pose):
        if p is not None:
            P[i] = p[list(ix), :2] * [cw, ch]
    knee_mp_raw = 180 - inner(P[:, 1], P[:, 2], P[:, 3])
    hip_mp_raw = 180 - inner(P[:, 0], P[:, 1], P[:, 2])
    knee_mp, hip_mp = jat.smooth(knee_mp_raw, 5), jat.smooth(hip_mp_raw, 5)
    mp_stats = {
        "knee": {"r": corr(knee_mp, knee_ref), "mae": mae(knee_mp, knee_ref), "r_raw": corr(knee_mp_raw, knee_ref), "mae_raw": mae(knee_mp_raw, knee_ref)},
        "hip": {"r": corr(hip_mp, hip_ref), "mae": mae(hip_mp, hip_ref), "r_raw": corr(hip_mp_raw, hip_ref), "mae_raw": mae(hip_mp_raw, hip_ref)},
    }
    say(f"MediaPipe Pose (full, VIDEO): detection {100 * det / n:.1f}%, {pose_ms:.1f} ms/frame; side facing camera: "
        f"{'left' if side == 'L' else 'right'} (mean visibility L {vis['L']:.2f} / R {vis['R']:.2f})")
    for j in ("knee", "hip"):
        m = mp_stats[j]
        say(f"  MediaPipe vs markers {j}: r {m['r']:.3f}, MAE {m['mae']:.1f} deg (smooth5); raw r {m['r_raw']:.3f}, MAE {m['mae_raw']:.1f} deg")
    T["mediapipe pose"] = time.perf_counter() - t

    # ---- face blur on the full-resolution original, scaled to 720 px tall
    t = time.perf_counter()
    boxes = head_boxes(pose, n, pts[:, 0], cw, ch)
    ff = ffmpeg_exe()
    out_w = int(round(OUT_H * cw / ch / 2)) * 2
    k = OUT_H / ch
    OUT_WEB.mkdir(parents=True, exist_ok=True)
    mp4 = OUT_WEB / "squat.mp4"
    # passthrough: one output frame per decoded frame (the original is VFR; the default CFR would duplicate frames)
    dec = subprocess.Popen([ff, "-hide_banner", "-loglevel", "error", "-i", str(FULL), "-fps_mode", "passthrough", "-vf",
                            f"scale={out_w}:{OUT_H}:flags=area", "-f", "rawvideo", "-pix_fmt", "bgr24", "-"],
                           stdout=subprocess.PIPE)
    enc = subprocess.Popen([ff, "-hide_banner", "-loglevel", "error", "-y", "-f", "rawvideo", "-pix_fmt", "bgr24",
                            "-s", f"{out_w}x{OUT_H}", "-framerate", f"{fps:.6f}", "-i", "-", "-an",
                            "-c:v", "libx264", "-preset", "slow", "-crf", str(CRF), "-pix_fmt", "yuv420p",
                            "-profile:v", "main", "-movflags", "+faststart", str(mp4)], stdin=subprocess.PIPE)
    fsz = out_w * OUT_H * 3
    # frame-alignment check full-res vs clip (grey thumbnails) on three frames
    capc = cv2.VideoCapture(str(CLIP))
    clip_thumbs = []
    while True:
        ok, fr = capc.read()
        if not ok:
            break
        clip_thumbs.append(cv2.resize(cv2.cvtColor(fr, cv2.COLOR_BGR2GRAY), (60, 107)).astype(np.float32))
    capc.release()
    checks = {}
    i = 0
    t0 = time.perf_counter()
    while True:
        buf = dec.stdout.read(fsz)
        if len(buf) < fsz:
            break
        img = np.frombuffer(buf, np.uint8).reshape(OUT_H, out_w, 3).copy()
        if i in (100, 450, 800):
            g = cv2.resize(cv2.cvtColor(img, cv2.COLOR_BGR2GRAY), (60, 107)).astype(np.float32)
            checks[i] = {d: float(np.corrcoef(g.ravel(), clip_thumbs[i + d].ravel())[0, 1]) for d in (-2, -1, 0, 1, 2)}
        img = blur_frame(img, boxes[min(i, n - 1)], k)
        enc.stdin.write(img.tobytes())
        i += 1
        if i % 50 == 0 or i == n:
            bar(i, n, t0, "blur + encode ")
    enc.stdin.close()
    enc.wait()
    dec.wait()
    assert i == n, f"full-res original gave {i} frames, clip {n}"
    best = {f: max(c, key=c.get) for f, c in checks.items()}
    say(f"full-res original {FULL.name}: {i} frames (= clip); frame offset check vs clip at frames 100/450/800: "
        + ", ".join(f"{f}:{best[f]:+d} (r {checks[f][best[f]]:.3f})" for f in checks))
    assert all(v == 0 for v in best.values()), "full-res original is not frame-aligned with the clip"
    size_mb = mp4.stat().st_size / 1e6
    say(f"blurred clip: {mp4.relative_to(ROOT)} {out_w}x{OUT_H} H.264 CRF {CRF} faststart, no audio, {size_mb:.2f} MB")
    T["blur + encode"] = time.perf_counter() - t

    # ---- contact sheet from the shipped file
    t = time.perf_counter()
    CHECK.mkdir(parents=True, exist_ok=True)
    stand = np.where(knee_ref < 25)[0]
    picks = set(np.linspace(0, n - 1, 13).astype(int).tolist())
    picks |= {int(np.argmax(knee_ref)), int(np.argmax(hip_ref)), int(stand[len(stand) // 2]), int(stand[-1])}
    picks = sorted(picks)
    cap = cv2.VideoCapture(str(mp4))
    frames = []
    j = 0
    while True:
        ok, fr = cap.read()
        if not ok:
            break
        if j in picks:
            tw = 200
            th = int(round(fr.shape[0] * tw / fr.shape[1]))
            tile = cv2.resize(fr, (tw, th), interpolation=cv2.INTER_AREA)
            cv2.rectangle(tile, (0, 0), (tw, 20), (0, 0, 0), -1)
            cv2.putText(tile, f"f{j} {j / fps:.1f}s knee {knee_ref[j]:.0f}", (4, 14), cv2.FONT_HERSHEY_SIMPLEX, 0.4, (255, 255, 255), 1, cv2.LINE_AA)
            frames.append(tile)
        j += 1
    cap.release()
    cols = 6
    while len(frames) % cols:
        frames.append(np.zeros_like(frames[0]))
    sheet = np.vstack([np.hstack(frames[r:r + cols]) for r in range(0, len(frames), cols)])
    cv2.imwrite(str(CHECK / "blur_sheet.jpg"), sheet, [cv2.IMWRITE_JPEG_QUALITY, 90])
    # full-size crops of the head region on the deepest squat + a standing frame, for a close check
    crops = []
    cap = cv2.VideoCapture(str(mp4))
    j = 0
    want = sorted({int(np.argmax(knee_ref)), int(np.argmax(hip_ref)), int(stand[len(stand) // 2]), 0, n // 3, 2 * n // 3, n - 1})
    while True:
        ok, fr = cap.read()
        if not ok:
            break
        if j in want:
            b = boxes[j] * k
            mx, my = 0.4 * (b[2] - b[0]), 0.4 * (b[3] - b[1])
            x0, y0 = int(max(0, b[0] - mx)), int(max(0, b[1] - my))
            x1, y1 = int(min(fr.shape[1], b[2] + mx)), int(min(fr.shape[0], b[3] + my))
            crops.append(cv2.resize(fr[y0:y1, x0:x1], (240, 300)))
        j += 1
    cap.release()
    cv2.imwrite(str(CHECK / "blur_heads.jpg"), np.hstack(crops), [cv2.IMWRITE_JPEG_QUALITY, 92])
    say(f"contact sheet: squat_src/check/blur_sheet.jpg ({len(picks)} frames: {picks}); head crops: squat_src/check/blur_heads.jpg")
    T["contact sheet"] = time.perf_counter() - t

    # ---- expected spans + steady thresholds (from the whole clip)
    stand_sel = (knee_ref < EXPECT_STAND) & (hip_ref < EXPECT_STAND)
    squat_sel = (knee_ref > EXPECT_SQUAT) & (hip_ref > EXPECT_SQUAT)
    exp = {}
    for j, pf in (("knee", knee_pf), ("hip", hip_pf)):
        span = float(np.median(pf[squat_sel]) - np.median(pf[stand_sel]))
        exp[j] = {"stand_pf": float(np.median(pf[stand_sel])), "squat_pf": float(np.median(pf[squat_sel])), "span_pf": span,
                  "steady_pf": round(abs(span) * STEADY_FRAC, 1)}
        say(f"expected {j}: stand {exp[j]['stand_pf']:.1f} pF, squat {exp[j]['squat_pf']:.1f} pF, span {span:.1f} pF, steady range <= {exp[j]['steady_pf']} pF / 1.5 s")

    # ---- squat.json
    r2 = lambda a: [None if not np.isfinite(v) else round(float(v), 2) for v in a]   # noqa: E731
    r4 = lambda a: [None if not np.isfinite(v) else round(float(v), 4) for v in a]   # noqa: E731
    data = {
        "meta": {
            "title": "Squat · textile sensors",
            "participant": "Participant S-01",
            "source": "Sagittal squat clip (6 squats, phone camera, 30 fps) recorded with a textile capacitive leg sleeve; "
                      "joint angles from tracked skin markers (shoulder, hip, knee, ankle, toe); face blurred. From squat_src/.",
            "sensors": {"knee": "textile capacitive sensor on the knee (board 2, C0)", "hip": "textile capacitive sensor on the hip (board 2, C2)"},
            "angle_definition": "knee flexion = 180 - angle(hip, knee, ankle); hip flexion = 180 - angle(shoulder, hip, knee); 0 = standing (sagittal 2D)",
            "reference": "marker angles, centred 5-frame moving average (smooth5)",
            "alignment": {"method": "linear, as in the paper figures (sensor t = video t + offset)", "offset_s": OFFSET_S, "scale": SCALE,
                          "resampling": "sensor log linearly interpolated at each video frame time",
                          "r_knee": round(r_knee, 3), "r_hip": round(r_hip, 3),
                          "info_auto_warp": {"offset_s": round(auto["offset"], 3), "scale": round(auto["scale"], 4), "r_knee": round(ak, 3), "r_hip": round(ah, 3)}},
            "mediapipe": {"model": "pose_landmarker_full (VIDEO mode, every frame)", "side": "left" if side == "L" else "right",
                          "detection_pct": round(100 * det / n, 1), "smoothing": "smooth5 (as the reference)",
                          "knee": {k2: round(v, 3) for k2, v in mp_stats["knee"].items()}, "hip": {k2: round(v, 3) for k2, v in mp_stats["hip"].items()}},
            "video": {"file": "squat.mp4", "w": out_w, "h": OUT_H, "fps": round(fps, 5), "frames": n, "duration_s": round(n / fps, 3)},
            "calibration": {"hold_ms": HOLD_MS, "stand_gate": STAND_GATE, "squat_gate": SQUAT_GATE, "steady_frac": STEADY_FRAC,
                            "min_span_frac": MIN_SPAN_FRAC, "clamp": CLAMP,
                            "expected": {j: {k2: round(v, 2) for k2, v in e.items()} for j, e in exp.items()}},
        },
        "n": n,
        "t": [round(float(x), 4) for x in tv],
        "knee_pf": r2(knee_pf), "hip_pf": r2(hip_pf),
        "knee_deg_video": r2(knee_ref), "hip_deg_video": r2(hip_ref),
        "knee_deg_mp": r2(knee_mp), "hip_deg_mp": r2(hip_mp),
        "pts": {p: {"x": r4(pts[:, i, 0] / cw), "y": r4(pts[:, i, 1] / ch)} for i, p in enumerate(POINTS)},
    }
    sim = simulate_calibration(data)
    data["meta"]["calibration"]["reference_run"] = sim
    for p in ("stand", "squat"):
        c = sim[p]
        say(f"reference run {p}: captured at {c['t_s']} s, knee {c['knee_pf']} pF -> {c['knee_deg']} deg, hip {c['hip_pf']} pF -> {c['hip_deg']} deg")
    for j in ("knee", "hip"):
        say(f"  sensor (calibrated) vs markers {j}: r {sim['stats'][j]['r']:.3f}, MAE {sim['stats'][j]['mae']:.1f} deg | "
            f"MediaPipe vs markers: r {mp_stats[j]['r']:.3f}, MAE {mp_stats[j]['mae']:.1f} deg")
    js = OUT_WEB / "squat.json"
    js.write_text(json.dumps(data, separators=(",", ":"), ensure_ascii=False), encoding="utf-8")
    OUT_APP.mkdir(parents=True, exist_ok=True)
    shutil.copy2(mp4, OUT_APP / "squat.mp4")
    shutil.copy2(js, OUT_APP / "squat.json")
    say(f"squat.json: {js.stat().st_size / 1e3:.0f} kB -> web/squat/ and app/src/main/assets/squat/")
    say("timings: " + ", ".join(f"{k2} {v:.1f} s" for k2, v in T.items()))
    (CHECK / "build_report.txt").write_text("\n".join(rep) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
