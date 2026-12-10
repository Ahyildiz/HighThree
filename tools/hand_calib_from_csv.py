"""Derive the default two-point hand calibration (open/fist raw per joint) from a live_joints.csv recording and write a
landmarks-only JSON fixture for the unit tests.

usage: python tools/hand_calib_from_csv.py docs/data/live_joints_flat_fist.csv \
           --flat 1-21,30.5-34 --fist 35-40 --side LEFT \
           --fixture app/src/test/resources/fixtures/hand_left_flat_fist.json

Mirrors the app maths: world landmarks as MediaPipe delivers them; their chirality is the mirror of the anatomical hand
for un-mirrored live frames (HandResult.rightHandedGeometry = side==RIGHT == imageMirrored); MCP flexion =
atan2(phalanx . palm normal, phalanx . palm long axis); PIP/DIP/thumb = 180 - 3-point angle.
"""
import argparse
import csv
import json
import math

JOINTS = ["thumb_mcp", "thumb_ip"] + [f"{f}_{j}" for f in ("index", "middle", "ring", "pinky") for j in ("mcp", "pip", "dip")]
BASES = {"index": 5, "middle": 9, "ring": 13, "pinky": 17}


def sub(a, b): return [a[i] - b[i] for i in range(3)]
def dot(a, b): return sum(a[i] * b[i] for i in range(3))
def cross(a, b): return [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]
def unit(a):
    n = math.sqrt(dot(a, a)); return [x / n for x in a]


def flex3(a, b, c):
    u, v = unit(sub(a, b)), unit(sub(c, b))
    return 180 - math.degrees(math.acos(max(-1, min(1, dot(u, v)))))


def joints(p, right_geom):
    n = unit(cross(sub(p[5], p[0]), sub(p[17], p[0])))
    if not right_geom: n = [-x for x in n]
    l0 = sub(p[9], p[0]); d = dot(l0, n)
    l = unit([l0[i] - d * n[i] for i in range(3)])
    out = {"thumb_mcp": flex3(p[1], p[2], p[3]), "thumb_ip": flex3(p[2], p[3], p[4])}
    for f, b in BASES.items():
        v = unit(sub(p[b + 1], p[b]))
        out[f"{f}_mcp"] = math.degrees(math.atan2(dot(v, n), dot(v, l)))
        out[f"{f}_pip"] = flex3(p[b], p[b + 1], p[b + 2])
        out[f"{f}_dip"] = flex3(p[b + 1], p[b + 2], p[b + 3])
    return out


def ranges(s):
    return [tuple(float(x) for x in r.split("-")) for r in s.split(",")]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("csv"); ap.add_argument("--flat", required=True); ap.add_argument("--fist", required=True)
    ap.add_argument("--side", default="LEFT"); ap.add_argument("--fixture")
    ap.add_argument("--sequence", help="t ranges to export as a time sequence (all sides, wrist image x/y kept), "
                                       "e.g. 39-47; writes --fixture and exits")
    a = ap.parse_args()
    rows = list(csv.DictReader(open(a.csv)))
    t0 = int(rows[0]["t_mono_ms"])
    if a.sequence:
        rs = ranges(a.sequence); out = []
        for r in rows:
            t = (int(r["t_mono_ms"]) - t0) / 1000
            if not any(lo <= t <= hi for lo, hi in rs): continue
            out.append({"t": round(t, 3), "tMs": int(r["t_mono_ms"]) - t0, "seg": "seq", "side": r["side"],
                        "score": float(r["score"]), "imageMirrored": r["image_mirrored"] == "true",
                        "wrist": [float(r["i0x"]), float(r["i0y"])],
                        "world": [[float(r[f"w{i}{c}"]) for c in "xyz"] for i in range(21)]})
        with open(a.fixture, "w") as fh:
            json.dump({"source": f"{a.csv.replace(chr(92), '/').split('/')[-1]} t={a.sequence} s (single subject, "
                                 "left hand, front camera, 2026-12-09); MediaPipe hand world landmarks as delivered; "
                                 "no images", "frames": out}, fh, separators=(",", ":"))
        print(f"sequence fixture: {a.fixture} ({len(out)} frames)")
        return
    segs = {"flat": ranges(a.flat), "fist": ranges(a.fist)}
    frames = []
    for r in rows:
        t = (int(r["t_mono_ms"]) - t0) / 1000
        seg = next((k for k, rs in segs.items() if any(lo <= t <= hi for lo, hi in rs)), None)
        if seg is None or r["side"] != a.side: continue
        raw = [[float(r[f"w{i}{c}"]) for c in "xyz"] for i in range(21)]   # as MediaPipe delivered it
        frames.append({"t": round(t, 3), "seg": seg, "side": r["side"], "score": float(r["score"]),
                       "imageMirrored": r["image_mirrored"] == "true", "world": raw})
    right_geom = (a.side == "LEFT")  # live frames are never mirrored -> MediaPipe geometry is the mirror image
    means = {}
    for seg in ("flat", "fist"):
        js = [joints(f["world"], right_geom) for f in frames if f["seg"] == seg]
        means[seg] = {j: sum(x[j] for x in js) / len(js) for j in JOINTS}
        print(seg, len(js), " ".join(f"{j}={means[seg][j]:.1f}" for j in JOINTS))
    print("\n// Kotlin defaults (open, fist)")
    for j in JOINTS:
        print(f'        "{j}" to JointCal({means["flat"][j]:.1f}f, {means["fist"][j]:.1f}f),')
    if a.fixture:
        with open(a.fixture, "w") as fh:
            json.dump({"source": "live_joints_flat_fist.csv (single subject, left hand, front camera, 2026-12-09); "
                                 "MediaPipe hand world landmarks exactly as delivered (metres); no images",
                       "frames": frames}, fh, separators=(",", ":"))
        print(f"\nfixture: {a.fixture} ({len(frames)} frames)")


if __name__ == "__main__":
    main()
