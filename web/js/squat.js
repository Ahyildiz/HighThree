// Wearable demo · Squat: the recorded textile-sensor squat (squat/squat.json + squat.mp4, built by
// web_src/build_squat.py). Same rules as the app's calib/SensorCalibration.kt: two poses (stand upright, deep squat),
// each captured when the camera reference angles are inside the pose's gate and both pF signals stay within their
// steady range for hold_ms; captured values = medians over the hold window; calibration = two-point linear map
// pF -> degrees per joint, clamped -10 .. anatomical deep squat + 15; implausible if squat - stand span < 50 %.
import { settings } from './feed.js';

export const JOINTS = ['knee', 'hip'];
export let SQ = null;   // squat.json

export async function loadSquat() {
  const t0 = performance.now();
  if (!SQ) { const r = await fetch('squat/squat.json'); if (!r.ok) throw new Error(`squat/squat.json: HTTP ${r.status}`); SQ = await r.json(); }
  return performance.now() - t0;
}

// ---------------------------------------------------------------- maths
export function median(v) {
  const s = v.filter(Number.isFinite).sort((a, b) => a - b);
  if (!s.length) return NaN;
  return s.length % 2 ? s[(s.length - 1) / 2] : (s[s.length / 2 - 1] + s[s.length / 2]) / 2;
}
export function calDegrees(c, pf) {
  const span = c.squatPf - c.standPf;
  const v = Math.abs(span) < 1e-3 ? c.standDeg : c.standDeg + (pf - c.standPf) / span * (c.squatDeg - c.standDeg);
  return Math.max(c.clampMin, Math.min(c.clampMax, v));
}
export function spanCheck(joint, standPf, squatPf, expectedSpan, minFrac) {
  const span = squatPf - standPf;
  const fraction = Math.abs(expectedSpan) < 1e-6 ? 0 : span / expectedSpan;
  return { joint, spanPf: span, expectedPf: expectedSpan, fraction, plausible: fraction >= minFrac };
}
export function fit(a, b) {
  const xs = [], ys = [];
  for (let i = 0; i < a.length; i++) if (Number.isFinite(a[i]) && Number.isFinite(b[i])) { xs.push(a[i]); ys.push(b[i]); }
  const n = xs.length; if (n < 3) return { r: NaN, mae: NaN, n };
  const mx = xs.reduce((p, q) => p + q, 0) / n, my = ys.reduce((p, q) => p + q, 0) / n;
  let sxy = 0, sxx = 0, syy = 0, sae = 0;
  for (let i = 0; i < n; i++) { const dx = xs[i] - mx, dy = ys[i] - my; sxy += dx * dy; sxx += dx * dx; syy += dy * dy; sae += Math.abs(xs[i] - ys[i]); }
  return { r: sxy / Math.sqrt(sxx * syy), mae: sae / n, n };
}
export const tMs = (i) => Math.round(SQ.t[i] * 1000);
export const pfAt = (i) => ({ knee: SQ.knee_pf[i], hip: SQ.hip_pf[i] });
export const refAt = (i) => ({ knee: SQ.knee_deg_video[i], hip: SQ.hip_deg_video[i] });
export const sensorSeries = (j, cal) => SQ[`${j}_pf`].map((v) => (Number.isFinite(v) ? calDegrees(cal[j], v) : null));
export function fits(cal) {
  const out = { sensor: {}, camera: {} };
  for (const j of JOINTS) { out.sensor[j] = fit(sensorSeries(j, cal), SQ[`${j}_deg_video`]); out.camera[j] = fit(SQ[`${j}_deg_mp`], SQ[`${j}_deg_video`]); }
  return out;
}

const POSE = { stand: 'Stand upright', squat: 'Deep squat' };
export class SquatCalibrator {
  constructor(cfg) { this.cfg = cfg; this.start(0); }
  steadyPf(j) { return Math.abs(this.cfg.expected[j].span_pf) * this.cfg.steady_frac; }
  start(wall = 0) {
    this.stand = null; this.squat = null; this.events = []; this.hold = []; this.recent = []; this.lastT = -Infinity;
    this.events.push({ tMs: wall, type: 'START', text: 'Squat calibration started (textile leg sleeve, 2 sensors)' });
    this.state = { kind: 'capturing', pose: 'stand', holdProgress: 0, inPose: false, steadiness: { knee: 0, hip: 0 }, retry: false };
  }
  inGate(pose, ref) {
    const k = ref.knee, h = ref.hip; if (!Number.isFinite(k) || !Number.isFinite(h)) return false;
    return pose === 'stand' ? k < this.cfg.stand_gate.knee_max && h < this.cfg.stand_gate.hip_max : k > this.cfg.squat_gate.knee_min && h > this.cfg.squat_gate.hip_min;
  }
  static range(rows, j) { let lo = Infinity, hi = -Infinity; for (const r of rows) { const v = r[j]; if (Number.isFinite(v)) { if (v < lo) lo = v; if (v > hi) hi = v; } } return hi >= lo ? hi - lo : 0; }
  update(t, pf, ref, wall = t) {
    const s = this.state; if (s.kind !== 'capturing') return s;
    if (t < this.lastT) { this.hold = []; this.recent = []; }
    this.lastT = t;
    this.recent.push({ t, pf }); while (this.recent.length && t - this.recent[0].t > this.cfg.hold_ms) this.recent.shift();
    const steadiness = {};
    for (const j of JOINTS) steadiness[j] = Math.max(0, Math.min(1, 1 - SquatCalibrator.range(this.recent.map((r) => r.pf), j) / this.steadyPf(j)));
    const inPose = this.inGate(s.pose, ref) && JOINTS.every((j) => Number.isFinite(pf[j]));
    if (!inPose) { this.hold = []; this.state = { ...s, holdProgress: 0, inPose: false, steadiness }; return this.state; }
    this.hold.push({ t, pf, ref });
    while (this.hold.length > 1 && JOINTS.some((j) => SquatCalibrator.range(this.hold.map((r) => r.pf), j) > this.steadyPf(j))) this.hold.shift();
    const dur = this.hold[this.hold.length - 1].t - this.hold[0].t;
    if (dur < this.cfg.hold_ms) { this.state = { ...s, holdProgress: Math.min(1, dur / this.cfg.hold_ms), inPose: true, steadiness }; return this.state; }
    const cap = { pose: s.pose, tMs: t, pf: {}, deg: {}, samples: this.hold.length };
    for (const j of JOINTS) { cap.pf[j] = median(this.hold.map((r) => r.pf[j])); cap.deg[j] = median(this.hold.map((r) => r.ref[j])); }
    this.hold = [];
    this.events.push({ tMs: wall, type: 'CAPTURED', text: `${POSE[s.pose]} captured: ${JOINTS.map((j) => `${j} ${Math.round(cap.pf[j])} pF = ${Math.round(cap.deg[j])}°`).join(', ')}` });
    if (s.pose === 'stand') { this.stand = cap; this.state = { kind: 'capturing', pose: 'squat', holdProgress: 0, inPose: false, steadiness, retry: false }; return this.state; }
    this.squat = cap;
    const checks = JOINTS.map((j) => spanCheck(j, this.stand.pf[j], cap.pf[j], this.cfg.expected[j].span_pf, this.cfg.min_span_frac));
    if (checks.every((c) => c.plausible)) {
      const cal = {};
      for (const j of JOINTS) cal[j] = { standPf: this.stand.pf[j], standDeg: this.stand.deg[j], squatPf: cap.pf[j], squatDeg: cap.deg[j], clampMin: this.cfg.clamp.min, clampMax: this.cfg.clamp[`${j}_max`] };
      this.events.push({ tMs: wall, type: 'DONE', text: 'Calibration done: knee and hip mapped pF → degrees' });
      this.state = { kind: 'done', cal, stand: this.stand, squat: cap, checks };
    } else {
      const bad = checks.filter((c) => !c.plausible);
      this.events.push({ tMs: wall, type: 'WARNING', text: `Check the ${bad.map((c) => `${c.joint} sensor`).join(' and ')} — squat − stand span only ${bad.map((c) => `${Math.round(c.fraction * 100)}%`).join(', ')} of the expected` });
      this.state = { kind: 'warning', checks, bad, stand: this.stand, squat: cap, atMs: wall };
    }
    return this.state;
  }
  retrySquat(wall = 0) {
    if (this.state.kind !== 'warning') return;
    this.squat = null; this.hold = [];
    this.events.push({ tMs: wall, type: 'RETRY', text: 'Retry deep squat' });
    this.state = { kind: 'capturing', pose: 'squat', holdProgress: 0, inPose: false, steadiness: { knee: 0, hip: 0 }, retry: true };
  }
  /** Test hook: replace the stand capture before the squat. */
  forceStand(c) { this.stand = c; this.state = { kind: 'capturing', pose: 'squat', holdProgress: 0, inPose: false, steadiness: { knee: 0, hip: 0 }, retry: false }; }
}

// ---------------------------------------------------------------- video + marker overlay
const PT = { Shoulder: '#e6194b', Hip: '#f58231', Knee: '#3cb44b', Ankle: '#4363d8', Toe: '#c03cc8' };
const CHAIN = ['Shoulder', 'Hip', 'Knee', 'Ankle', 'Toe'];
const ARCS = [['hip', 'Shoulder', 'Hip', 'Knee', '#f58231'], ['knee', 'Hip', 'Knee', 'Ankle', '#3cb44b']];
const TICK_MS = Math.max(5, Number(new URLSearchParams(location.search).get('tickms')) || 33);
const TIMER_ONLY = new URLSearchParams(location.search).get('timeronly') === '1';

/**
 * The squat clip as the "camera". A 30 Hz timer reads video.currentTime (rVFC as an extra trigger), and every sample
 * index the video passed is handed to onSample in order (catch-up), so the calibration sees each sample once at any
 * playback rate; onLoop fires when the video wraps or is seeked back. onIndex(i) redraws the UI.
 */
export class SquatFeed {
  constructor(host, { onSample = null, onIndex = null, onLoop = null, labels = null, loop = true } = {}) {
    this.host = host; this.onSample = onSample; this.onIndex = onIndex; this.onLoop = onLoop; this.labels = labels;
    this.fps = SQ.meta.video.fps; this.n = SQ.n; this.last = -1; this.idx = 0; this.alive = true; this.samples = 0;
    this.lastMoveT = -1; this.lastMoveWall = performance.now(); this.stalls = 0; this.paused = false;
    const v = this.video = document.createElement('video');
    v.muted = true; v.defaultMuted = true; v.playsInline = true; v.loop = loop; v.autoplay = true; v.preload = 'auto';
    v.setAttribute('muted', ''); v.setAttribute('playsinline', '');
    v.src = 'squat/squat.mp4';
    this.canvas = document.createElement('canvas');
    const lbl = document.createElement('div'); lbl.className = 'feedlabel'; lbl.textContent = 'Recorded squat · face blurred';
    host.prepend(v, this.canvas, lbl);
    v.addEventListener('loadedmetadata', () => { v.playbackRate = settings.rate; });
    v.playbackRate = settings.rate;
    this.play();
    this.timer = setInterval(() => { if (this.alive) { this.watchdog(); this.tick(); } }, TICK_MS);
    const vfcOk = !TIMER_ONLY && 'requestVideoFrameCallback' in HTMLVideoElement.prototype;
    this.driver = vfcOk ? 'timer 30 Hz + rVFC' : `timer only every ${TICK_MS} ms`;
    if (vfcOk) {
      const vfc = () => { if (!this.alive) return; this.tick(); v.requestVideoFrameCallback(vfc); };
      v.requestVideoFrameCallback(vfc);
    }
  }
  indexAt(t) { return Math.max(0, Math.min(this.n - 1, Math.floor(t * this.fps + 1e-6))); }
  play() { this.paused = false; const p = this.video.play(); if (p && p.catch) p.catch(() => {}); }
  pause() { this.paused = true; this.video.pause(); }
  toggle() { if (this.paused) this.play(); else this.pause(); }
  seekFrac(f) { const d = this.video.duration || this.n / this.fps; this.video.currentTime = Math.max(0, Math.min(d - 0.01, f * d)); this.tick(); }
  watchdog() {
    const v = this.video, now = performance.now();
    if (this.paused || v.currentTime !== this.lastMoveT) { this.lastMoveT = v.currentTime; this.lastMoveWall = now; return; }
    if (now - this.lastMoveWall > 2000) { this.lastMoveWall = now; this.stalls++; this.play(); }
  }
  tick() {
    const i = this.indexAt(this.video.currentTime);
    if (i < this.last) { this.last = i - 1; if (this.onLoop) this.onLoop(i); }
    if (this.onSample) for (let k = this.last + 1; k <= i; k++) { this.samples++; if (this.onSample(k) === false) break; }
    this.last = Math.max(this.last, i);
    if (i !== this.idx || !this.drawn) { this.idx = i; this.draw(i); if (this.onIndex) this.onIndex(i, this); }
  }
  draw(i) {
    const c = this.canvas, dpr = window.devicePixelRatio || 1, w = c.clientWidth, h = c.clientHeight;
    if (!w || !h) return;
    this.drawn = true;
    if (c.width !== Math.round(w * dpr) || c.height !== Math.round(h * dpr)) { c.width = Math.round(w * dpr); c.height = Math.round(h * dpr); }
    const g = c.getContext('2d'); g.setTransform(dpr, 0, 0, dpr, 0, 0); g.clearRect(0, 0, w, h);
    const vw = SQ.meta.video.w, vh = SQ.meta.video.h, s = Math.min(w / vw, h / vh), dx = (w - vw * s) / 2, dy = (h - vh * s) / 2;
    const P = {};
    for (const n of CHAIN) { const x = SQ.pts[n].x[i], y = SQ.pts[n].y[i]; if (Number.isFinite(x) && Number.isFinite(y)) P[n] = [dx + x * vw * s, dy + y * vh * s]; }
    g.lineCap = 'round'; g.strokeStyle = 'rgba(255,255,255,0.92)'; g.lineWidth = 3;
    for (let k = 0; k < CHAIN.length - 1; k++) { const a = P[CHAIN[k]], b = P[CHAIN[k + 1]]; if (a && b) { g.beginPath(); g.moveTo(...a); g.lineTo(...b); g.stroke(); } }
    const lab = this.labels ? this.labels(i) : {};
    for (const [joint, pa, pj, pb, col] of ARCS) {
      const a = P[pa], j = P[pj], b = P[pb]; if (!a || !j || !b) continue;
      const ex = [j[0] - a[0], j[1] - a[1]], ds = [b[0] - j[0], b[1] - j[1]];
      const le = Math.hypot(...ex), ld = Math.hypot(...ds); if (le < 1 || ld < 1) continue;
      const r = Math.min(le, ld) * 0.45;
      g.setLineDash([6, 5]); g.strokeStyle = col; g.lineWidth = 2;
      g.beginPath(); g.moveTo(...j); g.lineTo(j[0] + ex[0] / le * r * 1.4, j[1] + ex[1] / le * r * 1.4); g.stroke(); g.setLineDash([]);
      const a0 = Math.atan2(ex[1], ex[0]); let sw = Math.atan2(ds[1], ds[0]) - a0;
      while (sw > Math.PI) sw -= 2 * Math.PI; while (sw < -Math.PI) sw += 2 * Math.PI;
      g.lineWidth = 3; g.beginPath(); g.arc(j[0], j[1], r, a0, a0 + sw, sw < 0); g.stroke();
      if (lab[joint]) {
        const m = a0 + sw / 2, lx = j[0] + (r + 16) * Math.cos(m), ly = j[1] + (r + 16) * Math.sin(m);
        g.font = '700 13px Roboto, "Segoe UI", sans-serif'; g.textAlign = 'center'; g.textBaseline = 'middle';
        g.lineWidth = 3; g.strokeStyle = 'rgba(0,0,0,.75)'; g.strokeText(lab[joint], lx, ly); g.fillStyle = '#fff'; g.fillText(lab[joint], lx, ly);
      }
    }
    for (const n of CHAIN) if (P[n]) { g.fillStyle = PT[n]; g.beginPath(); g.arc(P[n][0], P[n][1], 5, 0, Math.PI * 2); g.fill(); g.strokeStyle = '#fff'; g.lineWidth = 1.5; g.stroke(); }
  }
  destroy() {
    this.alive = false; clearInterval(this.timer);
    try { this.video.pause(); this.video.removeAttribute('src'); this.video.load(); } catch (e) { /* ignore */ }
  }
}
