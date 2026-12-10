// "Camera" = a recorded clip + its precomputed MediaPipe landmarks. The landmark frame for the video's current time is
// looked up (requestVideoFrameCallback, else rAF), the 21-point overlay is drawn on a canvas on top, and the app's angle
// maths runs on it live. Every landmark frame from the clip start is processed in order (catch-up), so the One-Euro
// filter / ThumbDepthGate state is identical at 1x and 2x playback and after seeks.
import { AngleProcessor, handFromFrame, mirrorFrame, Cal, channelsOf, EDGES } from './handmath.js';

export const LM = new Map();          // clip -> landmark json
export const mathTimes = [];          // ms per processed frame (self-test)
export const settings = { rate: 1, smoothing: 'MEDIUM' };
// test-only: ?timeronly=1 disables requestVideoFrameCallback and requestAnimationFrame (simulates a throttled window)
const TIMER_ONLY = new URLSearchParams(location.search).get('timeronly') === '1';
// test-only: ?tickms=N sets the driver timer period (default 33 ms) to stress sparse ticks
const TICK_MS = Math.max(5, Number(new URLSearchParams(location.search).get('tickms')) || 33);

export async function loadLandmarks(names) {
  const t0 = performance.now();
  await Promise.all(names.map(async (n) => {
    if (LM.has(n)) return;
    const r = await fetch(`landmarks/${n}.json`);
    if (!r.ok) throw new Error(`landmarks/${n}.json: HTTP ${r.status}`);
    LM.set(n, await r.json());
  }));
  return performance.now() - t0;
}

const MIRRORED = new Map();          // clip -> landmark json mirrored horizontally (left hand)
export function mirroredData(clip) {
  if (!MIRRORED.has(clip)) { const d = LM.get(clip); if (d) MIRRORED.set(clip, { ...d, mirrored: true, frames: d.frames.map(mirrorFrame) }); }
  return MIRRORED.get(clip);
}

export function channelsFor(row, cal) {
  if (!row) return null;
  return channelsOf(Cal.apply(row.rawValues, cal || Cal.DEFAULTS));
}

export class Feed {
  /** host = a .cam element; clip = name in media/ and landmarks/. */
  constructor(host, clip, { onFrame = null, highlight = null, mirror = false } = {}) {
    this.host = host; this.clip = clip; this.onFrame = onFrame; this.highlight = highlight; this.mirror = !!mirror;
    this.data = mirror ? mirroredData(clip) : LM.get(clip);
    this.fps = this.data?.fps || 30;
    this.proc = new AngleProcessor(settings.smoothing);
    this.rows = []; this.next = 0; this.idx = -1; this.cap = null; this.frames = 0; this.alive = true;
    this.processed = 0; this.videoAdvanced = 0; this.t = undefined; this.lastMoveT = -1; this.lastMoveWall = performance.now();
    const v = this.video = document.createElement('video');
    v.muted = true; v.defaultMuted = true; v.playsInline = true; v.loop = true; v.autoplay = true; v.preload = 'auto';
    v.setAttribute('muted', ''); v.setAttribute('playsinline', '');
    v.src = `media/${clip}.mp4`;
    if (this.mirror) { v.style.transform = 'scaleX(-1)'; v.dataset.mirrored = '1'; }   // left hand = the right-hand clip mirrored
    this.canvas = document.createElement('canvas');
    const lbl = document.createElement('div'); lbl.className = 'feedlabel'; lbl.textContent = this.mirror ? 'Recorded feed · mirrored (left hand)' : 'Recorded camera feed (demo)';
    host.prepend(v, this.canvas, lbl);
    v.addEventListener('loadedmetadata', () => { v.playbackRate = settings.rate; });
    v.playbackRate = settings.rate;
    const p = v.play(); if (p && p.catch) p.catch(() => {});
    // Driver: a 30 Hz timer reads video.currentTime and catches up every landmark frame up to it, so tracking and
    // captures depend on video time only (rVFC/rAF can be throttled to ~1/s in a background or occluded window).
    // rVFC / rAF stay as extra triggers (smoother drawing) and count presented frames.
    this.timer = setInterval(() => { if (this.alive) { this.watchdog(); this.tick(v.currentTime); } }, TICK_MS);
    this.useVfc = !TIMER_ONLY && 'requestVideoFrameCallback' in HTMLVideoElement.prototype;
    this.driver = TIMER_ONLY ? `timer only every ${TICK_MS} ms (rVFC/rAF disabled)` : this.useVfc ? 'timer 30 Hz + requestVideoFrameCallback' : 'timer 30 Hz + rAF';
    const vfc = (now, meta) => { if (!this.alive) return; this.frames++; this.tick(v.currentTime); v.requestVideoFrameCallback(vfc); };
    const raf = () => { if (!this.alive) return; const i = this.indexAt(v.currentTime); if (i !== this.idx) this.frames++; this.tick(v.currentTime); this.raf = requestAnimationFrame(raf); };
    if (!TIMER_ONLY) { if (this.useVfc) v.requestVideoFrameCallback(vfc); else this.raf = requestAnimationFrame(raf); }
  }

  indexAt(t) { return Math.max(0, Math.min((this.data?.n || 1) - 1, Math.round(t * this.fps))); }

  processUpTo(i) {
    if (!this.data) return;
    if (i < this.next - 1) { this.proc.reset(); this.rows = []; this.next = 0; }   // looped / seeked back: replay from 0
    while (this.next <= i && this.next < this.data.n) {
      const t0 = performance.now();
      this.rows[this.next] = this.proc.process(handFromFrame(this.data.frames[this.next]), null);
      mathTimes.push(performance.now() - t0);
      this.next++; this.processed++;
    }
  }

  /** A video that stops advancing for 2 s (stalled load, autoplay hiccup) gets play() again. */
  watchdog() {
    const v = this.video, now = performance.now();
    if (v.currentTime !== this.lastMoveT) { this.lastMoveT = v.currentTime; this.lastMoveWall = now; return; }
    if (now - this.lastMoveWall > 2000) {
      this.lastMoveWall = now; this.stalls = (this.stalls || 0) + 1;
      const p = v.play(); if (p && p.catch) p.catch(() => {});
    }
  }

  tick(t) {
    const prev = this.t;
    if (prev !== undefined) {
      const dur = this.data ? this.data.n / this.fps : 0;
      this.videoAdvanced += t >= prev ? t - prev : (t < prev - 0.05 ? Math.max(0, dur - prev) + t : 0);
    }
    if (this.cap) this.capCheck(t);         // before processing: a loop wrap resets the processed rows
    const i = this.indexAt(t);
    this.processUpTo(i);
    this.idx = i;
    this.t = t;
    const row = this.rows[i] || null;
    this.draw(row ? this.data.frames[i] : null);
    if (this.onFrame) this.onFrame(row, t, this);
  }

  draw(fr) {
    const c = this.canvas, dpr = window.devicePixelRatio || 1;
    const w = c.clientWidth, h = c.clientHeight;
    if (!w || !h) return;
    if (c.width !== Math.round(w * dpr) || c.height !== Math.round(h * dpr)) { c.width = Math.round(w * dpr); c.height = Math.round(h * dpr); }
    const g = c.getContext('2d');
    g.setTransform(dpr, 0, 0, dpr, 0, 0);
    g.clearRect(0, 0, w, h);
    if (!fr || fr[1] == null) return;
    const vw = this.data.w, vh = this.data.h;
    const s = Math.max(w / vw, h / vh), dx = (w - vw * s) / 2, dy = (h - vh * s) / 2;
    const p = fr[3];
    const X = (k) => dx + p[k * 3] * vw * s, Y = (k) => dy + p[k * 3 + 1] * vh * s;
    const hl = this.highlight ? { thumb: [1, 2, 3, 4], index: [5, 6, 7, 8], middle: [9, 10, 11, 12], ring: [13, 14, 15, 16], pinky: [17, 18, 19, 20] }[this.highlight] : null;
    g.lineCap = 'round';
    for (const [a, b] of EDGES) {
      const hot = hl && hl.includes(b) && (hl.includes(a) || b === hl[0]);
      g.strokeStyle = hot ? '#FF5A1F' : 'rgba(255,255,255,0.88)';
      g.lineWidth = hot ? 4.5 : 3;
      g.beginPath(); g.moveTo(X(a), Y(a)); g.lineTo(X(b), Y(b)); g.stroke();
    }
    for (let k = 0; k < 21; k++) {
      g.fillStyle = (hl && hl.includes(k)) ? '#FFFFFF' : '#FF5A1F';
      g.beginPath(); g.arc(X(k), Y(k), k === 0 ? 5 : 4, 0, Math.PI * 2); g.fill();
    }
  }

  /** Hold over [start, end) s of the clip: seek to start - lead, count down, then hold. Resolves with the frame range. */
  capture(start, end, lead, onPhase) {
    return new Promise((resolve) => {
      this.cap = { start, end, phase: 'lead', onPhase, resolve, prev: undefined };
      // Seek to the lead-in only when that part is buffered (python -m http.server has no Range support, and a seek
      // outside the buffer can stall). Otherwise the clip simply plays (or loops) into the window.
      const target = Math.max(0, start - lead), v = this.video;
      let ok = false;
      for (let k = 0; k < v.buffered.length; k++) if (v.buffered.start(k) <= target + 0.05 && v.buffered.end(k) >= Math.min(end, v.duration - 0.05)) ok = true;
      const t = v.currentTime;
      if (ok && !(t >= target && t < start)) v.currentTime = target;
      const p = this.video.play(); if (p && p.catch) p.catch(() => {});
      onPhase && onPhase('lead', 0, start - Math.max(0, start - lead));
    });
  }

  /**
   * Capture state from video time alone, robust to sparse ticks: the window [start, end) is complete once the video
   * time passes end, or wraps (loop) after having been inside it, or passes/wraps over the whole window from the lead-in.
   */
  capCheck(t) {
    const c = this.cap, half = 0.5 / this.fps;
    const prev = c.prev; c.prev = t;
    if (prev === undefined) { c.onPhase && c.onPhase('lead', 0, Math.max(0, c.start - t)); return; }   // first tick after a seek
    const wrapped = t < prev - 0.05;
    let done = false;
    if (c.phase === 'lead') {
      if (prev < c.start - half && (wrapped || t >= c.end - half)) done = true;                    // skipped over the whole window
      else if (!wrapped && t >= c.start - half && t < c.end - half) c.phase = 'hold';
      else { c.onPhase && c.onPhase('lead', 0, Math.max(0, c.start - t)); return; }
    } else if (wrapped || t >= c.end - half) done = true;
    if (!done) { c.onPhase && c.onPhase('hold', Math.max(0, Math.min(1, (t - c.start) / (c.end - c.start))), 0); return; }
    const a = Math.round(c.start * this.fps), b = Math.round(c.end * this.fps);
    this.processUpTo(Math.max(b - 1, this.next - 1));   // rows a..b-1 (no reset: target >= next - 1)
    c.onPhase && c.onPhase('hold', 1, 0);
    this.cap = null;
    c.resolve({ a, b, rows: this.rows.slice(a, b) });
  }

  cancelCapture() { this.cap = null; }

  destroy() {
    this.alive = false;
    if (this.raf) cancelAnimationFrame(this.raf);
    clearInterval(this.timer);
    try { this.video.pause(); this.video.removeAttribute('src'); this.video.load(); } catch (e) { /* ignore */ }
  }
}
