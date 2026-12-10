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
    const caps = [];
    let warned = null, retried = null;
    for (let guard = 0; guard < 9 && screen() !== 'results'; guard++) {
      await waitScreen('pose');
      await waitFor(() => q('#cam video') && q('#cam video').readyState >= 2, 'video ready', 8000);
      const title = text('[data-test="pose-title"]');
      if (!caps.length) await shot('06_pose_open'); if (caps.length === 3) await shot('07_pose_pinch');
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
        await shot('08_warning');
        await tap('[data-act="go"][data-v="warnDetail"]'); await waitScreen('warnDetail');
        await shot('09_inspect');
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
    check(!!warned, 'pinch warning happened');
    check(!!retried, 'retry happened');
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

    // ---- 5. patients: compare + add
    t = performance.now();
    await tap('[data-act="back"]'); await waitScreen('sessions');
    await tap('[data-act="tab"][data-v="patients"]'); await waitScreen('patients');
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

    // ---- 6. track: fps over 5 s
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
  } catch (e) {
    fails.push(String(e && e.message || e));
    log(`ERROR ${e && e.stack || e}`);
  }
  log(`total ${Math.round(performance.now() - T0)} ms`);
  log(fails.length ? `AUTOTEST FAIL ${fails.join(' | ')}` : 'AUTOTEST PASS');
  document.title = fails.length ? 'AUTOTEST FAIL' : 'AUTOTEST PASS';
}
