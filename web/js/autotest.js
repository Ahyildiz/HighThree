// index.html?autotest=1 (&fast=1 for 2x clips): drives the whole demo flow through the real UI (clicks on the rendered
// buttons), with no user input. Report -> <pre id="autotest"> + console.log, ending in AUTOTEST PASS / AUTOTEST FAIL.
import { boot, internals, resetDemo, nav } from './app.js';
import { LM, mathTimes, settings } from './feed.js';
import { AngleProcessor, handFromFrame, FINGERS } from './handmath.js';

const out = document.getElementById('autotest');
const lines = [];
const fails = [];
const T0 = performance.now();
const log = (m) => { lines.push(m); out.textContent = lines.join('\n'); console.log(`HTAUTO ${m}`); };
const check = (ok, what) => { log(`${ok ? 'ok  ' : 'FAIL'} ${what}`); if (!ok) fails.push(what); return ok; };
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const q = (sel) => document.querySelector(`#app ${sel}`);
const screen = () => nav.top.name;
const pct = (a, p) => { const s = [...a].sort((x, y) => x - y); return s.length ? s[Math.min(s.length - 1, Math.floor(p * s.length))] : NaN; };
const r1 = (x) => (Number.isFinite(x) ? x.toFixed(1) : '-');

async function waitFor(fn, what, ms = 8000) {
  const t = performance.now();
  while (performance.now() - t < ms) { try { if (fn()) return true; } catch (e) { /* not yet */ } await sleep(40); }
  throw new Error(`timeout waiting for ${what} (screen=${screen()})`);
}
const waitScreen = (name, ms) => waitFor(() => screen() === name, `screen ${name}`, ms);
async function tap(sel) {
  await waitFor(() => q(sel) && !q(sel).disabled, `element ${sel}`);
  q(sel).click();
  await sleep(30);
}
const SHOTS = new URLSearchParams(location.search).get('shots') === '1';
async function shot(name) { if (!SHOTS) return; await sleep(400); window.__shot = name; while (window.__shot) await sleep(50); }
const nextCapture = () => new Promise((res) => document.addEventListener('ht-capture', (e) => res(e.detail), { once: true }));
const text = (sel) => (q(sel)?.textContent || '').replace(/\s+/g, ' ').trim();

/** Wearable demo · Squat: Home row -> intro -> two automatic captures -> live replay (r, MAE, play/pause, scrub) -> save -> Sessions; warning + retry via a forced implausible stand. */
async function squatFlow() {
  const D = internals.Squat.SQ; const ref = D.meta.calibration.reference_run;
  let t = performance.now();
  await tap('[data-act="tab"][data-v="home"]'); await waitScreen('home');
  await tap('[data-test="squat-row"]'); await waitScreen('squatIntro');
  check(/Textile leg sleeve · 2 sensors · recorded/.test(text('[data-test="squat-device"]')) && /camera angle is the reference/.test(text('[data-test="squat-intro"]')), 'squat intro: description + device card "Textile leg sleeve · 2 sensors · recorded"');
  log(`squat data: ${D.n} samples, squat.json load ${r1(boot.squatMs)} ms, paper alignment r knee ${D.meta.alignment.r_knee} hip ${D.meta.alignment.r_hip}`);
  await shot('14_squat_intro');
  const caps = [];
  const onCap = (e) => caps.push({ ...e.detail, at: performance.now() });
  document.addEventListener('ht-squat', onCap);
  await tap('[data-act="squatStart"]'); await waitScreen('squatCal');
  const t0 = performance.now();
  check(/Stand upright/.test(text('[data-test="squat-pose"]')), 'calibrate pose 1: "Stand upright"');
  await waitFor(() => q('#cam video') && q('#cam video').readyState >= 2, 'squat video ready', 8000);
  await waitFor(() => document.querySelectorAll('#app .scard').length === 2 && /pF/.test(text('[data-test="pf-knee"]')), 'live pF cards', 4000);
  check(true, 'live pF reading + steadiness ring for knee and hip sensors');
  await shot('15_squat_stand');
  const budget = (12000 / settings.rate) + 8000;
  await waitFor(() => caps.length >= 1, 'automatic stand capture', budget);
  check(/Deep squat/.test(text('[data-test="squat-pose"]')) || caps.length >= 2, 'calibrate pose 2: "Deep squat" after the stand capture');
  await waitFor(() => caps.length >= 2, 'automatic squat capture', budget);
  await waitScreen('squatLive', 5000);
  document.removeEventListener('ht-squat', onCap);
  for (const c of caps) {
    const r = ref[c.pose];
    log(`squat capture ${c.pose}: automatic, ${Math.round(c.at - t0)} ms after Start (clip ${(c.cap.tMs / 1000).toFixed(2)} s, ${c.cap.samples} samples) · knee ${c.cap.pf.knee.toFixed(1)} pF -> ${c.cap.deg.knee.toFixed(1)}°, hip ${c.cap.pf.hip.toFixed(1)} pF -> ${c.cap.deg.hip.toFixed(1)}°`);
    check(Math.abs(c.cap.pf.knee - r.knee_pf) < 2 && Math.abs(c.cap.pf.hip - r.hip_pf) < 2 && Math.abs(c.cap.deg.knee - r.knee_deg) < 1 && Math.abs(c.cap.deg.hip - r.hip_deg) < 1,
      `${c.pose} capture matches the build's reference run (${r.knee_pf} / ${r.hip_pf} pF)`);
  }
  check(caps.length === 2 && caps[0].pose === 'stand' && caps[1].pose === 'squat' && caps[1].state === 'done', 'both captures automatic (no taps), calibration done');
  log(`flow 6a (squat calibration) ${Math.round(performance.now() - t)} ms`);

  // live / replay
  t = performance.now();
  await waitFor(() => q('#cam video') && q('#cam video').readyState >= 2, 'live video ready', 8000);
  await sleep(600);
  await shot('16_squat_live');
  for (const j of ['knee', 'hip']) {
    const e = q(`[data-test="fit-${j}"]`);
    const r = Number(e.dataset.r), mae = Number(e.dataset.mae), rc = Number(e.dataset.rcam), mc = Number(e.dataset.maecam);
    log(`squat ${j}: sensor(calibrated) vs markers r ${r.toFixed(3)} MAE ${mae.toFixed(1)}° | MediaPipe vs markers r ${rc.toFixed(3)} MAE ${mc.toFixed(1)}°`);
    check(r >= 0.85, `${j}: r(sensor calibrated vs markers) ${r.toFixed(3)} >= 0.85`);
    check(/°$/.test(text(`[data-test="v-${j}-sensor"]`)) && !!q(`#ch-${j} svg polyline`), `${j}: three numbers + scrolling chart`);
  }
  const live = internals.SCREENS.squatLive;
  const u0 = live.updates, i0 = live.feed.idx, w0 = performance.now();
  await sleep(2000);
  const ups = (live.updates - u0) / ((performance.now() - w0) / 1000);
  log(`squat live: ${ups.toFixed(1)} UI updates/s (sample index ${i0} -> ${live.feed.idx}, driver ${live.feed.driver}${live.feed.stalls ? `, ${live.feed.stalls} stall restarts` : ''})`);
  check(ups >= 12 * Math.min(1, settings.rate), 'squat live replay updates >= 12/s');
  await tap('[data-act="squatToggle"]');
  const ip = live.feed.idx; await sleep(500);
  check(live.feed.paused && live.feed.idx === ip && /Play/.test(text('#sqPlay')), 'Pause holds the frame');
  await tap('[data-act="squatToggle"]'); await sleep(700);
  check(!live.feed.paused && live.feed.idx !== ip, 'Play plays again (comment #18)');
  const sc = q('[data-test="scrub"]'); sc.value = '600'; sc.dispatchEvent(new Event('input')); sc.dispatchEvent(new Event('change'));
  await waitFor(() => Math.abs(live.feed.idx - 600) <= 20, 'scrub to sample 600', 4000);
  check(true, `scrub seeks the replay (index ${live.feed.idx})`);
  log(`flow 6b (squat live) ${Math.round(performance.now() - t)} ms`);

  // save to a patient -> Sessions
  t = performance.now();
  await tap('[data-act="squatSave"]'); await waitScreen('picker');
  await tap('[data-act="pickPatient"][data-v="P-18"]');
  await tap('[data-act="confirmPatient"]'); await waitScreen('session');
  check(text('[data-test="session-patient"]') === 'P-18' && !!q('[data-test="squat-chart"] svg polyline'), 'squat session saved for P-18 with its chart');
  await shot('17_squat_session');
  await tap('[data-test="to-sessions"]'); await waitScreen('sessions');
  const row = text('[data-test="session-row"]');
  check(/^P-18 · Leg R · Squat · textile sensors/.test(row) && /Textile leg sleeve/.test(row), `Sessions: latest "${row.slice(0, 60)}"`);
  await tap('[data-test="session-row"]'); await waitScreen('session');
  const tl = text('[data-test="timeline"]');
  check(/Squat calibration started/.test(tl) && /Stand upright captured/.test(tl) && /Deep squat captured/.test(tl) && /Saved for P-18/.test(tl), 'squat timeline: start, captures, save');
  log(`flow 6c (squat save + reopen) ${Math.round(performance.now() - t)} ms`);

  // implausible capture -> warning screen -> Retry deep squat
  const w = internals.squatForceWarning();
  check(w.kind === 'warning' && w.bad.length === 1 && w.bad[0].joint === 'knee' && w.bad[0].fraction < 0.5, `implausible span -> warning on the knee sensor (${Math.round((w.bad[0]?.fraction || 0) * 100)}% of expected)`);
  nav.stack.push({ name: 'squatCal', p: {} }); nav.go('squatWarn'); await waitScreen('squatWarn');   // as reached from the calibrate screen
  check(/Check the knee sensor/.test(text('[data-test="squat-warn-title"]')), 'warning screen names the knee sensor');
  await shot('18_squat_warning');
  await tap('[data-act="squatRetry"]'); await waitScreen('squatCal');
  check(/Retry deep squat/.test(text('[data-test="squat-pose"]')), 'Retry -> "Retry deep squat" (stand kept)');
  await tap('[data-act="back"]'); await waitScreen('session');
  await tap('[data-act="back"]'); await waitScreen('sessions');
  await tap('[data-act="tab"][data-v="home"]'); await waitScreen('home');
}

/** Guided tour: button in the side panel, full run reaches the saved squat session for P-18, Stop ends a second run. */
async function tourFlow() {
  const T = await import('./tour.js');
  const full = new URLSearchParams(location.search).get('tourfull') === '1';
  const b = document.getElementById('tourBtn');
  check(!!b && !!b.closest('aside.caption') && /Wearable demo — Textile knee & hip sensors/.test(b.textContent) && /Textile leg sleeve · 2 sensors · recorded/.test(b.textContent), 'tour button in the side panel (two lines)');
  const p = T.start({ fast: !full });
  await waitFor(() => b.disabled && !document.getElementById('tourStop').hidden && !!document.querySelector('.screen .tour-finger'), 'tour running (button disabled, Stop shown, finger)', 3000);
  check(true, 'tour running: button disabled, Stop link shown, finger cursor in the phone');
  const r = await p;
  log(`tour (${full ? 'normal' : 'test'} speed): ${r.timings.map((x) => `${x.step} ${x.ms} ms`).join(' · ')} · total ${r.totalMs} ms`);
  check(r.ok, `tour finished${r.error ? ` (${r.error})` : ''}`);
  const ss = internals.store.sessions.find((x) => x.id === r.sessionId);
  check(!!ss && ss.patientId === 'P-18' && ss.kind === 'SQUAT' && ss.title === 'Squat · textile sensors', 'tour saved a new "Squat · textile sensors" session for P-18');
  check(screen() === 'session' && r.reopened && nav.top.p.id === r.sessionId, 'tour ends on the reopened squat session (from Sessions)');
  check(Math.abs(r.scrubbedTo - internals.Squat.SQ.knee_deg_video.reduce((bi, v, i, a) => (v > a[bi] ? i : bi), 0)) <= 1, `tour scrubbed to the deepest squat (index ${r.scrubbedTo})`);
  check(!b.disabled && !document.querySelector('.screen .tour-layer'), 'after the tour: button enabled, cursor gone');
  // Stop: start again, stop mid-way, UI stays where it is
  const p2 = T.start({ fast: true });
  await waitFor(() => screen() === 'squatIntro' || screen() === 'squatCal', 'second tour reaches the squat intro', 8000);
  const at = screen();
  document.getElementById('tourStop').click();
  const r2 = await p2;
  await sleep(300);
  check(r2.stopped && !T.tour.running && !b.disabled && document.getElementById('tourStop').hidden && !document.querySelector('.screen .tour-layer') && screen() === at, `Stop ends the tour at once and leaves the UI on ${at}`);
  for (let i = 0; i < 4 && screen() !== 'home'; i++) { await tap('[data-act="back"]'); await sleep(60); }
  await waitScreen('home');
}

/** Home -> Devices -> Textile glove (Forget if paired) -> Pair <side> -> Later -> Home. */
/** Sessions › + New session: empty state, chooser (patient + what to measure), Hand R guided flow saved for the chosen
 *  patient without a picker, back to Sessions with it on top + highlighted; Squat routes to the squat intro. */
async function newSessionFlow() {
  let t = performance.now();
  const st = internals.store;
  const keep = st.sessions; st.sessions = [];
  await tap('[data-act="tab"][data-v="sessions"]'); await waitScreen('sessions');
  check(!!q('[data-test="new-session"]') && text('[data-test="no-sessions"]') === 'No sessions yet', 'Sessions empty state: "+ New session" button + "No sessions yet"');
  st.sessions = keep;
  await tap('[data-act="tab"][data-v="home"]'); await tap('[data-act="tab"][data-v="sessions"]'); await waitScreen('sessions');
  check(q('.col > button')?.dataset.test === 'new-session' && /\+ New session/.test(text('[data-test="new-session"]')), '"+ New session" is the first element above the list');
  await tap('[data-test="new-session"]'); await waitScreen('newSession');
  const opts = [...document.querySelectorAll('#app #nsWhat option')].map((o) => o.value).join(',');
  check(opts === 'HAND_L,HAND_R,SQUAT' && /^P-\d\d$/.test(text('[data-test="ns-patient"]')), `chooser: patient ${text('[data-test="ns-patient"]')} (last used), measure ${opts}`);
  await tap('[data-act="go"][data-v="picker"]'); await waitScreen('picker');
  await tap('[data-act="pickPatient"][data-v="P-21"]'); await tap('[data-act="confirmPatient"]'); await waitScreen('newSession');
  check(text('[data-test="ns-patient"]') === 'P-21', 'chooser: patient changed to P-21');
  await shot('19_new_session');
  log(`flow 6N-a (chooser) ${Math.round(performance.now() - t)} ms`);
  // Squat -> the existing wearable demo intro
  q('#nsWhat').value = 'SQUAT'; q('#nsWhat').dispatchEvent(new Event('change'));
  await tap('[data-test="ns-start"]'); await waitScreen('squatIntro');
  check(true, 'New session › Squat · textile leg sleeve -> squat intro');
  await tap('[data-act="back"]'); await waitScreen('newSession');
  // Hand R -> guided prepare -> poses -> results -> save (no picker) -> session -> Sessions
  t = performance.now();
  q('#nsWhat').value = 'HAND_R'; q('#nsWhat').dispatchEvent(new Event('change'));
  await tap('[data-test="ns-start"]'); await waitScreen('prepare');
  check(text('[data-test="prep-patient"]') === 'P-21' && !!q('.chip.sel[data-v="RIGHT"]'), 'New session › Hand R › Start -> Prepare (P-21, right hand)');
  await tap('[data-act="prepStart"]');
  await waitFor(() => screen() === 'camera' || screen() === 'pose', 'camera or pose screen');
  if (screen() === 'camera') await tap('[data-act="allowCam"]');
  await poseLoop(false);
  check(text('[data-test="results-patient"]') === 'P-21', 'Results: owner is the chosen patient P-21');
  await tap('[data-act="saveCal"]'); await waitScreen('session');
  check(text('[data-test="session-patient"]') === 'P-21' && nav.stack.map((x) => x.name).join('>') === 'home>sessions>session', 'saved without a picker, opened, Back leads to Sessions');
  const id = nav.top.p.id;
  await tap('[data-act="back"]'); await waitScreen('sessions');
  const top = q('[data-test="session-row"]');
  check(top?.dataset.id === id && !!q('.nshl [data-test="session-row"]') && /^● P-21 · Hand R · Calibration 5\/5/.test(text('[data-test="session-row"]')), `Sessions: new session on top, highlighted "${text('[data-test="session-row"]').slice(0, 50)}"`);
  log(`flow 6N-b (new session › Hand R guided › save) ${Math.round(performance.now() - t)} ms`);
}

/** Sessions › New session › Free movement: Type chips, part + name, record the Track clip with a Mark,
 *  summary (ROM per finger, chart), Save -> top of Sessions + detail; empty name -> "Free movement"; Discard keeps nothing. */
async function freeMovementFlow() {
  let t = performance.now();
  const st = internals.store;
  await tap('[data-act="tab"][data-v="sessions"]'); await waitScreen('sessions');
  await tap('[data-test="new-session"]'); await waitScreen('newSession');
  const types = [...document.querySelectorAll('#app [data-act="nsType"]')].map((b) => b.textContent.trim()).join(',');
  check(types === 'Guided calibration,Free movement' && !!q('[data-act="nsType"][data-v="GUIDED"].sel') && !!q('#nsWhat'), `chooser Type: ${types} (Guided selected by default)`);
  await tap('[data-act="nsType"][data-v="FREE"]');
  const parts = [...document.querySelectorAll('#app #nsPart option')].map((o) => o.value).join(',');
  check(!!q('[data-act="nsType"][data-v="FREE"].sel') && !q('#nsWhat') && parts === 'AUTO,HAND_L,HAND_R' && q('#nsName')?.placeholder === 'e.g. Reach to shelf',
    `Free movement: body part ${parts} + movement name (placeholder "${q('#nsName')?.placeholder}")`);
  q('#nsPart').value = 'HAND_R'; q('#nsPart').dispatchEvent(new Event('change'));
  q('#nsName').value = 'Reach to shelf'; q('#nsName').dispatchEvent(new Event('input'));
  await tap('[data-test="ns-start"]'); await waitScreen('free');
  check(text('.backbar h2') === 'Reach to shelf' && !!q('[data-test="fr-start"]'), 'free screen: title "Reach to shelf", Start button');
  await waitFor(() => q('#cam video') && q('#cam video').readyState >= 2, 'free video ready', 8000);
  await waitFor(() => q('[data-test="fr-start"]') && !q('[data-test="fr-start"]').disabled && document.querySelectorAll('#frGrid .val').length === 5, 'hand in view -> Start enabled + 5 live cards', 8000);
  check(true, 'live camera + 5 live finger angle cards, Start enabled once the hand is in view');
  log(`flow 6F-a (chooser › free › live) ${Math.round(performance.now() - t)} ms`);
  await shot('20_free_live');
  t = performance.now();
  await tap('[data-test="fr-start"]');
  await waitFor(() => !!q('[data-test="fr-stop"]') && !!q('[data-test="fr-mark"]'), 'Stop + Mark while recording', 2000);
  const recMs = 3000 / settings.rate;
  await sleep(recMs / 2);
  await tap('[data-test="fr-mark"]');
  check(/Mark \(1\)/.test(text('[data-test="fr-mark"]')) && /● 0:0\d/.test(text('[data-test="fr-timer"]')), `recording: timer "${text('[data-test="fr-timer"]')}", Mark -> "${text('[data-test="fr-mark"]')}"`);
  await sleep(recMs / 2);
  const FRr = internals.FR; const rawRows = FRr.t.length;
  await tap('[data-test="fr-stop"]');
  await waitFor(() => !!q('[data-test="fr-save"]'), 'summary', 2000);
  const romRows = document.querySelectorAll('#app [data-test="rom-row"]').length;
  check(romRows === 5 && /Duration 0:0\d · Marks 1/.test(text('[data-test="fr-summary"]')) && !!q('[data-test="fr-chart"] svg polyline'),
    `summary: ${romRows} ROM rows, "${text('[data-test="fr-summary"]')}", chart (${rawRows} raw rows)`);
  check(rawRows >= 20, `recorded ${rawRows} frames over ${(FRr.durationMs / 1000).toFixed(1)} s`);
  await shot('21_free_summary');
  await tap('[data-test="fr-save"]'); await waitScreen('session');
  const ss = st.sessions.find((x) => x.id === nav.top.p.id);
  const ds = ss?.trace; const perSec = {}; (ds?.t || []).forEach((x) => { const k = Math.floor(x / 1000); perSec[k] = (perSec[k] || 0) + 1; });
  check(!!ss && ss.kind === 'FREE' && ss.title === 'Reach to shelf' && ss.patientId === 'P-21' && Object.keys(ss.rom).length === 5 &&
    ss.events.map((e) => e.type).join(',') === 'START,MARK,STOP,SAVED', `saved: FREE "${ss?.title}" for ${ss?.patientId}, ROM ${Object.keys(ss?.rom || {}).length} joints, events ${ss?.events.map((e) => e.type).join(',')}`);
  check(ds && ds.t.length >= 2 && Math.max(...Object.values(perSec)) <= 10 && ds.t.length < rawRows, `trace downsampled to ≤ 10 Hz: ${ds?.t.length} of ${rawRows} rows, max ${Math.max(...Object.values(perSec))}/s`);
  check(text('[data-test="session-title"]') === 'Reach to shelf' && document.querySelectorAll('#app [data-test="rom-row"]').length === 5 && !!q('[data-test="session-chart"] svg') && /Mark 1/.test(text('[data-test="timeline"]')),
    'session detail: title, ROM per joint, chart with the mark, timeline Start · Mark 1 · Stopped');
  await shot('22_free_session');
  await tap('[data-act="back"]'); await waitScreen('sessions');
  check(q('[data-test="session-row"]')?.dataset.id === ss.id && /^● P-21 · Hand R · Reach to shelf/.test(text('[data-test="session-row"]')), `Sessions: free session on top "${text('[data-test="session-row"]').slice(0, 40)}"`);
  log(`flow 6F-b (record · mark · stop · save) ${Math.round(performance.now() - t)} ms`);
  // empty name -> "Free movement"; Discard keeps nothing
  t = performance.now();
  const n0 = st.sessions.length;
  await tap('[data-test="new-session"]'); await waitScreen('newSession');
  await tap('[data-act="nsType"][data-v="FREE"]');
  q('#nsName').value = '  '; q('#nsName').dispatchEvent(new Event('input'));
  await tap('[data-test="ns-start"]'); await waitScreen('free');
  check(text('.backbar h2') === 'Free movement', 'empty movement name -> "Free movement"');
  await waitFor(() => q('[data-test="fr-start"]') && !q('[data-test="fr-start"]').disabled, 'Start enabled', 8000);
  await tap('[data-test="fr-start"]'); await sleep(400); await tap('[data-test="fr-stop"]');
  await tap('[data-test="fr-discard"]'); await waitScreen('newSession');
  check(st.sessions.length === n0, 'Discard -> back to the chooser, nothing saved');
  await tap('[data-act="back"]'); await waitScreen('sessions');
  log(`flow 6F-c (default title · discard) ${Math.round(performance.now() - t)} ms`);
}

async function pairGlove(side) {
  await tap('[data-act="go"][data-v="devices"]'); await waitScreen('devices');
  await tap('[data-test="glove"]'); await waitScreen('glove');
  if (q('[data-act="forget"]')) { await tap('[data-act="forget"]'); await waitScreen('devices'); await tap('[data-test="glove"]'); await waitScreen('glove'); }
  await tap('[data-act="go"][data-v="pairSide"]'); await waitScreen('pairSide');
  await tap(`[data-act="pickSide"][data-v="${side}"]`);
  await tap('[data-act="pair"]'); await waitScreen('paired', 8000);
  await tap('[data-act="later"]'); await waitScreen('home');
}

/** Guided calibration pose loop (pose screen -> results); mirror = left hand (mirrored clip + landmarks). */
async function poseLoop(mirror) {
  const sh = mirror ? async () => {} : shot;
  let mirrorChecked = false;
  const caps = [];
  let warned = null, retried = null;
  for (let guard = 0; guard < 9 && screen() !== 'results'; guard++) {
    await waitScreen('pose');
    await waitFor(() => q('#cam video') && q('#cam video').readyState >= 2, 'video ready', 8000);
    const title = text('[data-test="pose-title"]');
    if (!caps.length) await sh('06_pose_open'); if (caps.length === 3) await sh('07_pose_pinch');
    if (!mirrorChecked) {
      mirrorChecked = true;
      const f = internals.SCREENS.pose.feed;
      await waitFor(() => f.rows[f.idx], 'first tracked frame', 4000);
      const fr = f.data.frames[f.idx], src = LM.get(f.clip).frames[f.idx];
      const dx = Math.max(...[...Array(21).keys()].map((k) => Math.abs(fr[3][k * 3] - (mirror ? 1 - src[3][k * 3] : src[3][k * 3]))));
      const mirrored = f.video.style.transform === 'scaleX(-1)';
      check(mirrored === mirror && dx < 1e-9 && f.rows[f.idx].side === (mirror ? 'LEFT' : 'RIGHT'),
        `${mirror ? 'left hand: video mirrored (scaleX(-1)), skeleton x = 1 − x of the recording' : 'right hand: video not mirrored, skeleton = recording'}, side ${f.rows[f.idx].side}`);
    }
    const ev = nextCapture();
    const tc = performance.now();
    await tap('[data-act="capture"]');
    const r = await Promise.race([ev, sleep(15000).then(() => {
      const f = internals.SCREENS.pose.feed; const v = f?.video;
      throw new Error(`capture timeout on "${title}" (feed t=${f?.t} frames=${f?.frames} cap=${JSON.stringify(f?.cap && { ...f.cap, resolve: 0 })} video t=${v?.currentTime} paused=${v?.paused} rs=${v?.readyState} seeking=${v?.seeking} err=${v?.error?.code})`);
    })]);
    const vals = FINGERS.map((f) => `${f} ${Math.round(r.per[f].mean)}°/r${Math.round(r.per[f].range)}`).join(' ');
    log(`capture "${title}" (${r.step}${r.retry ? `, retry ${r.retry}` : ''}) -> ${r.out}${r.bad.length ? ` [${r.bad.join(',')}]` : ''} in ${Math.round(performance.now() - tc)} ms · ${vals}`);
    caps.push(r);
    if (r.out === 'warning') {
      warned = r;
      await waitScreen('warning');
      check(r.step === 'pinch' && r.bad.length === 1 && r.bad[0] === 'index', 'warning raised on the index finger during the pinch (expected)');
      check(/Check your index finger/.test(text('[data-test="warn-title"]')) && /other four readings were kept/i.test(text('.col')), 'warning screen names the finger, four readings kept');
      await sh('08_warning');
      await tap('[data-act="go"][data-v="warnDetail"]'); await waitScreen('warnDetail');
      await sh('09_inspect');
      check(!!q('[data-test="trace"] svg polyline') && /moved/.test(text('[data-test="trace"]')), 'Inspect: index trace over the hold with the "moved" mark');
      await tap('[data-act="back"]'); await waitScreen('warning');
      await tap('[data-act="retryOnly"]'); await waitScreen('pose');
      check(/Retry index only/.test(text('[data-test="pose-title"]')), 'retry screen: "Retry index only"');
    } else if (r.retry) {
      retried = r;
      check(r.out === 'next' && r.bad.length === 0, 'index retry passes (retry clip)');
    } else {
      check(r.out === 'next' || r.out === 'done', `pose ${r.step} captured`);
    }
    if (r.out === 'next' || r.out === 'done') await waitFor(() => screen() !== 'pose' || !internals.SCREENS.pose.busy, 'next step', 4000);
  }
  await waitScreen('results', 6000);
  check(!!warned, `${mirror ? 'left hand: ' : ''}pinch warning happened`);
  check(!!retried, `${mirror ? 'left hand: ' : ''}retry happened`);
  return { caps };
}

export async function run() {
  try {
    await boot.ready;
    log(`High Three web autotest · ${navigator.userAgent.match(/(Edg|Chrome|Firefox|HeadlessChrome)\/[\d.]+/g)?.join(' ') || navigator.userAgent} · playback ${settings.rate}x`);
    log(`landmark JSON load ${r1(boot.landmarkMs)} ms (${boot.clips.length} clips)`);

    // ---- per clip: frames, detection rate, maths ms per frame (full AngleProcessor pipeline, every frame)
    for (const name of boot.clips) {
      const d = LM.get(name);
      const det = d.frames.filter((f) => f[1] != null).length;
      const ap = new AngleProcessor(); const ts = [];
      for (const fr of d.frames) { const t = performance.now(); ap.process(handFromFrame(fr), null); ts.push(performance.now() - t); }
      const avg = ts.reduce((a, b) => a + b, 0) / ts.length;
      log(`clip ${name}: ${d.n} frames, detection ${(100 * det / d.n).toFixed(1)}%, maths ${avg.toFixed(3)} ms/frame avg, p95 ${pct(ts, 0.95).toFixed(3)} ms`);
      check(det / d.n >= 0.9, `${name} detection >= 90%`);
    }

    // ---- clean state
    resetDemo();
    await waitScreen('home');

    // ---- 1. set up the device
    let t = performance.now();
    await tap('[data-act="go"][data-v="devices"]'); await waitScreen('devices');
    await tap('[data-test="glove"]'); await waitScreen('glove');
    await tap('[data-act="go"][data-v="pairSide"]'); await waitScreen('pairSide');
    await tap('[data-act="pickSide"][data-v="RIGHT"]');
    check(!!q('.chip.sel[data-v="RIGHT"]'), 'Right hand radio chip selected');
    await shot('01_pairside');
    await tap('[data-act="pair"]'); await waitScreen('pairing');
    await shot('02_pairing');
    await waitScreen('paired', 6000);
    check(text('[data-test="connected"]') === 'Device connected' && /5 sensors online/.test(text('.card')), '"Device connected" · glove · right hand · 5 sensors online');
    await shot('03_paired');
    await tap('[data-act="later"]'); await waitScreen('home');
    await shot('04_home');
    check(text('[data-test="home-device"]') === 'Textile glove' && /Right hand · 5 sensors online/.test(text('.card')), 'Home shows the glove as active device');
    log(`flow 1 (device setup) ${Math.round(performance.now() - t)} ms`);

    // ---- 2. follow the poses
    t = performance.now();
    await tap('[data-act="startCal"]'); await waitScreen('prepare');
    check(text('[data-test="prep-patient"]') === 'P-07' && /wrist and all five fingertips/.test(text('.col')), 'Preparation: patient ID, glove side, phone placement');
    await shot('05_prepare');
    await tap('[data-act="prepStart"]'); await waitScreen('camera');
    check(/pre-recorded video/.test(text('.col')), 'Camera access explains the recorded feed');
    await tap('[data-act="allowCam"]'); await waitScreen('pose');
    const { caps: rightCaps } = await poseLoop(false);
    log(`flow 2+3 (poses, warning, retry) ${Math.round(performance.now() - t)} ms`);

    // ---- 3/4. results, change patient, save, reopen
    t = performance.now();
    await shot('10_results');
    check(text('[data-test="results-count"]') === '5 of 5 passed', 'Results: 5 of 5 passed');
    check(/Index \(recovered\)/.test(text('.col')), 'Results: index marked recovered');
    await tap('[data-act="go"][data-v="picker"]'); await waitScreen('picker');
    await tap('[data-act="pickPatient"][data-v="P-12"]');
    await tap('[data-act="confirmPatient"]'); await waitScreen('results');
    check(text('[data-test="results-patient"]') === 'P-12' && /Textile glove · Right hand/.test(text('.col')), 'Results shows P-12 + device + side');
    await tap('[data-act="saveCal"]'); await waitScreen('session');
    check(text('[data-test="session-patient"]') === 'P-12', 'saved session opens for P-12');
    await tap('[data-test="to-sessions"]'); await waitScreen('sessions');
    const first = text('[data-test="session-row"]');
    check(/^P-12 · Hand R · Calibration 5\/5/.test(first) && /Textile glove/.test(first), `Sessions: latest record "${first.slice(0, 60)}"`);
    await tap('[data-test="session-row"]'); await waitScreen('session');
    await shot('11_session');
    const tl = text('[data-test="timeline"]');
    check(/Check your index/.test(tl) && /Index retry passed/.test(tl) && /Saved for P-12/.test(tl), 'timeline: warning, retry, save');
    log(`flow 4 (save + reopen) ${Math.round(performance.now() - t)} ms`);

    // ---- 4L. left hand = mirrored recording: pair Left -> calibrate (pinch warning on the index) -> retry -> save
    t = performance.now();
    await tap('[data-act="back"]'); await waitScreen('sessions');
    await tap('[data-act="tab"][data-v="home"]'); await waitScreen('home');
    await pairGlove('LEFT');
    check(/Left hand · 5 sensors online/.test(text('.card')), 'Home: glove paired for the left hand');
    await tap('[data-act="startCal"]'); await waitScreen('prepare');
    check(!!q('.chip.sel[data-v="LEFT"]'), 'Preparation: Left hand chip selected');
    await tap('[data-act="prepStart"]');
    await waitFor(() => screen() === 'camera' || screen() === 'pose', 'camera or pose screen');
    if (screen() === 'camera') { check(/mirrored for the left hand/.test(text('.col')), 'Camera access: feed mirrored for the left hand'); await tap('[data-act="allowCam"]'); }
    await waitScreen('pose');
    const { caps: leftCaps } = await poseLoop(true);
    check(text('[data-test="results-count"]') === '5 of 5 passed' && /Textile glove · Left hand/.test(text('.col')), 'left hand: Results 5 of 5 passed after the index retry');
    const dmax = Math.max(...leftCaps.flatMap((c, i) => FINGERS.map((f) => Math.abs(c.per[f].mean - (rightCaps[i]?.per[f].mean ?? NaN)))));
    check(leftCaps.length === rightCaps.length && dmax < 0.5, `left-hand angles equal the right-hand ones (max |Δ| ${r1(dmax)}°)`);
    await tap('[data-act="saveCal"]'); await waitScreen('session');
    await tap('[data-test="to-sessions"]'); await waitScreen('sessions');
    const lrow = text('[data-test="session-row"]');
    check(/Hand L · Calibration 5\/5/.test(lrow), `Sessions: left-hand record "${lrow.slice(0, 50)}"`);
    log(`flow 4L (left hand, mirrored) ${Math.round(performance.now() - t)} ms`);
    // back to the right hand for the remaining flows
    await tap('[data-act="tab"][data-v="home"]'); await waitScreen('home');
    await pairGlove('RIGHT');
    await tap('[data-act="tab"][data-v="patients"]'); await waitScreen('patients');
    // ---- 5. patients: compare + add
    t = performance.now();
    await tap('[data-test="patient-P-07"]'); await waitScreen('patient');
    await tap('[data-test="compare"]'); await waitScreen('compare');
    await shot('12_compare');
    const cmp = text('[data-test="compare-table"]');
    check(/2\.1 s/.test(cmp) && /1\.8 s/.test(cmp) && (cmp.match(/5\/5/g) || []).length === 2, 'P-07 comparison rendered (2.1 s -> 1.8 s, 5/5 both)');
    await tap('[data-act="back"]'); await waitScreen('patient');
    await tap('[data-act="back"]'); await waitScreen('patients');
    await tap('[data-act="go"][data-v="addPatient"]'); await waitScreen('addPatient');
    q('#pnum').value = '21'; q('#pini').value = 'zz'; q('#pdet').value = 'autotest';
    await tap('[data-act="createPatient"]'); await waitScreen('patients');
    await tap('[data-test="patient-P-21"]'); await waitScreen('patient');
    check(text('[data-test="no-activity"]') === 'No activity yet', 'new patient P-21 shows "no activity yet"');
    log(`flow 5 (patients) ${Math.round(performance.now() - t)} ms`);

    // ---- extras: exercises, settings
    await tap('[data-act="back"]'); await waitScreen('patients');
    await tap('[data-act="tab"][data-v="home"]'); await waitScreen('home');
    await tap('[data-act="go"][data-v="underdev"]'); await waitScreen('underdev');
    check(/Feature planned for later/.test(text('.col')), 'Exercises -> Under development');
    await tap('[data-act="back"]'); await waitScreen('home');
    await tap('[data-act="tab"][data-v="settings"]'); await waitScreen('settings');
    check(/Open: own · Fist: own/.test(text('[data-test="cal-state"]')), `Settings: calibration saved (${text('[data-test="cal-state"]')})`);
    await tap('[data-act="lang"][data-v="TR"]');
    check(text('.navbar button.sel') === 'Ayarlar', 'TR toggle switches labels');
    await tap('[data-act="lang"][data-v="EN"]');

    // ---- 6. wearable demo · squat
    await squatFlow();

    // ---- 6N. Sessions › + New session
    await newSessionFlow();

    // ---- 6F. Sessions › New session › Free movement
    await freeMovementFlow();

    // ---- 7. track: fps over 5 s
    await tap('[data-act="tab"][data-v="track"]'); await waitScreen('track');
    await waitFor(() => internals.SCREENS.track.feed && internals.SCREENS.track.feed.video.readyState >= 2, 'track video', 8000);
    await sleep(800);
    await shot('13_track');
    const feed = internals.SCREENS.track.feed;
    const f0 = feed.frames, p0 = feed.processed, a0 = feed.videoAdvanced, w0 = performance.now();
    await sleep(5000);
    const secs = (performance.now() - w0) / 1000;
    const vsecs = feed.videoAdvanced - a0;
    const presented = (feed.frames - f0) / secs;
    const tracked = (feed.processed - p0) / Math.max(1e-6, vsecs);
    const vals = [...document.querySelectorAll('#agrid .val')].map((e) => e.textContent);
    log(`Track: ${tracked.toFixed(1)} landmark frames processed per video second (${feed.processed - p0} frames over ${vsecs.toFixed(1)} s of video in ${secs.toFixed(1)} s wall) · presented ${presented.toFixed(1)} fps (info) · driver ${feed.driver}${feed.stalls ? ` · ${feed.stalls} stall restarts` : ''} · values ${vals.join(' ')}`);
    check(tracked >= 25 && vsecs >= 0.8 * secs * settings.rate, 'Track tracking rate >= 25 frames per video second, video playing');
    check(vals.length === 5 && vals.every((v) => /°$/.test(v)), 'Track shows 5 live channel readings');
    const mt = mathTimes.slice();
    log(`live maths (all feeds): ${mt.length} frames, ${r1(mt.reduce((a, b) => a + b, 0) / mt.length * 1000)} µs avg, p95 ${r1(pct(mt, 0.95) * 1000)} µs`);
    // Track › Hand L -> mirrored feed, label Left, live readings
    await tap('[data-act="trackPart"][data-v="HAND_L"]');
    await waitFor(() => internals.SCREENS.track.feed?.mirror && /^Hand L · /.test(text('#tstate')) && [...document.querySelectorAll('#agrid .val')].every((e) => /°$/.test(e.textContent)), 'Track Hand L tracking', 6000);
    check(q('#cam video').style.transform === 'scaleX(-1)', `Track › Hand L: mirrored feed, "${text('#tstate')}", 5 readings`);
    await tap('[data-act="trackPart"][data-v="AUTO"]');
    check(internals.SCREENS.track.feed?.mirror === true, 'Track › Auto keeps the last selected hand (left)');
    await tap('[data-act="trackPart"][data-v="HAND_R"]');
    // Track › Leg -> the squat demo link
    await tap('[data-act="trackPart"][data-v="LEG_R"]');
    await tap('[data-test="squat-link"]'); await waitScreen('squatIntro');
    check(true, 'Track › Leg R shows "See it with a real textile sensor" -> squat intro');
    await tap('[data-act="back"]'); await waitScreen('track');

    // ---- 8. guided wearable tour (side-panel button; test speed unless &tourfull=1)
    await tourFlow();
  } catch (e) {
    fails.push(String(e && e.message || e));
    log(`ERROR ${e && e.stack || e}`);
  }
  log(`total ${Math.round(performance.now() - T0)} ms`);
  log(fails.length ? `AUTOTEST FAIL ${fails.join(' | ')}` : 'AUTOTEST PASS');
  document.title = fails.length ? 'AUTOTEST FAIL' : 'AUTOTEST PASS';
}
