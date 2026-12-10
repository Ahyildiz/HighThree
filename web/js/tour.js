// Guided wearable-demo tour: an animated "finger" walks through the squat workflow inside the phone UI, tapping the
// app's real elements (real click events -> the app's own handlers). Side-panel button #tourBtn, Stop link #tourStop,
// ?tour=squat starts it on load. Any real tap on the phone ends it and leaves the UI where it is.
import { nav, resetDemo, internals } from './app.js';

const NORMAL = { glide: 450, hold: 1100, tap: 260, play: 6000, scrubMs: 1400, afterPlay: 2200, scroll: 4200, end: 2600 };
const FAST = { glide: 120, hold: 120, tap: 60, play: 1200, scrubMs: 300, afterPlay: 300, scroll: 500, end: 300 };
class Abort extends Error {}

let R = null;   // current run: { aborted, T, t0, x, y }
export const tour = { get running() { return !!R; }, last: null };

const screenEl = () => document.querySelector('.phone .screen');
const content = () => document.querySelector('#app .content');
const q = (sel) => document.querySelector(`#app ${sel}`);
const name = () => nav.top.name;
const btnEl = () => document.getElementById('tourBtn');
const stopEl = () => document.getElementById('tourStop');

function check(run) { if (run.aborted || R !== run) throw new Abort('stopped'); }
async function sleep(run, ms) { await new Promise((r) => setTimeout(r, ms)); check(run); }
async function waitFor(run, fn, what, ms = 10000) {
  const t = performance.now();
  for (;;) {
    check(run);
    let v = null; try { v = fn(); } catch (e) { /* not yet */ }
    if (v) return v;
    if (performance.now() - t > ms) throw new Error(`tour: timeout waiting for ${what} (screen ${name()})`);
    await sleep(run, 40);
  }
}
const waitScreen = (run, n, ms) => waitFor(run, () => name() === n, `screen ${n}`, ms);

// ---------------------------------------------------------------- overlay: finger, ripple, caption
function layer() {
  const s = screenEl();
  let o = s.querySelector('.tour-layer');
  if (!o) { o = document.createElement('div'); o.className = 'tour-layer'; o.innerHTML = '<div class="tour-cap"></div><div class="tour-finger"></div>'; s.appendChild(o); }
  return o;
}
function place(run, x, y, ms) {
  const f = layer().querySelector('.tour-finger');
  f.style.transition = ms ? `transform ${ms}ms ease` : 'none';
  f.style.transform = `translate(${x - 14}px, ${y - 14}px)`;
  run.x = x; run.y = y;
}
async function glide(run, x, y) { place(run, x, y, run.T.glide); await sleep(run, run.T.glide + 20); }
function caption(text) { const c = layer().querySelector('.tour-cap'); c.textContent = text; c.classList.add('on'); }
function ripple(run) {
  const r = document.createElement('div'); r.className = 'tour-ripple'; r.style.left = `${run.x}px`; r.style.top = `${run.y}px`;
  layer().appendChild(r); setTimeout(() => r.remove(), 700);
}
function rel(el) {   // element centre in .screen coordinates
  const s = screenEl().getBoundingClientRect(), r = el.getBoundingClientRect();
  return { x: r.left - s.left + r.width / 2, y: r.top - s.top + r.height / 2, r, s };
}
async function scrollTo(run, top, ms) {
  const c = content(); if (!c) return;
  const from = c.scrollTop, to = Math.max(0, Math.min(top, c.scrollHeight - c.clientHeight));
  if (Math.abs(to - from) < 2) return;
  const t0 = performance.now();
  for (;;) {
    const k = Math.min(1, (performance.now() - t0) / ms), e = k < 0.5 ? 2 * k * k : 1 - (-2 * k + 2) ** 2 / 2;
    c.scrollTop = from + (to - from) * e;
    if (k >= 1) return;
    await sleep(run, 16);
  }
}
async function ensureVisible(run, el) {
  const c = content(); if (!c || !c.contains(el)) return;
  const cr = c.getBoundingClientRect(), r = el.getBoundingClientRect();
  if (r.top >= cr.top + 8 && r.bottom <= cr.bottom - 110) return;   // keep clear of the caption bubble
  await scrollTo(run, c.scrollTop + (r.top - cr.top) - cr.height / 3, Math.max(250, run.T.glide));
}
/** Caption, glide to the element, ripple, then a real click on it (the app's own handler). */
async function tap(run, sel, text) {
  if (text) caption(text);
  let el = await waitFor(run, () => { const e = q(sel); return e && !e.disabled ? e : null; }, sel);
  await ensureVisible(run, el);
  const p = rel(el); await glide(run, p.x, p.y);
  await sleep(run, run.T.hold);
  ripple(run); await sleep(run, run.T.tap);
  el = q(sel) || el; check(run);
  el.click();
  await sleep(run, run.T.tap);
}

// ---------------------------------------------------------------- the scripted session
async function step(run, label, fn) {
  const t = performance.now(); await fn(); run.timings.push({ step: label, ms: Math.round(performance.now() - t) });
}
function deepestSquat() {
  const D = internals.Squat.SQ; let best = 0, v = -Infinity;
  for (let i = 0; i < D.n; i++) { const k = D.knee_deg_video[i]; if (Number.isFinite(k) && k > v) { v = k; best = i; } }
  return best;
}
async function flow(run) {
  const T = run.T;
  await step(run, 'home', async () => {
    resetDemo(); await waitScreen(run, 'home', 4000);
    const s = screenEl().getBoundingClientRect();
    place(run, s.width / 2, s.height - 140, 0); layer().classList.add('on');
    caption('A therapist opens High Three with patient P-18'); await sleep(run, T.hold);
  });
  await step(run, 'devices', async () => {
    await tap(run, '[data-act="go"][data-v="devices"]', 'Open Devices'); await waitScreen(run, 'devices');
    await tap(run, '[data-test="sleeve"]', 'Choose the textile leg sleeve'); await waitScreen(run, 'squatIntro');
    caption('Squat intro: knee and hip textile sensors, camera as reference'); await sleep(run, T.hold);
    await tap(run, '[data-act="squatStart"]', 'Start the calibration'); await waitScreen(run, 'squatCal');
  });
  await step(run, 'calibrate', async () => {
    const caps = [];
    const on = (e) => caps.push(e.detail.pose);
    document.addEventListener('ht-squat', on);
    try {
      caption('Pose 1: stand upright, capture is automatic after a steady 1.5 s');
      const ring = await waitFor(run, () => q('#ring'), 'ring');
      const p = rel(ring); await glide(run, p.x - 70, p.y - 10);
      for (let guard = 0; guard < 4; guard++) {
        await waitFor(run, () => caps.includes('stand') || name() !== 'squatCal', 'stand capture', 45000);
        if (name() === 'squatCal') caption('Pose 2: deep squat, hold it until the rings fill');
        await waitFor(run, () => name() === 'squatLive' || name() === 'squatWarn', 'squat capture', 45000);
        if (name() === 'squatLive') break;
        await tap(run, '[data-act="squatRetry"]', 'Sensor check failed: retry the deep squat'); await waitScreen(run, 'squatCal');
        caps.length = 0; caps.push('stand');
      }
      if (name() !== 'squatLive') throw new Error('tour: calibration did not finish');
    } finally { document.removeEventListener('ht-squat', on); }
  });
  await step(run, 'replay', async () => {
    caption('Replay: sensor vs camera vs skin markers');
    const cam = await waitFor(run, () => { const v = q('#cam video'); return v && v.readyState >= 2 ? q('#cam') : null; }, 'replay video', 10000);
    const p = rel(cam); await glide(run, p.x + 60, p.y + 40);
    await sleep(run, T.play);
    await tap(run, '[data-act="squatToggle"]', 'Pause the replay');
    // drag the scrub bar to the deepest squat
    caption('Scrub to the deepest squat');
    const sc = await waitFor(run, () => q('[data-test="scrub"]'), 'scrub');
    await ensureVisible(run, sc);
    const max = Number(sc.max) || 1, from = Number(sc.value), to = deepestSquat();
    const thumb = (v) => { const r = rel(sc); return { x: r.r.left - r.s.left + 8 + (v / max) * (r.r.width - 16), y: r.y }; };
    let pt = thumb(from); await glide(run, pt.x, pt.y); ripple(run); await sleep(run, T.tap);
    const n = Math.max(6, Math.round(T.scrubMs / 30));
    for (let k = 1; k <= n; k++) {
      const v = Math.round(from + (to - from) * (k / n));
      sc.value = String(v); sc.dispatchEvent(new Event('input', { bubbles: true }));
      pt = thumb(v); place(run, pt.x, pt.y, 0);
      await sleep(run, T.scrubMs / n);
    }
    sc.dispatchEvent(new Event('change', { bubbles: true }));
    run.scrubbedTo = to;
    await sleep(run, T.hold);
    await tap(run, '[data-act="squatToggle"]', 'Play again');
    await sleep(run, T.afterPlay);
  });
  await step(run, 'save', async () => {
    await tap(run, '[data-act="squatSave"]', 'Save the session for patient P-18'); await waitScreen(run, 'picker');
    await tap(run, '[data-act="pickPatient"][data-v="P-18"]', 'Save the session for patient P-18');
    await tap(run, '[data-act="confirmPatient"]', 'Save the session for patient P-18'); await waitScreen(run, 'session');
    const ss = internals.store.sessions.find((x) => x.kind === 'SQUAT' && x.patientId === 'P-18' && x.startTime >= run.wall0);
    if (!ss) throw new Error('tour: saved squat session for P-18 not found');
    run.sessionId = ss.id;
  });
  await step(run, 'sessions', async () => {
    await tap(run, '[data-test="to-sessions"]', 'Open Sessions'); await waitScreen(run, 'sessions');
    await tap(run, `[data-test="session-row"][data-id="${run.sessionId}"]`, 'The session is in Sessions with its timeline');
    await waitScreen(run, 'session');
    run.reopened = nav.top.p.id === run.sessionId;
    const c = content(); const s = screenEl().getBoundingClientRect();
    await glide(run, s.width - 40, s.height / 2);
    await scrollTo(run, c.scrollHeight, T.scroll);
  });
  await step(run, 'end', async () => {
    caption('Done — this is the full wearable workflow');
    await sleep(run, T.end);
    layer().classList.add('fade');
    await sleep(run, 600);
  });
}

function cleanup(keepCaption = false) {
  const o = screenEl()?.querySelector('.tour-layer');
  if (o) { if (keepCaption) { o.classList.add('fade'); setTimeout(() => o.remove(), 600); } else o.remove(); }
  const b = btnEl(); if (b) b.disabled = false;
  const st = stopEl(); if (st) st.hidden = true;
}

/** Start (or restart) the tour. Resolves with { ok, stopped, error, timings, totalMs, sessionId }. */
export async function start({ fast = false } = {}) {
  if (R) stop();
  const run = R = { aborted: false, T: fast ? FAST : NORMAL, t0: performance.now(), wall0: Date.now(), timings: [], x: 0, y: 0 };
  const b = btnEl(); if (b) b.disabled = true;
  const st = stopEl(); if (st) st.hidden = false;
  let res;
  try {
    await flow(run);
    res = { ok: true, stopped: false };
  } catch (e) {
    res = e instanceof Abort ? { ok: false, stopped: true } : { ok: false, stopped: false, error: String(e && e.message || e) };
    if (!(e instanceof Abort)) console.warn(e);
  }
  Object.assign(res, { timings: run.timings, totalMs: Math.round(performance.now() - run.t0), sessionId: run.sessionId, reopened: !!run.reopened, scrubbedTo: run.scrubbedTo });
  if (R === run) { R = null; cleanup(); }
  tour.last = res;
  return res;
}
/** End the tour at once and leave the UI where it is. */
export function stop() {
  if (!R) return;
  R.aborted = true; R = null; cleanup();
}

let wired = false;
export function init() {
  if (wired) return; wired = true;
  btnEl()?.addEventListener('click', () => { start(); });
  stopEl()?.addEventListener('click', (e) => { e.preventDefault(); stop(); });
  // any real (trusted) tap on the phone ends the tour; the tour's own clicks are synthetic
  document.querySelector('.phone')?.addEventListener('pointerdown', (e) => { if (e.isTrusted && R) stop(); }, true);
  if (new URLSearchParams(location.search).get('tour') === 'squat') start();
}
