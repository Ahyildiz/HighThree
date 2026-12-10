// Hand maths ported 1:1 from the Android app (pure JS, no DOM):
//   vision/JointAngles.kt (angleDeg, palmFrame, palmFlexionDeg, compute, channels, OneEuroFilter, AngleProcessor),
//   vision/ThumbDepthGate.kt, HandCalibration (two-point open/fist, validate, effective, captureMedian, clamps),
//   TrackingFrame.rightHandedGeometry and HandednessSmoother.anatomicalSide.

export const FINGERS = ['thumb', 'index', 'middle', 'ring', 'pinky'];
export const EDGES = [[0,1],[1,2],[2,3],[3,4],[0,5],[5,6],[6,7],[7,8],[5,9],[9,10],[10,11],[11,12],
  [9,13],[13,14],[14,15],[15,16],[13,17],[0,17],[17,18],[18,19],[19,20]];

// JointDef list (BodyParts.handJoints): thumb MCP/IP 3-point flexion (no CMC), fingers MCP = PALM_FLEXION, PIP/DIP flexion
export const JOINTS = (() => {
  const out = [
    { id: 'thumb_mcp', a: 1, b: 2, c: 3, mode: 'FLEXION' },
    { id: 'thumb_ip', a: 2, b: 3, c: 4, mode: 'FLEXION' },
  ];
  for (const [name, b] of [['index', 5], ['middle', 9], ['ring', 13], ['pinky', 17]]) {
    out.push({ id: `${name}_mcp`, a: b, b: b + 1, c: b + 1, mode: 'PALM_FLEXION' });
    out.push({ id: `${name}_pip`, a: b, b: b + 1, c: b + 2, mode: 'FLEXION' });
    out.push({ id: `${name}_dip`, a: b + 1, b: b + 2, c: b + 3, mode: 'FLEXION' });
  }
  return out;
})();
export const CHANNELS = {
  thumb: ['thumb_mcp', 'thumb_ip'],
  index: ['index_mcp', 'index_pip', 'index_dip'],
  middle: ['middle_mcp', 'middle_pip', 'middle_dip'],
  ring: ['ring_mcp', 'ring_pip', 'ring_dip'],
  pinky: ['pinky_mcp', 'pinky_pip', 'pinky_dip'],
};

const D = 180 / Math.PI;
const sub = (p, i, j) => [p[i * 3] - p[j * 3], p[i * 3 + 1] - p[j * 3 + 1], p[i * 3 + 2] - p[j * 3 + 2]];
const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
const cross = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
const unit = (a) => { const n = Math.sqrt(dot(a, a)); return n < 1e-9 ? null : [a[0] / n, a[1] / n, a[2] / n]; };

/** Points are a flat [x0,y0,z0, x1,y1,z1, ...] array of 21 landmarks. */
export function angleDeg(p, a, b, c) {
  const u = sub(p, a, b), v = sub(p, c, b);
  const nu = Math.sqrt(dot(u, u)), nv = Math.sqrt(dot(v, v));
  if (nu < 1e-9 || nv < 1e-9) return NaN;
  return Math.acos(Math.max(-1, Math.min(1, dot(u, v) / (nu * nv)))) * D;
}

export function palmFrame(p, rightHanded) {
  const n0 = unit(cross(sub(p, 5, 0), sub(p, 17, 0)));
  if (!n0) return null;
  const n = rightHanded ? n0 : [-n0[0], -n0[1], -n0[2]];
  const l0 = sub(p, 9, 0);
  const d = dot(l0, n);
  const l = unit([l0[0] - d * n[0], l0[1] - d * n[1], l0[2] - d * n[2]]);
  return l ? { n, l } : null;
}

export function palmFlexionDeg(p, mcp, pip, rightHanded) {
  const f = palmFrame(p, rightHanded);
  if (!f) return NaN;
  const v = unit(sub(p, pip, mcp));
  if (!v) return NaN;
  return Math.atan2(dot(v, f.n), dot(v, f.l)) * D;
}

/** Sign self-check (> 0 when the palm-normal sign is right on a curled hand). */
export function curlAlongNormal(p, rightHanded) {
  const f = palmFrame(p, rightHanded);
  if (!f) return NaN;
  const vals = [];
  for (const b of [5, 9, 13, 17]) {
    const u1 = unit(sub(p, b + 1, b)), u2 = unit(sub(p, b + 3, b + 1));
    if (u1 && u2) vals.push(dot([u2[0] - u1[0], u2[1] - u1[1], u2[2] - u1[2]], f.n));
  }
  return vals.length ? vals.reduce((s, x) => s + x, 0) / vals.length : NaN;
}

/**
 * MediaPipe labels handedness for a mirrored (selfie) image; the clips are rear-camera, un-mirrored, so the label is
 * swapped once (HandednessSmoother.anatomicalSide). World-landmark chirality: rightHandedGeometry = (side==RIGHT) == imageMirrored.
 */
export function handFromFrame(fr, imageMirrored = false) {
  if (!fr || fr[1] == null) return null;
  const label = fr[1];
  const mpSide = label.toLowerCase() === 'left' ? 'LEFT' : 'RIGHT';
  const side = imageMirrored ? mpSide : (mpSide === 'LEFT' ? 'RIGHT' : 'LEFT');
  return { t: fr[0], side, score: fr[2], img: fr[3], world: fr[4], imageMirrored,
    rightHandedGeometry: (side === 'RIGHT') === imageMirrored };
}

/**
 * Horizontal mirror of a landmark frame (the recording shows a right hand; mirrored it is a left hand): image x -> 1 - x,
 * world x -> -x and the MediaPipe label swapped, so handFromFrame yields side LEFT with the matching chirality and the
 * angles come out exactly as for the un-mirrored hand.
 */
export function mirrorFrame(fr) {
  if (!fr || fr[1] == null) return fr;
  const img = fr[3].slice(), world = fr[4] ? fr[4].slice() : fr[4];
  for (let k = 0; k < img.length; k += 3) img[k] = 1 - img[k];
  if (world) for (let k = 0; k < world.length; k += 3) world[k] = -world[k];
  return [fr[0], fr[1].toLowerCase() === 'left' ? 'Right' : 'Left', fr[2], img, world];
}

/** JointAngles.compute for a hand: raw joint values (degrees). */
export function computeJoints(hand) {
  const p = hand.world && hand.world.length === 63 ? hand.world : hand.img;
  const out = {};
  for (const j of JOINTS) {
    let v;
    if (j.mode === 'PALM_FLEXION') v = palmFlexionDeg(p, j.a, j.b, hand.rightHandedGeometry);
    else v = 180 - angleDeg(p, j.a, j.b, j.c);
    if (!Number.isNaN(v)) out[j.id] = v;
  }
  return out;
}

/** JointAngles.channels: mean of each finger's joints (omitted if any joint is missing). */
export function channelsOf(joints) {
  const out = {};
  for (const [ch, ids] of Object.entries(CHANNELS)) {
    if (ids.every((id) => joints[id] !== undefined)) out[ch] = ids.reduce((s, id) => s + joints[id], 0) / ids.length;
  }
  return out;
}

export class OneEuroFilter {
  constructor(minCutoff = 1.0, beta = 0.02, dCutoff = 1.0) { Object.assign(this, { minCutoff, beta, dCutoff }); this.reset(); }
  reset() { this.xPrev = NaN; this.dxPrev = 0; this.tPrev = NaN; }
  alpha(cutoff, dt) { const tau = 1 / (2 * Math.PI * cutoff); return 1 / (1 + tau / dt); }
  filter(value, tSec) {
    if (Number.isNaN(this.xPrev) || Number.isNaN(this.tPrev)) { this.xPrev = value; this.tPrev = tSec; this.dxPrev = 0; return value; }
    let dt = tSec - this.tPrev; if (dt <= 1e-6) dt = 1e-3;
    const dx = (value - this.xPrev) / dt;
    const aD = this.alpha(this.dCutoff, dt);
    const dxHat = aD * dx + (1 - aD) * this.dxPrev;
    const a = this.alpha(this.minCutoff + this.beta * Math.abs(dxHat), dt);
    const xHat = a * value + (1 - a) * this.xPrev;
    this.xPrev = xHat; this.dxPrev = dxHat; this.tPrev = tSec;
    return xHat;
  }
}
export const SMOOTHING = { LOW: [3.0, 0.05], MEDIUM: [1.0, 0.02], HIGH: [0.3, 0.007] };

const FINGER_JOINTS = ['index', 'middle', 'ring', 'pinky'].map((f) => [`${f}_mcp`, `${f}_pip`, `${f}_dip`]);
export class ThumbDepthGate {
  constructor(jumpDeg = 15, holdMs = 700, handMoveDeg = 15, handMoveWindowMs = 300) {
    Object.assign(this, { jumpDeg, holdMs, handMoveDeg, handMoveWindowMs }); this.reset();
  }
  reset() { this.history = []; this.held = null; this.candidateSinceMs = -1; this.fingerHist = []; this.holding = false; }
  filter(raw, tMs) {
    const mcp = raw.thumb_mcp, ip = raw.thumb_ip;
    if (mcp === undefined || ip === undefined || Number.isNaN(mcp) || Number.isNaN(ip)) return raw;
    const moving = this.fingersMoving(raw, tMs);
    const ref = this.history.length ? [...this.history].sort((a, b) => a - b)[Math.floor(this.history.length / 2)] : null;
    let accept;
    if (this.held === null || ref === null) accept = true;
    else if (Math.abs(ip - ref) <= this.jumpDeg) accept = true;
    else if (moving) accept = true;
    else {
      if (this.candidateSinceMs < 0) this.candidateSinceMs = tMs;
      if (tMs - this.candidateSinceMs >= this.holdMs) { this.history = []; accept = true; } else accept = false;
    }
    this.holding = !accept;
    if (!accept) return { ...raw, thumb_mcp: this.held[0], thumb_ip: this.held[1] };
    this.candidateSinceMs = -1;
    this.held = [mcp, ip];
    this.history.push(ip); while (this.history.length > 3) this.history.shift();
    return raw;
  }
  fingersMoving(raw, tMs) {
    const ch = FINGER_JOINTS.map((js) => js.reduce((s, id) => s + (raw[id] ?? NaN), 0) / js.length);
    if (ch.some(Number.isNaN)) return false;
    this.fingerHist.push([tMs, ch]);
    while (this.fingerHist.length && tMs - this.fingerHist[0][0] > this.handMoveWindowMs) this.fingerHist.shift();
    for (let k = 0; k < ch.length; k++) {
      let lo = Infinity, hi = -Infinity;
      for (const [, a] of this.fingerHist) { if (a[k] < lo) lo = a[k]; if (a[k] > hi) hi = a[k]; }
      if (hi - lo > this.handMoveDeg) return true;
    }
    return false;
  }
}

// ---------------- HandCalibration ----------------
export const Cal = {
  CLAMP_MIN: -10, CLAMP_MAX: 120, MIN_SPAN: 10, OVERSHOOT: 15, MAX_OPEN_SHIFT: 35, MIN_SPAN_FRACTION: 0.5, MIN_SPAN_DEG: 20,
  DEFAULTS: {
    thumb_mcp: [11.9, 30.2], thumb_ip: [21.4, 52.0],
    index_mcp: [6.5, 46.3], index_pip: [8.4, 88.8], index_dip: [41.3, 55.9],
    middle_mcp: [6.6, 43.9], middle_pip: [29.7, 93.4], middle_dip: [5.1, 86.9],
    ring_mcp: [10.1, 54.5], ring_pip: [20.8, 91.4], ring_dip: [4.9, 69.8],
    pinky_mcp: [-2.2, 41.3], pinky_pip: [18.2, 76.7], pinky_dip: [19.9, 76.3],
  },
  anatomicalFist(id) {
    if (id === 'thumb_mcp') return 50; if (id === 'thumb_ip') return 75;
    if (id.endsWith('_mcp')) return 85; if (id.endsWith('_pip')) return 100; if (id.endsWith('_dip')) return 70; return 90;
  },
  clampMax(id) { return id in this.DEFAULTS ? this.anatomicalFist(id) + this.OVERSHOOT : this.CLAMP_MAX; },
  minUserSpan(id) {
    const d = this.DEFAULTS[id]; if (!d) return this.MIN_SPAN_DEG;
    const span = d[1] - d[0];
    return Math.max(this.MIN_SPAN_FRACTION * span, Math.min(this.MIN_SPAN_DEG, span));
  },
  validate(userOpen, userFist) {
    const open = {}, fist = {}, rejectedOpen = [], rejectedFist = [];
    for (const [id, d] of Object.entries(this.DEFAULTS)) {
      const o = userOpen?.[id];
      if (o !== undefined && o !== null) { if (Number.isFinite(o) && Math.abs(o - d[0]) <= this.MAX_OPEN_SHIFT) open[id] = o; else rejectedOpen.push(id); }
      const f = userFist?.[id];
      if (f === undefined || f === null) continue;
      if (Number.isFinite(f) && f - (open[id] ?? d[0]) >= this.minUserSpan(id)) fist[id] = f; else rejectedFist.push(id);
    }
    return { open, fist, rejectedOpen, rejectedFist, total: Object.keys(this.DEFAULTS).length };
  },
  effective(userOpen, userFist) {
    const v = this.validate(userOpen, userFist);
    const out = {};
    for (const [id, d] of Object.entries(this.DEFAULTS)) {
      const o = v.open[id] ?? d[0];
      out[id] = [o, v.fist[id] ?? (id in v.open ? o + (d[1] - d[0]) : d[1])];
    }
    return out;
  },
  value(raw, cal, anatomical, max) {
    return Math.max(this.CLAMP_MIN, Math.min(max, (raw - cal[0]) / Math.max(cal[1] - cal[0], this.MIN_SPAN) * anatomical));
  },
  apply(raw, cal = this.DEFAULTS) {
    const out = {};
    for (const [id, v] of Object.entries(raw)) {
      out[id] = cal[id] ? this.value(v, cal[id], this.anatomicalFist(id), this.clampMax(id)) : Math.max(this.CLAMP_MIN, Math.min(this.CLAMP_MAX, v));
    }
    return out;
  },
  captureMedian(frames) {
    const ids = new Set(); frames.forEach((f) => Object.keys(f).forEach((k) => ids.add(k)));
    const out = {};
    for (const id of ids) {
      const v = frames.map((f) => f[id]).filter((x) => Number.isFinite(x)).sort((a, b) => a - b);
      if (!v.length) continue;
      out[id] = v.length % 2 ? v[(v.length - 1) / 2] : (v[v.length / 2 - 1] + v[v.length / 2]) / 2;
    }
    return out;
  },
};

/** AngleProcessor for one hand: ThumbDepthGate -> One-Euro per joint -> HandCalibration -> channels, with ROM. */
export class AngleProcessor {
  constructor(smoothing = 'MEDIUM') { this.smoothing = smoothing; this.reset(); }
  reset() { this.filters = {}; this.rom = {}; this.gate = new ThumbDepthGate(); }
  resetRom() { this.rom = {}; }
  process(hand, cal) {
    if (!hand) return null;
    const computed = computeJoints(hand);
    const raw = Object.keys(computed).length ? this.gate.filter(computed, hand.t) : computed;
    const t = hand.t / 1000;
    const smoothed = {};
    const [mc, beta] = SMOOTHING[this.smoothing];
    for (const [id, v] of Object.entries(raw)) {
      const f = this.filters[id] || (this.filters[id] = new OneEuroFilter(mc, beta));
      smoothed[id] = f.filter(v, t);
    }
    const values = Cal.apply(smoothed, cal || Cal.DEFAULTS);
    const channels = channelsOf(values);
    for (const [id, v] of Object.entries({ ...values, ...channels })) {
      const r = this.rom[id] || (this.rom[id] = [v, v]);
      if (v < r[0]) r[0] = v; if (v > r[1]) r[1] = v;
    }
    return { t: hand.t, raw: computed, rawValues: smoothed, values, channels, inView: hand.score >= 0.5, side: hand.side };
  }
}
