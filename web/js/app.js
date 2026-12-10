// High Three — browser demo of the Android app (same IA, wording, colours). Plain ES modules, no build step.
import { Cal, FINGERS, JOINTS, channelsOf } from './handmath.js';
import { Feed, LM, loadLandmarks, channelsFor, settings as feedSettings } from './feed.js';
import * as Squat from './squat.js';

const Q = new URLSearchParams(location.search);
export const AUTOTEST = Q.get('autotest') === '1';
if (Q.get('fast') === '1') feedSettings.rate = 2;
const KEY = AUTOTEST ? 'ht_demo_autotest_v1' : 'ht_demo_v1';

// ---------------------------------------------------------------- strings (ui/Strings.kt, main labels EN/TR)
const STR = {
  EN: { home: 'Home', track: 'Track', patients: 'Patients', sessions: 'Sessions', settings: 'Settings', back: 'Back',
    tracking: 'Tracking', notInView: 'Not in view', exercises: 'Exercises', guidedCalibration: 'Guided calibration',
    cameraAccess: 'Camera access', allowCamera: 'Allow camera', underDevelopment: 'Under development',
    prepare: 'Prepare for calibration', start: 'Start', retryOnly: 'Retry %s only', inspect: 'Inspect the reading',
    results: 'Results', changePatient: 'Change patient', saveCalibration: 'Save calibration', saveForWhichPatient: 'Save for which patient?',
    savedSession: 'Saved session', addPatient: '+ Patient', createPatient: 'Create patient', comparison: 'Compare two sessions',
    language: 'Language', devices: 'Devices', startCalibration: 'Start calibration', activeDevice: 'Active device',
    handCalibration: 'Hand calibration', calOpen: 'Open', calFist: 'Fist', calCustom: 'own', calDefault: 'default', calReset: 'Reset calibration',
    resetDemo: 'Reset demo', capture: 'Capture',
    wearableDemoRow: 'Wearable demo — Textile knee & hip sensors', wearableDemoTitle: 'Wearable demo · Squat', seeTextile: 'See it with a real textile sensor',
    squatIntro: 'Textile capacitive sensors on the knee and hip, recorded during squats; the camera angle is the reference.',
    legSleeve: 'Textile leg sleeve · 2 sensors · recorded', standUpright: 'Stand upright', deepSquat: 'Deep squat',
    kneeSensor: 'Knee sensor', hipSensor: 'Hip sensor', knee: 'Knee', hip: 'Hip',
    sensorCalibrated: 'Sensor (calibrated)', cameraMp: 'Camera (MediaPipe)', referenceMarkers: 'Reference (markers)',
    play: 'Play', pause: 'Pause', saveSession: 'Save session', retrySquat: 'Retry deep squat', startOver: 'Start over', squatSession: 'Squat · textile sensors',
    newSession: 'New session', noSessionsYet: 'No sessions yet', patient: 'Patient', whatToMeasure: 'What to measure', addPatientFirst: 'Add a patient first',
    nsHandL: 'Hand L · guided 5 poses', nsHandR: 'Hand R · guided 5 poses', nsSquat: 'Squat · textile leg sleeve',
    type: 'Type', freeMovement: 'Free movement', bodyPart: 'Body part', movementName: 'Movement name (optional)', movementHint: 'e.g. Reach to shelf',
    stop: 'Stop', mark: 'Mark', save: 'Save', discard: 'Discard', summary: 'Summary', duration: 'Duration', marks: 'Marks', rangeOfMotion: 'Range of motion',
    freeHint: 'Let the patient move freely. Start records every finger angle; Mark adds a moment to the timeline.', auto: 'Auto' },
  TR: { home: 'Ana sayfa', track: 'Takip', patients: 'Hastalar', sessions: 'Seanslar', settings: 'Ayarlar', back: 'Geri',
    tracking: 'Takip ediliyor', notInView: 'Görüş dışında', exercises: 'Egzersizler', guidedCalibration: 'Rehberli kalibrasyon',
    cameraAccess: 'Kamera erişimi', allowCamera: 'Kameraya izin ver', underDevelopment: 'Geliştirme aşamasında',
    prepare: 'Kalibrasyona hazırlan', start: 'Başla', retryOnly: 'Yalnızca %s tekrar', inspect: 'Ölçümü incele',
    results: 'Sonuçlar', changePatient: 'Hastayı değiştir', saveCalibration: 'Kalibrasyonu kaydet', saveForWhichPatient: 'Hangi hasta için kaydedilsin?',
    savedSession: 'Kaydedilen seans', addPatient: '+ Hasta', createPatient: 'Hasta oluştur', comparison: 'İki seansı karşılaştır',
    language: 'Dil', devices: 'Cihazlar', startCalibration: 'Kalibrasyonu başlat', activeDevice: 'Etkin cihaz',
    handCalibration: 'El kalibrasyonu', calOpen: 'Açık', calFist: 'Yumruk', calCustom: 'kişisel', calDefault: 'varsayılan', calReset: 'Kalibrasyonu sıfırla',
    resetDemo: 'Demoyu sıfırla', capture: 'Yakala',
    wearableDemoRow: 'Giyilebilir demo — Tekstil diz ve kalça sensörleri', wearableDemoTitle: 'Giyilebilir demo · Çömelme', seeTextile: 'Gerçek bir tekstil sensörle gör',
    squatIntro: 'Diz ve kalçadaki tekstil kapasitif sensörler, çömelme sırasında kaydedildi; referans kamera açısıdır.',
    legSleeve: 'Tekstil bacak kılıfı · 2 sensör · kayıt', standUpright: 'Dik dur', deepSquat: 'Derin çömelme',
    kneeSensor: 'Diz sensörü', hipSensor: 'Kalça sensörü', knee: 'Diz', hip: 'Kalça',
    sensorCalibrated: 'Sensör (kalibre)', cameraMp: 'Kamera (MediaPipe)', referenceMarkers: 'Referans (işaretçiler)',
    play: 'Oynat', pause: 'Duraklat', saveSession: 'Seansı kaydet', retrySquat: 'Derin çömelmeyi tekrarla', startOver: 'Baştan başla', squatSession: 'Çömelme · tekstil sensörler',
    newSession: 'Yeni seans', noSessionsYet: 'Henüz seans yok', patient: 'Hasta', whatToMeasure: 'Ne ölçülecek', addPatientFirst: 'Önce bir hasta ekleyin',
    nsHandL: 'Sol el · rehberli 5 poz', nsHandR: 'Sağ el · rehberli 5 poz', nsSquat: 'Çömelme · tekstil bacak kılıfı',
    type: 'Tür', freeMovement: 'Serbest hareket', bodyPart: 'Vücut bölgesi', movementName: 'Hareket adı (isteğe bağlı)', movementHint: 'örn. Rafa uzanma',
    stop: 'Durdur', mark: 'İşaretle', save: 'Kaydet', discard: 'Vazgeç', summary: 'Özet', duration: 'Süre', marks: 'İşaretler', rangeOfMotion: 'Hareket açıklığı',
    freeHint: 'Hasta serbestçe hareket etsin. Başla tüm parmak açılarını kaydeder; İşaretle zaman çizelgesine bir an ekler.', auto: 'Otomatik' },
};
const s = () => STR[store.lang] || STR.EN;
const FLABEL = { thumb: 'thumb', index: 'index', middle: 'middle', ring: 'ring', pinky: 'little' };   // glove channel names
const cap1 = (x) => x.charAt(0).toUpperCase() + x.slice(1);
const esc = (x) => String(x ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const NUM = ['zero', 'one', 'two', 'three', 'four', 'five'];
const fmtClock = (ms) => { const t = Math.max(0, Math.round(ms / 1000)); return `${Math.floor(t / 60)}:${String(t % 60).padStart(2, '0')}`; };
const MON = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
const fmtDate = (ms) => { const d = new Date(ms); return `${String(d.getDate()).padStart(2, '0')} ${MON[d.getMonth()]} ${d.getFullYear()}, ${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`; };
const f0 = (v) => (v === undefined || v === null || Number.isNaN(v) ? '—' : `${Math.round(v)}°`);

// ---------------------------------------------------------------- protocol (calib/PoseProtocol.kt, hand)
const ANY = [0, 140];
const STEPS = [
  // Open/reopen: a flat hand reads slightly negative (hyperextension) and an index can sit near 29°;
  // an open hand cannot be "too open", and the fist still starts at 55°.
  { id: 'open', name: 'Open hand', cue: 'Spread all five fingers', t: { thumb: [-25, 40], index: [-25, 35], middle: [-25, 35], ring: [-25, 35], pinky: [-25, 35] } },
  { id: 'fist', name: 'Fist', cue: 'Close the hand, keep wrist still', t: { thumb: [15, 90], index: [55, 130], middle: [55, 130], ring: [55, 130], pinky: [55, 130] } },
  { id: 'half', name: 'Half bend', cue: 'Bend fingers to about 50%', t: { thumb: [0, 60], index: [22, 60], middle: [22, 60], ring: [22, 60], pinky: [22, 60] } },
  { id: 'pinch', name: 'Pinch', cue: 'Touch thumb and index', t: { thumb: [10, 70], index: [18, 75], middle: ANY, ring: ANY, pinky: ANY } },
  { id: 'reopen', name: 'Final open-hand hold', cue: 'Open the hand again and hold still', t: { thumb: [-25, 40], index: [-25, 35], middle: [-25, 35], ring: [-25, 35], pinky: [-25, 35] } },
];
// a target whose lower bound is 0 means "straight or more" — readings clamp at -10° (HandCalibration.CLAMP_MIN)
const inTarget = (v, [lo, hi]) => (lo === 0 || v >= lo) && v <= hi;

let CLIPS = null;

// ---------------------------------------------------------------- persistent store (localStorage)
const DAY = 86400000;
function seed() {
  const now = Date.now();
  const sample = (id, daysAgo, close, rom) => ({
    id, sample: true, patientId: 'P-07', kind: 'EXERCISE', title: 'Open–close test', bodyPart: 'HAND_R', device: 'Textile glove', side: 'RIGHT',
    startTime: now - daysAgo * DAY, durationMs: 94000, reps: 5, repsTarget: 5, avgCloseS: close, rom,
    events: [{ tMs: 0, type: 'START', text: 'Open–close test started (5 reps)' }, { tMs: 90000, type: 'DONE', text: `5 of 5 reps · avg close ${close.toFixed(1)} s` }],
  });
  return {
    v: 1, lang: 'EN', lastPatient: 'P-07', device: { paired: false, side: 'RIGHT' }, cal: { open: null, fist: null },
    patients: [
      { id: 'P-07', initials: 'AK', created: now - 40 * DAY },
      { id: 'P-12', initials: null, created: now - 30 * DAY },
      { id: 'P-18', initials: 'MT', created: now - 20 * DAY },
    ],
    sessions: [
      sample('s-p07-a', 14, 2.1, { thumb: [-4, 38], index: [-2, 74], middle: [0, 77], ring: [1, 72], pinky: [2, 66] }),
      sample('s-p07-b', 2, 1.8, { thumb: [-5, 44], index: [-3, 82], middle: [-1, 84], ring: [0, 80], pinky: [1, 75] }),
    ],
  };
}
let store = load();
function load() { try { const x = JSON.parse(localStorage.getItem(KEY)); if (x && x.v === 1) return x; } catch (e) { /* private mode */ } return seed(); }
function save() { try { localStorage.setItem(KEY, JSON.stringify(store)); } catch (e) { /* ignore */ } }
export function resetDemo() { try { localStorage.removeItem(KEY); } catch (e) { /* ignore */ } store = seed(); session.cameraGranted = false; G = null; nav.reset('home'); toast('Demo reset'); }
const userCal = () => Cal.effective(store.cal.open, store.cal.fist);
const sideName = (side) => (side === 'LEFT' ? 'Left hand' : 'Right hand');
const partName = (side) => (side === 'LEFT' ? (store.lang === 'TR' ? 'Sol el' : 'Hand L') : (store.lang === 'TR' ? 'Sağ el' : 'Hand R'));
const legName = () => (store.lang === 'TR' ? 'Sağ bacak' : 'Leg R');   // the squat participant's right side faces the camera

// in-memory (per page load)
const session = { cameraGranted: false };
let G = null;   // guided calibration in progress

// ---------------------------------------------------------------- navigation
const TABS = ['home', 'track', 'patients', 'sessions', 'settings'];
const ICONS = {
  home: 'M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z',
  track: 'M12 2a10 10 0 100 20 10 10 0 000-20zm-3.5 7a1.5 1.5 0 110 3 1.5 1.5 0 010-3zm7 0a1.5 1.5 0 110 3 1.5 1.5 0 010-3zM12 17.5c-2.3 0-4.3-1.4-5.1-3.5h10.2c-.8 2.1-2.8 3.5-5.1 3.5z',
  patients: 'M12 12c2.2 0 4-1.8 4-4s-1.8-4-4-4-4 1.8-4 4 1.8 4 4 4zm0 2c-2.7 0-8 1.3-8 4v2h16v-2c0-2.7-5.3-4-8-4z',
  sessions: 'M3 13h2v-2H3v2zm0 4h2v-2H3v2zm0-8h2V7H3v2zm4 4h14v-2H7v2zm0 4h14v-2H7v2zM7 7v2h14V7H7z',
  settings: 'M19.4 13a7.5 7.5 0 000-2l2.1-1.6-2-3.5-2.5 1a7.6 7.6 0 00-1.7-1L15 3h-4l-.4 2.9c-.6.3-1.2.6-1.7 1l-2.5-1-2 3.5L6.6 11a7.5 7.5 0 000 2l-2.1 1.6 2 3.5 2.5-1c.5.4 1.1.7 1.7 1L11 21h4l.4-2.9c.6-.3 1.2-.6 1.7-1l2.5 1 2-3.5-2.2-1.6zM12 15.5a3.5 3.5 0 110-7 3.5 3.5 0 010 7z',
};
export const nav = {
  stack: [{ name: 'home', p: {} }],
  get top() { return this.stack[this.stack.length - 1]; },
  go(name, p = {}) { this.stack.push({ name, p }); render(); },
  replace(name, p = {}) { this.stack[this.stack.length - 1] = { name, p }; render(); },
  back() { if (this.stack.length > 1) this.stack.pop(); render(); },
  popTo(name) { while (this.stack.length > 1 && this.top.name !== name) this.stack.pop(); render(); },
  tab(name) { this.stack = name === 'home' ? [{ name: 'home', p: {} }] : [{ name: 'home', p: {} }, { name, p: {} }]; render(); },
  reset(name) { this.stack = [{ name, p: {} }]; render(); },
};

const root = document.getElementById('app');
let mounted = null;
export const ui = { get screen() { return nav.top.name; }, root };

function render() {
  if (mounted && mounted.unmount) mounted.unmount();
  const { name, p } = nav.top;
  const scr = SCREENS[name] || SCREENS.home;
  const tabbed = TABS.includes(name);
  root.innerHTML = `<div class="content" data-screen="${name}">${scr.html(p)}</div>` + (tabbed ? navbar(name) : '');
  root.querySelector('.content').scrollTop = 0;
  mounted = scr;
  if (scr.mount) scr.mount(root.querySelector('.content'), p);
  document.dispatchEvent(new CustomEvent('ht-screen', { detail: name }));
}
function navbar(cur) {
  return `<nav class="navbar">${TABS.map((t) => `<button data-act="tab" data-v="${t}" class="${t === cur ? 'sel' : ''}"><span class="ico"><svg viewBox="0 0 24 24"><path d="${ICONS[t]}"/></svg></span>${s()[t]}</button>`).join('')}</nav>`;
}

// ---------------------------------------------------------------- components
const brand = () => `<div class="brand"><b>///</b>High Three</div>`;
const tabHeader = (title) => `<div class="tabheader">${brand()}<h2 class="title">${esc(title)}</h2></div>`;
const backBar = (title, trail = '') => `<div class="backbar"><div class="row"><button class="back" data-act="back">‹ ${s().back}</button>${trail ? `<span class="trail">${trail}</span>` : ''}</div>${title ? `<h2>${esc(title)}</h2>` : ''}</div>`;
const card = (inner, act = '', extra = '') => `<div class="card${act ? ' click' : ''}" ${act}${extra}>${inner}</div>`;
const eyebrow = (t) => `<div class="eyebrow">${esc(t)}</div>`;
const btn = (label, act, kind = 'primary', extra = '') => `<button class="btn ${kind}" data-act="${act}" ${extra}>${esc(label)}</button>`;
const shortcut = (title, sub, act, extra = '') => `<div class="shortcut" data-act="${act}" ${extra}><div class="grow"><div class="t-md">${esc(title)}</div>${sub ? `<div class="b-md">${esc(sub)}</div>` : ''}</div><div class="chev">›</div></div>`;
const chips = (opts, sel, act) => `<div class="chips">${opts.map(([v, l]) => `<button class="chip${v === sel ? ' sel' : ''}" data-act="${act}" data-v="${v}"><span class="radio"></span>${esc(l)}</button>`).join('')}</div>`;
const radioList = (opts, sel, act) => `<div class="radiolist">${opts.map(([v, l, sub]) => `<div class="opt${v === sel ? ' sel' : ''}" data-act="${act}" data-v="${esc(v)}"><span class="radio"></span><div><div class="b-lg">${esc(l)}</div>${sub ? `<div class="b-md">${esc(sub)}</div>` : ''}</div></div>`).join('')}</div>`;
const stepsBar = (cur, total) => `<div class="steps">${Array.from({ length: total }, (_, i) => `<i class="${i < cur ? 'on' : ''}"></i>`).join('')}</div>`;
const dot = (cls) => `<span class="dot ${cls}"></span>`;
function romBar(v, min, max, lo = 0, hi = 120, cls = '') {
  const fr = (x) => Math.max(0, Math.min(1, (x - lo) / Math.max(1, hi - lo))) * 100;
  return `<div class="rombar ${cls}">${min !== undefined && min !== null ? `<div class="fill" style="left:${fr(min)}%;width:${Math.max(1, fr(max) - fr(min))}%"></div>` : ''}${v !== undefined && v !== null ? `<div class="tick" style="left:calc(${fr(v)}% - 2px)"></div>` : ''}</div>`;
}
let toastTimer = null;
export function toast(msg) {
  const scr = document.querySelector('.screen'); if (!scr) return;
  scr.querySelector('.toast')?.remove();
  const t = document.createElement('div'); t.className = 'toast'; t.textContent = msg; scr.appendChild(t);
  clearTimeout(toastTimer); toastTimer = setTimeout(() => t.remove(), 1800);
}
function ringSvg(prog, lbl, sub = '') {
  const C = 2 * Math.PI * 33;
  return `<svg viewBox="0 0 76 76"><circle cx="38" cy="38" r="33" fill="none" stroke="rgba(255,255,255,.27)" stroke-width="7"/><circle cx="38" cy="38" r="33" fill="none" stroke="#FF5A1F" stroke-width="7" stroke-linecap="round" stroke-dasharray="${C}" stroke-dashoffset="${C * (1 - prog)}"/></svg><div class="lbl">${lbl}${sub ? `<small>${sub}</small>` : ''}</div>`;
}
const GREYS = { thumb: '#9a9a9a', index: '#5e5e5e', middle: '#b5b5b5', ring: '#7a7a7a', pinky: '#cfcfcf' };
/** opt.colors / opt.labels: per-series colour + legend label (default: glove finger greys, accent on highlight). */
function chartSvg(tr, highlight, marks = [], h = 200, opt = {}) {
  const colOf = (ch) => opt.colors?.[ch] || (ch === highlight ? '#FF5A1F' : GREYS[ch]);
  const lblOf = (ch) => opt.labels?.[ch] || cap1(FLABEL[ch]);
  const W = 340, H = h, L = 30, R = 8, T = 10, B = 22;
  const all = Object.values(tr.series).flat().filter(Number.isFinite);
  let lo = Math.min(...all, 0), hi = Math.max(...all, 10);
  lo = Math.floor(lo / 10) * 10; hi = Math.ceil(hi / 10) * 10;
  const t0 = tr.t[0], t1 = tr.t[tr.t.length - 1] || 1;
  const X = (t) => L + (t - t0) / Math.max(1e-6, t1 - t0) * (W - L - R), Y = (v) => T + (1 - (v - lo) / Math.max(1, hi - lo)) * (H - T - B);
  let g = '';
  for (let v = lo; v <= hi; v += (hi - lo > 60 ? 20 : 10)) g += `<line x1="${L}" x2="${W - R}" y1="${Y(v)}" y2="${Y(v)}" stroke="#E9E9E9"/><text x="${L - 4}" y="${Y(v) + 3}" font-size="9" text-anchor="end" fill="#5E5E5E">${v}°</text>`;
  for (let k = 0; k <= 3; k++) { const t = t0 + (t1 - t0) * k / 3; g += `<text x="${X(t)}" y="${H - 6}" font-size="9" text-anchor="middle" fill="#5E5E5E">${((t - t0) / 1000).toFixed(1)} s</text>`; }
  const order = Object.keys(tr.series).sort((a, b) => (a === highlight) - (b === highlight));
  for (const ch of order) {
    const pts = tr.series[ch].map((v, i) => (Number.isFinite(v) ? `${X(tr.t[i]).toFixed(1)},${Y(v).toFixed(1)}` : null)).filter(Boolean).join(' ');
    g += `<polyline fill="none" stroke="${colOf(ch)}" stroke-width="${ch === highlight ? 2.6 : (opt.colors ? 2 : 1.4)}" points="${pts}"/>`;
  }
  for (const m of marks) g += `<line x1="${X(m.t)}" x2="${X(m.t)}" y1="${T}" y2="${H - B}" stroke="${m.color || '#1A1A1A'}" stroke-dasharray="3 3"/><text x="${Math.min(W - R - 2, X(m.t) + 3)}" y="${T + 9}" font-size="10" font-weight="600" fill="${m.color || '#1A1A1A'}" text-anchor="${X(m.t) > W - 60 ? 'end' : 'start'}">${esc(m.label)}</text>`;
  const legend = `<div class="legend">${Object.keys(tr.series).map((ch) => `<span style="--c:${colOf(ch)}">${esc(lblOf(ch))}</span>`).join('')}</div>`;
  return `<svg class="chart" viewBox="0 0 ${W} ${H}" role="img" aria-label="angle trace">${g}</svg>${legend}`;
}

// ---------------------------------------------------------------- guided calibration logic
function startGuided() {
  const side = store.device.paired ? store.device.side : (G?.side || 'RIGHT');
  G = {
    startWall: Date.now(), patientId: store.lastPatient, side, device: store.device.paired ? 'Textile glove' : 'Camera only',
    stepIdx: 0, retry: null, cal: Cal.effective(null, null), userOpen: null, userFist: null, calReport: null,
    captured: {}, failed: {}, retried: new Set(), rom: {}, events: [], warning: null, log: [], msg: null, done: false,
  };
  ev('START', `Calibration started (${partName(side)}, ${G.device})`);
}
function ev(type, text, ch = null) { G.events.push({ tMs: Date.now() - G.startWall, type, text, ch }); }
function stepClip(step, retry) {
  const st = CLIPS.steps.find((x) => x.id === step.id);
  if (retry && CLIPS.retry[step.id]) return CLIPS.retry[step.id];
  return st;
}
/** Judge one hold: per-finger mean (in target?) and range (moved?), with the calibration as it is at this step. */
function evaluateHold(step, rows, retryCh) {
  const vals = rows.filter(Boolean).map((r) => channelsOf(Cal.apply(r.rawValues, G.cal)));
  const judged = retryCh ? [retryCh] : FINGERS;
  const per = {};
  for (const ch of FINGERS) {
    const x = vals.map((v) => v[ch]).filter(Number.isFinite);
    const mean = x.reduce((a, b) => a + b, 0) / Math.max(1, x.length);
    const range = x.length ? Math.max(...x) - Math.min(...x) : NaN;
    const thr = CLIPS.stabilityDeg[ch] ?? CLIPS.stabilityDeg.default;
    per[ch] = { mean, range, thr, inRange: inTarget(mean, step.t[ch]), stable: range <= thr, n: x.length };
    if (x.length) { const r = G.rom[ch] || (G.rom[ch] = [Infinity, -Infinity]); r[0] = Math.min(r[0], ...x); r[1] = Math.max(r[1], ...x); }
  }
  const bad = judged.filter((ch) => !(per[ch].inRange && per[ch].stable) || per[ch].n === 0);
  return { per, bad, judged, vals, rows: rows.filter(Boolean) };
}
function applyHold(res) {
  const step = STEPS[G.stepIdx];
  const retryCh = G.retry;
  G.log.push({ step: step.id, retry: retryCh, per: res.per, bad: res.bad });
  if (res.bad.length === 0) {
    const m = G.captured[step.id] || (G.captured[step.id] = {});
    for (const ch of res.judged) m[ch] = res.per[ch].mean;
    if (!retryCh && step.id === 'open') { G.userOpen = Cal.captureMedian(res.rows.map((r) => r.rawValues)); G.cal = Cal.effective(G.userOpen, null); }
    if (!retryCh && step.id === 'fist') {
      G.userFist = Cal.captureMedian(res.rows.map((r) => r.rawValues)); G.cal = Cal.effective(G.userOpen, G.userFist);
      G.calReport = Cal.validate(G.userOpen, G.userFist);
    }
    if (retryCh) { G.retried.add(retryCh); G.failed[step.id]?.delete(retryCh); ev('RETRY_PASSED', `${cap1(FLABEL[retryCh])} retry passed (pose ${G.stepIdx + 1})`, retryCh); }
    else ev('CAPTURED', `Pose ${G.stepIdx + 1} captured: ${step.name}`);
    G.retry = null; G.warning = null;
    if (G.stepIdx + 1 < STEPS.length) { G.stepIdx++; return 'next'; }
    ev('DONE', 'All poses done'); G.done = true; G.durationMs = Date.now() - G.startWall; return 'done';
  }
  if (res.bad.length === 1) {
    const ch = res.bad[0];
    const reason = !res.per[ch].stable ? 'moved during the hold' : 'was outside the target range';
    const m = G.captured[step.id] || (G.captured[step.id] = {});
    if (!retryCh) for (const k of res.judged) if (k !== ch) m[k] = res.per[k].mean;
    (G.failed[step.id] || (G.failed[step.id] = new Set())).add(ch);
    const t = res.rows.map((r) => r.t);
    const series = {}; for (const k of FINGERS) series[k] = res.vals.map((v) => v[k]);
    const x = series[ch]; const third = Math.max(1, Math.floor(x.length / 3));
    const ref = [...x.slice(0, third)].sort((a, b) => a - b)[Math.floor(third / 2)];
    let mi = 0; x.forEach((v, i) => { if (Math.abs(v - ref) > Math.abs(x[mi] - ref)) mi = i; });
    const kept = Object.keys(m).filter((k) => k !== ch);
    G.warning = { stepIdx: G.stepIdx, ch, reason, kept, atMs: Date.now() - G.startWall, trace: { t, series }, movedAt: t[mi], range: res.per[ch].range, thr: res.per[ch].thr, target: step.t[ch] };
    ev('WARNING', `Check your ${FLABEL[ch]} — ${reason} (pose ${G.stepIdx + 1})`, ch);
    return 'warning';
  }
  G.msg = `Pose not captured: ${res.bad.map((c) => FLABEL[c]).join(', ')} not steady or outside the target. Capture again.`;
  return 'again';
}
function guidedResult() {
  const chs = FINGERS.map((ch) => {
    const caps = {}; for (const st of STEPS) if (G.captured[st.id]?.[ch] !== undefined) caps[st.id] = G.captured[st.id][ch];
    const anyFailed = Object.values(G.failed).some((set) => set.has(ch));
    const r = G.rom[ch];
    return { ch, label: FLABEL[ch], passed: !anyFailed && Object.keys(caps).length === STEPS.length, values: caps, romMin: r?.[0], romMax: r?.[1], retried: G.retried.has(ch) };
  });
  return { chs, passed: chs.filter((c) => c.passed).length, total: chs.length };
}
function saveGuided() {
  const r = guidedResult();
  const pid = G.patientId || store.lastPatient;
  ev('SAVED', `Saved for ${pid}`);
  const ss = {
    id: `s-${Date.now()}`, patientId: pid, kind: 'CALIBRATION', bodyPart: G.side === 'LEFT' ? 'HAND_L' : 'HAND_R', device: G.device, side: G.side,
    startTime: G.startWall, durationMs: G.durationMs || (Date.now() - G.startWall), passed: r.passed, total: r.total,
    captures: r.chs, events: G.events.map(({ tMs, type, text }) => ({ tMs, type, text })),
    warningTrace: G.lastWarning ? { ch: G.lastWarning.ch, movedAt: G.lastWarning.movedAt, trace: G.lastWarning.trace } : null,
  };
  store.sessions.push(ss);
  store.cal = { open: G.userOpen, fist: G.userFist };
  store.lastPatient = pid;
  save();
  return ss;
}

// ---------------------------------------------------------------- screens
const placementSvg = `<svg viewBox="0 0 300 120" class="glove" style="max-width:280px" aria-label="phone placement"><rect x="0" y="100" width="300" height="6" rx="3" fill="#CFCFCF"/><rect x="28" y="22" width="44" height="78" rx="7" fill="#1A1A1A"/><rect x="32" y="28" width="36" height="62" rx="3" fill="#5E5E5E"/><path d="M50 100 L40 112 M50 100 L60 112" stroke="#1A1A1A" stroke-width="4"/><path d="M78 60 L200 30 M78 60 L200 92" stroke="#FF5A1F" stroke-width="2" stroke-dasharray="5 4"/><text x="128" y="66" font-size="12" fill="#5E5E5E">~40 cm</text><g transform="translate(220 22)" fill="none" stroke="#1A1A1A" stroke-width="5" stroke-linecap="round"><path d="M20 78 L20 40"/><path d="M8 72 L2 42"/><path d="M20 40 L18 6"/><path d="M28 40 L30 2"/><path d="M36 42 L40 8"/><path d="M42 48 L50 20"/><path d="M8 72 Q20 84 34 74 L42 48"/></g></svg>`;
const gloveSvg = (side = 'RIGHT') => `<svg viewBox="0 0 120 140" class="glove" aria-label="textile glove"><g transform="${side === 'LEFT' ? 'translate(120 0) scale(-1 1)' : ''}"><path d="M30 130 L30 70 L18 52 Q12 42 20 38 Q28 36 34 46 L40 56 L40 20 Q40 10 48 10 Q56 10 56 20 L56 52 L58 12 Q58 2 66 2 Q74 2 74 12 L74 52 L78 18 Q78 8 86 8 Q94 8 94 18 L90 56 L96 32 Q98 24 105 26 Q112 28 110 36 L102 78 Q100 100 90 112 L90 130 Z" fill="#F3F3F3" stroke="#1A1A1A" stroke-width="3"/>${[[48, 22, 48, 48], [66, 14, 66, 48], [86, 20, 84, 50], [104, 36, 98, 62], [26, 46, 36, 62]].map(([a, b, c, d]) => `<line x1="${a}" y1="${b}" x2="${c}" y2="${d}" stroke="#FF5A1F" stroke-width="4" stroke-linecap="round"/>`).join('')}<rect x="44" y="96" width="34" height="18" rx="4" fill="#1A1A1A"/></g></svg>`;

const SCREENS = {};

SCREENS.home = {
  html() {
    const d = store.device;
    const last = store.sessions.filter((x) => x.kind === 'CALIBRATION').sort((a, b) => b.startTime - a.startTime)[0];
    return tabHeader(s().home) + `<div class="col">
      ${card(`${eyebrow(s().activeDevice)}
        ${d.paired ? `<div class="h-md mt4" data-test="home-device">Textile glove</div>
          <div class="statusrow mt8">${dot('ok')}<span class="t-md">Connected · ${sideName(d.side)} · 5 sensors online</span></div>
          <div class="b-md mt4">Battery 82% · camera tracking ready</div>`
        : `<div class="h-md mt4" data-test="home-device">No device paired</div>
          <div class="b-md mt4">Pair the textile glove to calibrate its five finger sensors. Camera-only tracking works without it.</div>
          <div class="mt12">${btn('Set up device', 'go', 'secondary', 'data-v="devices"')}</div>`}`, 'data-act="go" data-v="devices"')}
      ${card(`${eyebrow('Calibration')}
        <div class="h-lg mt4">${d.paired ? `${partName(d.side)} · glove + camera` : `${partName('RIGHT')} · camera only`}</div>
        <div class="b-md mt4">${last ? `Last: ${esc(last.patientId)} · ${last.passed}/${last.total} passed · ${fmtDate(last.startTime)}` : 'Five poses, about one minute. Only a finger that moves is repeated.'}</div>
        <div class="mt12">${btn(s().startCalibration, 'startCal')}</div>`)}
      ${card(shortcut(s().devices, d.paired ? 'Textile glove connected' : 'Textile glove · not paired', 'go', 'data-v="devices"') +
        shortcut(s().sessions, 'Saved calibrations and recordings', 'tab', 'data-v="sessions"') +
        shortcut(s().patients, 'P-07 · P-12 · P-18 and added patients', 'tab', 'data-v="patients"') +
        shortcut(s().wearableDemoRow, s().legSleeve, 'go', 'data-v="squatIntro" data-test="squat-row"') +
        shortcut(s().exercises, s().underDevelopment, 'go', 'data-v="underdev"'))}
    </div>`;
  },
};

SCREENS.devices = {
  html() {
    const d = store.device;
    return backBar(s().devices) + `<div class="col">
      ${card(`${eyebrow('Wearables')}` +
        shortcut('Textile glove', d.paired ? `Connected · ${sideName(d.side)} · 5 flex sensors` : '5 textile flex sensors · not paired', 'go', 'data-v="glove" data-test="glove"') +
        shortcut('Textile leg sleeve', 'Capacitive knee & hip sensors · recorded squat', 'go', 'data-v="squatIntro" data-test="sleeve"') +
        shortcut('Insole', s().underDevelopment, 'go', 'data-v="underdev"'))}
      ${card(`${eyebrow('Camera')}<div class="t-md mt4">Phone camera</div><div class="b-md">Hand, arm and leg tracking with MediaPipe. In this demo the feed is a recorded video.</div>`)}
    </div>`;
  },
};

SCREENS.glove = {
  html() {
    const d = store.device;
    return backBar('Textile glove') + `<div class="col">
      ${card(`${gloveSvg(d.side)}<div class="h-lg mt12">Textile glove</div><div class="b-md mt4">Five knitted flex sensors (thumb, index, middle, ring, little) on the back of the fingers. Bluetooth LE.</div>
        <div class="statusrow mt12">${dot(d.paired ? 'ok' : '')}<span class="t-md">${d.paired ? `Connected · ${sideName(d.side)}` : 'Not paired'}</span></div>`)}
      ${d.paired ? btn('Calibrate now', 'startCal') + btn('Forget device', 'forget', 'secondary') : btn('Pair device', 'go', 'primary', 'data-v="pairSide"')}
    </div>`;
  },
};

SCREENS.pairSide = {
  html(p) {
    const side = p.side || null;
    return backBar('Pair device') + `<div class="col">
      ${card(`${eyebrow('Which hand will wear the glove?')}<div class="mt8">${chips([['LEFT', 'Left hand'], ['RIGHT', 'Right hand']], side, 'pickSide')}</div>
        <div class="b-md mt8">The glove is the same for both hands; the side sets the finger order and the calibration.</div>`)}
      ${card(`<div class="prepstep"><div class="num">1</div><div><div class="t-md">Switch the glove on</div><div class="b-md">Hold the button for 2 s until the light blinks orange.</div></div></div>`)}
      ${card(`<div class="prepstep"><div class="num">2</div><div><div class="t-md">Keep it close</div><div class="b-md">Keep the glove within 1 m of the phone while pairing.</div></div></div>`)}
      ${btn(side ? `Pair ${sideName(side).toLowerCase()} glove` : 'Choose a hand first', 'pair', 'primary', side ? '' : 'disabled')}
    </div>`;
  },
};

SCREENS.pairing = {
  html(p) {
    return backBar('Pairing') + `<div class="col">
      ${card(`<div style="display:flex;flex-direction:column;align-items:center;gap:16px;padding:16px 0">
        <div class="spinner"></div><div class="h-lg" id="pairMsg">Searching for the glove…</div>
        <div class="b-md">Textile glove · ${sideName(p.side)}</div></div>`)}
      ${card(`${eyebrow('Sensors')}<div id="pairSensors" class="mt8">${FINGERS.map((f) => `<div class="resrow"><span class="mk muted" data-s="${f}">○</span><span class="grow">${cap1(FLABEL[f])}</span></div>`).join('')}</div>`)}
    </div>`;
  },
  mount(el, p) {
    const msgs = ['Searching for the glove…', 'Connecting…', 'Checking sensors…'];
    let k = 0; const T = AUTOTEST ? 150 : 700;
    this.timer = setInterval(() => {
      k++;
      if (k < 3) { el.querySelector('#pairMsg').textContent = msgs[k]; return; }
      const f = FINGERS[k - 3];
      if (f) { const m = el.querySelector(`[data-s="${f}"]`); m.textContent = '✓'; m.className = 'mk ok'; return; }
      clearInterval(this.timer);
      store.device = { paired: true, side: p.side, pairedAt: Date.now() }; save();
      nav.replace('paired', {});
    }, T);
  },
  unmount() { clearInterval(this.timer); },
};

SCREENS.paired = {
  html() {
    const d = store.device;
    return backBar('Device connected') + `<div class="col">
      ${card(`<div class="okicon">✓</div><div class="h-md mt12" data-test="connected">Device connected</div>
        <div class="b-lg mt4">Textile glove · ${sideName(d.side)}</div>
        <div class="statusrow mt8">${dot('ok')}<span class="t-md">5 sensors online</span></div>
        <div class="mt8">${FINGERS.map((f) => `<div class="resrow"><span class="mk ok">✓</span><span class="grow">${cap1(FLABEL[f])}</span><span class="b-md">online</span></div>`).join('')}</div>`)}
      ${card(`${eyebrow('Next')}<div class="b-lg mt4">Calibrate the glove so its readings match the finger angles: five poses, about a minute.</div>`)}
      ${btn('Calibrate now', 'startCal')}
      ${btn('Later', 'later', 'secondary')}
    </div>`;
  },
};

SCREENS.prepare = {
  html() {
    const side = G?.side || (store.device.paired ? store.device.side : 'RIGHT');
    const pid = store.lastPatient;
    return backBar(s().prepare) + `<div class="col">
      ${card(`${eyebrow('Patient')}<div style="display:flex;align-items:center"><div class="h-lg" style="flex:1" data-test="prep-patient">${esc(pid || 'No patient selected')}</div><span class="acc t-md">${s().changePatient} ›</span></div>
        <div class="b-md">You can also choose the patient when saving.</div>`, 'data-act="go" data-v="picker" data-purpose="prepare"')}
      ${card(`${eyebrow('Glove side')}<div class="mt8">${chips([['LEFT', 'Left hand'], ['RIGHT', 'Right hand']], side, 'prepSide')}</div>
        <div class="b-md mt8">${store.device.paired ? `Textile glove paired for the ${sideName(store.device.side).toLowerCase()}.` : 'No glove paired: camera-only calibration.'}</div>`)}
      ${card(`<div class="prepstep"><div class="num">1</div><div><div class="t-md">Wear</div><div class="b-md">Put the glove on the ${sideName(side).toLowerCase()}, sensors on the back of the fingers.</div></div></div>`)}
      ${card(`<div class="prepstep"><div class="num">2</div><div><div class="t-md">Position phone</div><div class="b-md">Stand ~40 cm away; wrist and all five fingertips in view.</div></div></div><div class="mt12">${placementSvg}</div>`)}
      ${card(`<div class="prepstep"><div class="num">3</div><div><div class="t-md">Follow five poses</div><div class="b-md">Hold each pose still for 1.5 s; a moved finger is redone alone.</div></div></div>`)}
      ${card(`${eyebrow('Poses')}${STEPS.map((st, i) => `<div class="b-lg mt4">${i + 1}&nbsp;&nbsp;${esc(st.name)}</div>`).join('')}`)}
      ${btn(s().start, 'prepStart')}
    </div>`;
  },
};

SCREENS.camera = {
  html() {
    return backBar(s().cameraAccess) + `<div class="col" style="padding:4px 20px">
      ${card(`${eyebrow('Before tracking')}<div class="h-lg mt8">Keep your ${sideName(G?.side || 'RIGHT').toLowerCase()} in view</div>
        <div class="b-md mt8">Frames stay on the phone; nothing is stored or uploaded.</div>`)}
      ${card(`${eyebrow('In this browser demo')}<div class="b-lg mt4">No webcam: the feed is a <b>pre-recorded video</b>${G?.side === 'LEFT' ? ', mirrored for the left hand' : ''}.</div>`)}
      ${btn(s().allowCamera, 'allowCam')}
    </div>`;
  },
};

function fingerChips(step, chans, retryCh, judgedState) {
  const list = retryCh ? [retryCh] : FINGERS;
  return `<div class="fingers">${list.map((ch) => {
    const v = chans?.[ch]; const ok = v !== undefined && inTarget(v, step.t[ch]);
    const tg = step.t[ch]; const st = judgedState?.[ch];
    return `<div class="finger ${st === 'bad' ? 'bad' : ok ? 'ok' : ''}" data-f="${ch}"><div class="n">${cap1(FLABEL[ch])}</div><div class="v">${f0(v)}</div><div class="r">${tg === ANY ? 'any' : `${tg[0] === 0 ? '≤' : `${tg[0]}–`}${tg[1]}`}</div></div>`;
  }).join('')}</div>`;
}

SCREENS.pose = {
  html() {
    const step = STEPS[G.stepIdx]; const retry = G.retry;
    const kept = retry ? Object.keys(G.captured[step.id] || {}).filter((k) => k !== retry).length : 0;
    return backBar('', `${G.stepIdx + 1} / ${STEPS.length}`) + `<div style="padding:0 16px">
        <div class="h-md" data-test="pose-title">${retry ? s().retryOnly.replace('%s', FLABEL[retry]) : esc(step.name)}</div>
        <div class="mt8">${stepsBar(G.stepIdx + 1, STEPS.length)}</div></div>
      <div class="cam mt12" id="cam"><div class="ring" id="ring">${ringSvg(0, '0%')}</div></div>
      <div class="col mt12">
        <div class="t-md" id="cue">${retry ? `${esc(step.cue)} and hold still — ${NUM[kept] || kept} readings kept.` : `${esc(step.cue)}. Tap Capture, then hold still for 1.5 s.`}</div>
        <div id="fchips">${fingerChips(step, null, retry)}</div>
        ${G.msg ? `<div class="b-md err" id="posemsg">${esc(G.msg)}</div>` : ''}
        ${btn(`${s().capture} · hold 1.5 s`, 'capture', 'primary', 'id="capBtn"')}
        <div class="b-md" id="elapsed">Elapsed ${fmtClock(Date.now() - G.startWall)} · clip: ${esc(stepClip(step, retry).clip)}.mp4</div>
      </div>`;
  },
  mount(el) {
    const step = STEPS[G.stepIdx]; const retry = G.retry;
    const clip = stepClip(step, retry);
    const chipsEl = el.querySelector('#fchips'); const ring = el.querySelector('#ring');
    let n = 0;
    this.feed = new Feed(el.querySelector('#cam'), clip.clip, {
      highlight: retry, mirror: G.side === 'LEFT',
      onFrame: (row) => {
        if (++n % 3 && !this.busy) return;
        chipsEl.innerHTML = fingerChips(step, channelsFor(row, G.cal), retry);
        const e = el.querySelector('#elapsed'); if (e) e.firstChild.textContent = `Elapsed ${fmtClock(Date.now() - G.startWall)} · clip: ${clip.clip}.mp4`;
      },
    });
    this.busy = false;
    this.capture = async () => {
      if (this.busy) return; this.busy = true;
      const b = el.querySelector('#capBtn'); b.disabled = true; b.textContent = 'Get ready…';
      el.querySelector('#posemsg')?.remove(); G.msg = null;
      const res = await this.feed.capture(clip.start, clip.end, CLIPS.leadSeconds, (ph, prog, left) => {
        if (ph === 'lead') { ring.innerHTML = ringSvg(0, `${Math.ceil(left) || 1}`, 'get ready'); b.textContent = 'Get ready…'; }
        else { ring.innerHTML = ringSvg(prog, `${Math.round(prog * 100)}%`, 'hold'); b.textContent = 'Hold still…'; }
      });
      if (!this.feed || !this.feed.alive) return;
      const r = evaluateHold(step, res.rows, retry);
      chipsEl.innerHTML = fingerChips(step, Object.fromEntries(FINGERS.map((c) => [c, r.per[c].mean])), retry, Object.fromEntries(r.judged.map((c) => [c, r.bad.includes(c) ? 'bad' : 'ok'])));
      const out = applyHold(r);
      document.dispatchEvent(new CustomEvent('ht-capture', { detail: { step: step.id, retry, out, per: r.per, bad: r.bad } }));
      if (out === 'next') { toast(`✓ ${retry ? `${cap1(FLABEL[retry])} retry passed` : `Pose ${G.stepIdx} captured`}`); setTimeout(() => nav.replace('pose'), AUTOTEST ? 250 : 700); }
      else if (out === 'done') { toast('✓ All poses captured'); setTimeout(() => nav.replace('results'), AUTOTEST ? 250 : 700); }
      else if (out === 'warning') { G.lastWarning = G.warning; nav.go('warning'); }
      else { this.busy = false; b.disabled = false; b.textContent = `${s().capture} · hold 1.5 s`; nav.replace('pose'); }
    };
  },
  unmount() { this.feed?.destroy(); this.feed = null; },
};

SCREENS.warning = {
  html() {
    const w = G.warning; const step = STEPS[w.stepIdx]; const ch = FLABEL[w.ch];
    return backBar('', `${w.stepIdx + 1} / ${STEPS.length}`) + `<div class="col" style="padding:4px 20px">
      <div class="warnicon">!</div>
      <div class="h-md" data-test="warn-title">Check your ${esc(ch)} finger</div>
      <div class="b-lg">${cap1(ch)} finger ${esc(w.reason)} — pose ${w.stepIdx + 1}, ${esc(step.name)}. The other ${NUM[w.kept.length] || w.kept.length} readings were kept.</div>
      ${card(`${eyebrow('Event')}<div class="t-md mt4">${fmtClock(w.atMs)}&nbsp;&nbsp;${cap1(ch)} reading moved ${Math.round(w.range)}° (limit ${w.thr}°)</div>
        <div class="b-md mt4">Kept: ${w.kept.map((k) => FLABEL[k]).join(', ') || '—'}</div>`)}
      ${btn(s().retryOnly.replace('%s', ch), 'retryOnly')}
      ${btn(s().inspect, 'go', 'secondary', 'data-v="warnDetail"')}
      ${btn(`Skip ${ch} for this pose (marked as failed)`, 'skipCh', 'text')}
    </div>`;
  },
};

SCREENS.warnDetail = {
  html() {
    const w = G.warning; const ch = FLABEL[w.ch]; const step = STEPS[w.stepIdx];
    return backBar(`${cap1(ch)} reading`) + `<div class="col">
      ${card(`${eyebrow(`Angle trace over the 1.5 s hold · moved at ${((w.movedAt - w.trace.t[0]) / 1000).toFixed(1)} s`)}<div class="mt8" data-test="trace">${chartSvg(w.trace, w.ch, [{ t: w.movedAt, label: 'moved' }])}</div>`)}
      ${card(`${eyebrow('What happened')}<div class="b-lg mt4">${cap1(ch)} ${esc(w.reason)} while holding ${esc(step.name.toLowerCase())}: it changed by ${Math.round(w.range)}° (limit ${w.thr}°).</div>
        <div class="b-md mt4">Target ${w.target === ANY ? 'any' : `${w.target[0]}–${w.target[1]}°`}. Readings come from MediaPipe hand landmarks of the recorded feed.</div>`)}
      ${card(`${eyebrow(`Other ${NUM[w.kept.length] || ''} passed`)}${w.kept.map((k) => `<div class="b-lg ok mt4">✓&nbsp;&nbsp;${cap1(FLABEL[k])}</div>`).join('')}`)}
      ${btn(s().retryOnly.replace('%s', ch), 'retryOnly')}
    </div>`;
  },
};

SCREENS.results = {
  html() {
    const r = guidedResult();
    const pid = G.patientId || store.lastPatient;
    const all = r.passed === r.total;
    return backBar(s().results) + `<div class="col">
      ${card(`${eyebrow(`${partName(G.side)} · ${fmtClock(G.durationMs || 0)}`)}
        <div class="h-md ${all ? 'ok' : 'acc'}" data-test="results-count">${r.passed} of ${r.total} passed</div>
        <div class="mt8">${r.chs.map((c) => `<div class="resrow"><span class="mk ${c.passed ? 'ok' : 'err'}">${c.passed ? '✓' : '✕'}</span><span class="grow b-lg">${cap1(c.label)}${c.retried ? ' <span class="b-md">(recovered)</span>' : ''}</span><span class="b-md">${c.romMin !== undefined ? `ROM ${Math.round(c.romMin)}–${Math.round(c.romMax)}°` : '—'}</span></div>`).join('')}</div>
        ${G.calReport ? `<div class="b-md mt8">Glove calibration: open ${Object.keys(G.calReport.open).length}/14, fist ${Object.keys(G.calReport.fist).length}/14 joints used</div>` : ''}`)}
      ${card(`${eyebrow('Patient')}<div style="display:flex;align-items:center"><div class="h-lg" style="flex:1" data-test="results-patient">${esc(pid || 'Not selected')}</div><span class="acc t-md">${s().changePatient} ›</span></div>`, 'data-act="go" data-v="picker" data-purpose="results"')}
      ${card(`${eyebrow('Device')}<div class="t-md mt4">${esc(G.device)} · ${sideName(G.side)}</div>`)}
      ${btn(s().saveCalibration, 'saveCal')}
      ${btn('Calibrate again', 'calAgain', 'secondary')}
    </div>`;
  },
};

SCREENS.picker = {
  html(p) {
    const sel = p.sel !== undefined ? p.sel : (p.purpose === 'results' ? (G?.patientId || store.lastPatient) : store.lastPatient);
    p.sel = sel;
    const saving = p.purpose === 'squatSave';
    return backBar(saving ? s().saveForWhichPatient : s().changePatient) + `<div class="col">
      ${card(radioList(store.patients.map((x) => { const n = store.sessions.filter((y) => y.patientId === x.id).length; return [x.id, x.id + (x.initials ? ` · ${x.initials}` : ''), n ? `${n} session${n === 1 ? '' : 's'}` : 'No sessions yet']; }), sel, 'pickPatient'))}
      <button class="btn text" data-act="go" data-v="addPatient" style="color:var(--accent);text-align:left;width:auto">${s().addPatient}</button>
      ${btn(sel ? `${saving ? 'Save for' : 'Select'} ${sel}` : 'Select a patient', 'confirmPatient', 'primary', sel ? '' : 'disabled')}
      ${btn(s().back, 'back', 'secondary')}
    </div>`;
  },
};

function sessionTitle(ss) {
  if (ss.kind === 'SQUAT') return `${ss.patientId} · ${legName()} · ${s().squatSession}`;
  if (ss.kind === 'FREE') return `${ss.patientId} · ${partName(ss.side)} · ${freeTitleShown(ss.title)}`;
  const kind = ss.kind === 'CALIBRATION' ? `Calibration ${ss.passed}/${ss.total}` : `${ss.title} ${ss.reps}/${ss.repsTarget}`;
  return `${ss.patientId} · ${partName(ss.side)} · ${kind}`;
}
// ---- Sessions › "+ New session": patient + what to measure -> the existing flows
let NS_HL = null;   // id of the session just saved from New session (shown first, highlighted)
const NS_CHOICES = () => [['HAND_L', s().nsHandL], ['HAND_R', s().nsHandR], ['SQUAT', s().nsSquat]];
export function nsDefaultPatient() {
  const ids = new Set(store.patients.map((x) => x.id));
  if (store.lastPatient && ids.has(store.lastPatient)) return store.lastPatient;
  const newest = [...store.sessions].sort((a, b) => b.startTime - a.startTime).find((x) => ids.has(x.patientId));
  return newest ? newest.patientId : (store.patients[0]?.id || null);
}
export function sessionsOrdered(hl = NS_HL) {
  const list = [...store.sessions].sort((a, b) => b.startTime - a.startTime);
  const i = list.findIndex((x) => x.id === hl);
  if (i > 0) list.unshift(list.splice(i, 1)[0]);
  return list;
}
const inNewSession = () => nav.stack.some((x) => x.name === 'newSession');
function finishNewSession(ss) {
  NS_HL = ss.id; G = null;
  nav.stack = [{ name: 'home', p: {} }, { name: 'sessions', p: {} }, { name: 'session', p: { id: ss.id, saved: true } }];
  render(); toast(`Saved for ${ss.patientId}`);
}
SCREENS.sessions = {
  html() {
    const list = sessionsOrdered();
    return tabHeader(s().sessions) + `<div class="col">
      ${btn(`+ ${s().newSession}`, 'go', 'primary', 'data-v="newSession" data-test="new-session"')}
      ${list.length ? card(list.map((ss) => `<div class="${ss.id === NS_HL ? 'nshl' : ''}"${ss.id === NS_HL ? ' data-test="session-new"' : ''}>` + shortcut((ss.id === NS_HL ? '● ' : '') + sessionTitle(ss), `${fmtDate(ss.startTime)} · ${fmtClock(ss.durationMs)} · ${ss.device}${ss.sample ? ' · sample' : ''}`, 'go', `data-v="session" data-id="${ss.id}" data-test="session-row"`) + '</div>').join(''))
        : `<div class="b-lg" data-test="no-sessions">${esc(s().noSessionsYet)}</div>`}
    </div>`;
  },
};
SCREENS.newSession = {
  html(p) {
    const pid = nsDefaultPatient();
    if (pid && store.lastPatient !== pid) { store.lastPatient = pid; save(); }
    p.what = p.what || 'HAND_R'; p.type = p.type || 'GUIDED'; p.part = p.part || 'AUTO'; p.name = p.name || '';
    const free = p.type === 'FREE';
    return backBar(s().newSession) + `<div class="col">
      ${card(`${eyebrow(s().patient)}<div style="display:flex;align-items:center"><div class="h-lg" style="flex:1" data-test="ns-patient">${esc(pid || s().addPatientFirst)}</div><span class="acc t-md">${s().changePatient} ›</span></div>`, 'data-act="go" data-v="picker" data-purpose="newSession"')}
      ${card(`${eyebrow(s().type)}<div class="mt8" data-test="ns-type">${chips([['GUIDED', s().guidedCalibration], ['FREE', s().freeMovement]], p.type, 'nsType')}</div>`)}
      ${free ? card(`${eyebrow(s().freeMovement)}
          <div class="field mt8"><label for="nsPart">${esc(s().bodyPart)}</label><div class="inp"><select id="nsPart" data-test="ns-part">${FR_PARTS().map(([v, l]) => `<option value="${v}"${v === p.part ? ' selected' : ''}>${esc(l)}</option>`).join('')}</select></div></div>
          <div class="field mt8"><label for="nsName">${esc(s().movementName)}</label><div class="inp"><input id="nsName" data-test="ns-name" maxlength="60" placeholder="${esc(s().movementHint)}" value="${esc(p.name)}"></div></div>`)
        : card(`${eyebrow(s().whatToMeasure)}<div class="field mt8"><label for="nsWhat">${esc(s().whatToMeasure)}</label><div class="inp"><select id="nsWhat" data-test="ns-what">${NS_CHOICES().map(([v, l]) => `<option value="${v}"${v === p.what ? ' selected' : ''}>${esc(l)}</option>`).join('')}</select></div></div>`)}
      ${btn(s().start, 'nsStart', 'primary', `data-test="ns-start"${pid ? '' : ' disabled'}`)}
    </div>`;
  },
  mount(el, p) {
    el.querySelector('#nsWhat')?.addEventListener('change', (e) => { p.what = e.target.value; });
    el.querySelector('#nsPart')?.addEventListener('change', (e) => { p.part = e.target.value; });
    el.querySelector('#nsName')?.addEventListener('input', (e) => { p.name = e.target.value; });
  },
};

// ---- Sessions › New session › Free movement (data/FreeMovement.kt): record the Track clip, summarise, save
const FR_DEFAULT = 'Free movement';
const FR_PARTS = () => [['AUTO', s().auto], ['HAND_L', partName('LEFT')], ['HAND_R', partName('RIGHT')]];   // the demo clip shows a hand
const freeTitle = (name) => (String(name ?? '').trim().slice(0, 60) || FR_DEFAULT);
const freeTitleShown = (t) => (!t || t === FR_DEFAULT ? s().freeMovement : t);
let FR = null;   // { side, title, startWall, startTime, t: [], series: {ch: []}, marks: [], durationMs, recording, done }
/** Per-channel min / max / ROM over a series (gaps / non-finite values ignored). */
export function romSummary(series) {
  const out = [];
  for (const [ch, col] of Object.entries(series)) { const v = col.filter(Number.isFinite); if (v.length) { const lo = Math.min(...v), hi = Math.max(...v); out.push({ ch, min: lo, max: hi, rom: hi - lo, n: v.length }); } }
  return out;
}
/** First row of every 1000/maxHz ms bucket: at most maxHz rows per second, columns aligned. */
export function downsample(tr, maxHz = 10) {
  const b = 1000 / maxHz, keep = []; let last = null;
  tr.t.forEach((t, i) => { const k = Math.floor(t / b); if (k !== last) { keep.push(i); last = k; } });
  const series = {}; for (const [ch, col] of Object.entries(tr.series)) series[ch] = keep.map((i) => col[i] ?? null);
  return { t: keep.map((i) => tr.t[i]), series };
}
function frBuild(pid) {
  const rom = romSummary(FR.series);
  const events = [{ tMs: 0, type: 'START', text: `Started · ${FR.title} (${partName(FR.side)})` },
    ...[...FR.marks].sort((a, b) => a - b).map((t, i) => ({ tMs: t, type: 'MARK', text: `Mark ${i + 1}` })),
    { tMs: FR.durationMs, type: 'STOP', text: 'Stopped' }, { tMs: FR.durationMs, type: 'SAVED', text: `Saved for ${pid}` }];
  return {
    id: `s-${Date.now()}`, patientId: pid, kind: 'FREE', title: FR.title, bodyPart: FR.side === 'LEFT' ? 'HAND_L' : 'HAND_R', side: FR.side, device: 'Camera only',
    startTime: FR.startTime, durationMs: FR.durationMs, rom: Object.fromEntries(rom.map((r) => [r.ch, [r.min, r.max]])),
    trace: downsample({ t: FR.t, series: FR.series }), events,
  };
}
const romTable = (rows) => card(`${eyebrow(s().rangeOfMotion)}<div data-test="rom-table">${rows.length ? rows.map((r) => `<div class="resrow" data-test="rom-row"><div class="grow b-lg">${cap1(FLABEL[r.ch] || r.ch)}</div><span class="b-md">${Math.round(r.min)}–${Math.round(r.max)}°</span><span class="t-md acc" style="margin-left:12px">ROM ${Math.round(r.max - r.min)}°</span></div>`).join('') : '<div class="b-md">—</div>'}</div>`);
const frMarks = (marks) => marks.map((t, i) => ({ t, label: `${s().mark} ${i + 1}`, color: '#FF5A1F' }));
SCREENS.free = {
  html() {
    if (!FR) return backBar(s().freeMovement) + `<div class="col">${card('—')}</div>`;
    const title = freeTitleShown(FR.title);
    if (FR.done) {
      const rom = romSummary(FR.series); const tr = downsample({ t: FR.t, series: FR.series });
      return backBar(title) + `<div class="col">
        ${card(`${eyebrow(s().summary)}<div class="h-md" data-test="fr-patient">${esc(store.lastPatient || '—')}</div><div class="b-md" data-test="fr-summary">${partName(FR.side)} · ${s().duration} ${fmtClock(FR.durationMs)} · ${s().marks} ${FR.marks.length}</div>`)}
        ${romTable(rom)}
        ${card(`${eyebrow('Angle chart')}<div class="mt8" data-test="fr-chart">${tr.t.length > 1 ? chartSvg(tr, null, frMarks(FR.marks), 170) : '<div class="b-md">—</div>'}</div>`)}
        ${btn(s().save, 'frSave', 'primary', `data-test="fr-save"${store.lastPatient && FR.t.length ? '' : ' disabled'}`)}
        ${btn(s().discard, 'frDiscard', 'secondary', 'data-test="fr-discard"')}
      </div>`;
    }
    return backBar(title, `<span id="frTimer" data-test="fr-timer"></span>`) + `<div class="cam" id="cam"></div>
      <div class="col mt12">
        <div class="statusrow"><span id="frDot">${dot('')}</span><span class="t-md" id="frState">${partName(FR.side)} · …</span></div>
        <div id="frCtl"></div>
        <div class="eyebrow">Live angles · ${partName(FR.side)}</div>
        <div class="anglegrid" id="frGrid"></div>
      </div>`;
  },
  ctl() {
    const el = root.querySelector('#frCtl'); if (!el) return;
    el.innerHTML = FR.recording
      ? `<div class="btnrow">${btn(`■ ${s().stop}`, 'frStop', 'primary', 'data-test="fr-stop"')}${btn(`⚑ ${s().mark}${FR.marks.length ? ` (${FR.marks.length})` : ''}`, 'frMark', 'secondary', 'data-test="fr-mark"')}</div>`
      : `${btn(`● ${s().start}`, 'frStart', 'primary', `data-test="fr-start"${this.inView ? '' : ' disabled'}`)}<div class="b-md mt8">${esc(s().freeHint)}</div>`;
  },
  mount(el) {
    if (!FR || FR.done) return;
    const grid = el.querySelector('#frGrid'), st = el.querySelector('#frState'), dotEl = el.querySelector('#frDot'), tm = el.querySelector('#frTimer');
    const cal = userCal(); const rom = {}; let n = 0;
    this.inView = false; this.ctl();
    this.feed = new Feed(el.querySelector('#cam'), CLIPS.track, {
      mirror: FR.side === 'LEFT',
      onFrame: (row) => {
        const inView = !!row; const vals = inView ? channelsOf(Cal.apply(row.rawValues, cal)) : {};
        if (FR.recording) {
          FR.t.push(Date.now() - FR.startWall);
          for (const ch of FINGERS) (FR.series[ch] || (FR.series[ch] = new Array(FR.t.length - 1).fill(null))).push(Number.isFinite(vals[ch]) ? Math.round(vals[ch] * 10) / 10 : null);
          for (const [k, v] of Object.entries(vals)) { const r = rom[k] || (rom[k] = [v, v]); r[0] = Math.min(r[0], v); r[1] = Math.max(r[1], v); }
        }
        if (inView !== this.inView) { this.inView = inView; if (!FR.recording) this.ctl(); }
        if (++n % 2) return;
        if (tm) tm.textContent = FR.recording ? `● ${fmtClock(Date.now() - FR.startWall)}` : '';
        st.textContent = `${partName(FR.side)} · ${inView ? s().tracking : s().notInView}`;
        dotEl.innerHTML = dot(inView ? 'ok' : 'warn');
        grid.innerHTML = FINGERS.map((id) => { const v = vals[id]; const r = rom[id]; return `<div class="anglecard"><div class="lbl">${cap1(FLABEL[id])}</div><div class="val">${f0(v)}</div>${romBar(v, r?.[0], r?.[1], -10, 120)}<div class="b-md">${r ? `ROM ${Math.round(r[0])}–${Math.round(r[1])}° (${Math.round(r[1] - r[0])}°)` : 'ROM —'}</div></div>`; }).join('');
      },
    });
  },
  unmount() { this.feed?.destroy(); this.feed = null; },
};

SCREENS.session = {
  html(p) {
    const ss = store.sessions.find((x) => x.id === p.id);
    if (!ss) return backBar('Session') + `<div class="col">${card('Session not found')}</div>`;
    if (ss.kind === 'SQUAT') return squatSessionHtml(ss, p);
    if (ss.kind === 'FREE') return freeSessionHtml(ss, p);
    const cal = ss.kind === 'CALIBRATION';
    return backBar(p.saved ? s().savedSession : 'Session') + `<div class="col">
      ${card(`${eyebrow(cal ? 'Calibration' : ss.title)}<div class="h-md" data-test="session-patient">${esc(ss.patientId)}</div>
        <div class="b-md">${partName(ss.side)} · ${esc(ss.device)} · ${fmtDate(ss.startTime)} · ${fmtClock(ss.durationMs)}</div>
        ${cal ? `<div class="h-lg mt8 ${ss.passed === ss.total ? 'ok' : 'acc'}">${ss.passed} of ${ss.total} passed</div>` : `<div class="h-lg mt8">${ss.reps} of ${ss.repsTarget} reps · avg close ${ss.avgCloseS.toFixed(1)} s</div>`}
        ${ss.sample ? '<div class="mt8"><span class="tag">SAMPLE DATA</span></div>' : ''}`, `data-act="go" data-v="patient" data-id="${ss.patientId}"`)}
      ${cal ? card(`${eyebrow('Channels')}${ss.captures.map((c) => `<div class="resrow"><span class="mk ${c.passed ? 'ok' : 'err'}">${c.passed ? '✓' : '✕'}</span><div class="grow"><div class="b-lg">${cap1(c.label)}${c.retried ? ' <span class="b-md">(retry passed)</span>' : ''}</div><div class="b-md">${Object.entries(c.values).map(([k, v]) => `${k} ${Math.round(v)}°`).join('  ')}</div></div></div>`).join('')}`) : ''}
      ${ss.warningTrace ? card(`${eyebrow(`${cap1(FLABEL[ss.warningTrace.ch])} warning · hold trace`)}<div class="mt8">${chartSvg(ss.warningTrace.trace, ss.warningTrace.ch, [{ t: ss.warningTrace.movedAt, label: 'moved' }], 150)}</div>`) : ''}
      ${card(`${eyebrow('Timeline')}<div data-test="timeline">${ss.events.map((e) => `<div class="tl"><span class="clk">${fmtClock(e.tMs)}</span>${dot(['RETRY_PASSED', 'SAVED', 'DONE'].includes(e.type) ? 'ok' : ['WARNING', 'SKIPPED'].includes(e.type) ? 'warn' : '')}<span>${esc(e.text)}</span></div>`).join('')}</div>`)}
      ${p.saved ? btn(`Open ${s().sessions}`, 'tab', 'primary', 'data-v="sessions" data-test="to-sessions"') + btn(s().home, 'tab', 'secondary', 'data-v="home"') : ''}
    </div>`;
  },
};

SCREENS.patients = {
  html() {
    return tabHeader(s().patients) + `<div class="col">
      <div class="b-md">Anonymous patient records. No names or health data are stored.</div>
      ${card(store.patients.map((pt) => { const ss = store.sessions.filter((x) => x.patientId === pt.id); return shortcut(pt.id + (pt.initials ? `  ·  ${pt.initials}` : ''), ss.length ? `${ss.length} session${ss.length === 1 ? '' : 's'} · last ${fmtDate(Math.max(...ss.map((x) => x.startTime)))}` : 'No activity yet', 'go', `data-v="patient" data-id="${pt.id}" data-test="patient-${pt.id}"`); }).join(''))}
      ${btn(s().addPatient, 'go', 'primary', 'data-v="addPatient"')}
    </div>`;
  },
};

SCREENS.patient = {
  html(p) {
    const pt = store.patients.find((x) => x.id === p.id) || { id: p.id };
    const ss = store.sessions.filter((x) => x.patientId === p.id).sort((a, b) => b.startTime - a.startTime);
    const latest = ss[0];
    return backBar(pt.id + (pt.initials ? ` · ${pt.initials}` : '')) + `<div class="col">
      ${card(`${eyebrow('Latest activity')}${latest ? `<div class="h-lg mt4">${esc(sessionTitle(latest))}</div><div class="b-md">${fmtDate(latest.startTime)}</div>` : `<div class="h-lg mt4" data-test="no-activity">No activity yet</div><div class="b-md">Run a calibration and save it for ${esc(pt.id)}.</div>`}
        ${pt.details ? `<div class="b-md mt8">${esc(pt.details)}</div>` : ''}`)}
      ${latest?.rom ? card(`${eyebrow('Range of motion per finger · latest')}${FINGERS.map((f) => `<div style="display:flex;align-items:center;gap:8px;margin-top:6px"><span class="b-lg" style="width:64px">${cap1(FLABEL[f])}</span><div style="flex:1">${romBar(null, latest.rom[f][0], latest.rom[f][1], -10, 120)}</div><span class="t-md" style="width:36px;text-align:right">${latest.rom[f][1] - latest.rom[f][0]}°</span></div>`).join('')}`) : ''}
      ${card(`${eyebrow(s().sessions)}${ss.length ? ss.map((x) => shortcut(sessionTitle(x), fmtDate(x.startTime) + (x.sample ? ' · sample' : ''), 'go', `data-v="session" data-id="${x.id}"`)).join('') : '<div class="b-md mt4">—</div>'}`)}
      ${card(shortcut(s().comparison, ss.filter((x) => x.kind === 'EXERCISE').length >= 2 ? 'Open–close test: earlier vs latest' : 'Needs two sessions of the same test', 'go', `data-v="compare" data-id="${pt.id}" data-test="compare"`) +
        shortcut('Linked devices', store.device.paired ? `Textile glove · ${sideName(store.device.side)}` : 'Camera tracking · no wearable linked yet', 'go', 'data-v="devices"') +
        shortcut('Feedback / exercises', s().underDevelopment, 'go', 'data-v="underdev"'))}
    </div>`;
  },
};

SCREENS.compare = {
  html(p) {
    const ss = store.sessions.filter((x) => x.patientId === p.id && x.kind === 'EXERCISE').sort((a, b) => a.startTime - b.startTime);
    if (ss.length < 2) return backBar(s().comparison) + `<div class="col">${card(`<div class="h-lg">Not enough sessions</div><div class="b-md">${esc(p.id)} needs two sessions of the same test to compare.</div>`)}</div>`;
    const [a, b] = ss.slice(-2);
    const d = b.avgCloseS - a.avgCloseS;
    return backBar(s().comparison) + `<div class="col">
      ${card(`${eyebrow(`${p.id} · ${a.title} · ${partName(b.side)}`)}<div class="b-md mt4">Earlier: ${fmtDate(a.startTime)}<br>Latest: ${fmtDate(b.startTime)}</div><div class="mt8"><span class="tag">SAMPLE DATA</span></div>`)}
      ${card(`<table class="cmp" data-test="compare-table"><tr><th></th><th>Earlier</th><th>Latest</th><th>Change</th></tr>
        <tr><td>Avg close time</td><td>${a.avgCloseS.toFixed(1)} s</td><td>${b.avgCloseS.toFixed(1)} s</td><td class="${d <= 0 ? 'ok' : 'err'}">${d > 0 ? '+' : '−'}${Math.abs(d).toFixed(1)} s</td></tr>
        <tr><td>Reps completed</td><td>${a.reps}/${a.repsTarget}</td><td>${b.reps}/${b.repsTarget}</td><td class="muted">same</td></tr></table>
        <div class="b-md mt8">Faster closing with all repetitions completed in both sessions.</div>`)}
      ${card(`${eyebrow('Range of motion per finger')}${FINGERS.map((f) => { const ra = a.rom[f], rb = b.rom[f]; const dd = (rb[1] - rb[0]) - (ra[1] - ra[0]); return `<div class="mt8"><div style="display:flex"><span class="t-md" style="flex:1">${cap1(FLABEL[f])}</span><span class="t-md ${dd >= 0 ? 'ok' : 'err'}">${dd >= 0 ? '+' : ''}${dd}°</span></div><div class="eyebrow">Earlier</div>${romBar(null, ra[0], ra[1], -10, 120, 'earlier')}<div class="eyebrow">Latest</div>${romBar(null, rb[0], rb[1], -10, 120)}</div>`; }).join('')}`)}
    </div>`;
  },
};

SCREENS.addPatient = {
  html(p) {
    return backBar('Add patient') + `<div class="col">
      <div class="field"><label>Patient number</label><div class="inp"><span class="pre">P-</span><input id="pnum" inputmode="numeric" maxlength="2" placeholder="21" value="${esc(p.num || '')}"></div><div class="help ${p.err ? 'err' : ''}" id="perr">${esc(p.err || 'Two digits, e.g. 21')}</div></div>
      <div class="field"><label>Initials (optional)</label><div class="inp"><input id="pini" maxlength="3" placeholder="AK" value="${esc(p.ini || '')}"></div><div class="help">Up to 3 letters</div></div>
      <div class="field"><label>Details (optional)</label><div class="inp"><input id="pdet" maxlength="60" placeholder="e.g. right hand, post-surgery week 3" value="${esc(p.det || '')}"></div><div class="help">No names or health records</div></div>
      ${btn(s().createPatient, 'createPatient')}
    </div>`;
  },
  mount(el) { el.querySelector('#pnum').addEventListener('input', (e) => { e.target.value = e.target.value.replace(/\D/g, '').slice(0, 2); }); },
};

SCREENS.underdev = {
  html() {
    return backBar(s().underDevelopment) + `<div class="col" style="padding:4px 20px">
      ${card(`<div class="h-lg">Feature planned for later</div><div class="b-md mt8">This part of High Three is not available yet. Device setup, guided calibration, patients, sessions and live tracking work today.</div>`)}
      ${btn('‹ Back to continue', 'back', 'secondary')}
    </div>`;
  },
};

SCREENS.settings = {
  html() {
    const v = Cal.validate(store.cal.open, store.cal.fist);
    const own = !!store.cal.open;
    return tabHeader(s().settings) + `<div class="col">
      ${card(`${eyebrow(s().language)}${radioList([['EN', 'English'], ['TR', 'Türkçe', 'Main labels']], store.lang, 'lang')}`)}
      ${card(`${eyebrow(s().handCalibration)}<div class="b-md mt4">Open and fist readings per hand. Guided calibration captures both.</div>
        <div class="b-lg mt8">${partName(store.device.side || 'RIGHT')}</div>
        <div class="b-md" data-test="cal-state">${s().calOpen}: ${own ? s().calCustom : s().calDefault} · ${s().calFist}: ${store.cal.fist ? s().calCustom : s().calDefault}${store.cal.fist ? ` · ${Object.keys(v.fist).length}/14 joints used` : ''}</div>
        <div class="mt12">${btn(s().calReset, 'resetCal', 'secondary', own ? '' : 'disabled')}</div>`)}
      ${card(`${eyebrow('Tracking')}<div class="t-md mt4">Smoothing</div>${radioList([['LOW', 'Low'], ['MEDIUM', 'Medium'], ['HIGH', 'High']], feedSettings.smoothing, 'smoothing')}`)}
      ${card(shortcut('Wearable settings', `Glove / insole configuration — ${s().underDevelopment}`, 'go', 'data-v="underdev"'))}
      ${btn(s().resetDemo, 'resetDemo', 'secondary')}
      <div class="b-md">High Three Tracker 0.1 · web demo · MediaPipe hand landmarks precomputed from the recorded clips · data stays in this browser (localStorage)</div>
    </div>`;
  },
};

SCREENS.track = {
  html() {
    return tabHeader(s().track) + `<div class="cam" id="cam"></div>
      <div class="col mt12">
        <div class="statusrow"><span id="tdot">${dot('')}</span><span class="t-md" id="tstate">${partName('RIGHT')} · …</span><span class="b-md" style="margin-left:auto" id="tfps">— fps</span></div>
        ${chips([['AUTO', 'Auto'], ['HAND_R', partName('RIGHT')], ['HAND_L', partName('LEFT')], ['LEG_R', legName()]], this.part || 'AUTO', 'trackPart')}
        ${this.part === 'LEG_R' ? `<div class="linkrow" data-act="go" data-v="squatIntro" data-test="squat-link">${esc(s().seeTextile)} ›</div>
          <div class="b-md">This demo's camera clip shows a hand; legs are shown with a recorded squat.</div>` : ''}
        <div style="display:flex;align-items:center"><span class="b-md" style="flex:1">All 14 finger joints</span><span class="switch ${this.all ? 'on' : ''}" data-act="trackAll"></span></div>
        <div class="eyebrow">Live angles · ${store.cal.open ? 'own calibration' : 'default calibration'} · glove channels</div>
        <div class="anglegrid" id="agrid"></div>
        <div class="btnrow">${btn(s().guidedCalibration, 'startCal')}${btn('Reset ROM', 'resetRom', 'secondary')}</div>
        <div class="b-md">Clip: sequence.mp4 (open, fist, half, pinch, fist, open) · MediaPipe hand landmarks precomputed per frame · angles computed live</div>
      </div>`;
  },
  mount(el) {
    const grid = el.querySelector('#agrid'); const st = el.querySelector('#tstate'); const fpsEl = el.querySelector('#tfps'); const dotEl = el.querySelector('#tdot');
    const cal = userCal();
    this.rom = {}; this.fpsT = []; this.lastFps = 0;
    const ids = () => (this.all ? JOINTS.map((j) => j.id) : FINGERS);
    const label = (id) => { const [f, j] = id.split('_'); return j ? `${cap1(FLABEL[f])} ${j.toUpperCase()}` : cap1(FLABEL[f]); };
    let n = 0;
    // Left hand = the right-hand clip mirrored; Auto shows whichever hand was selected last.
    const left = this.part === 'HAND_L' || ((!this.part || this.part === 'AUTO') && this.lastHand === 'HAND_L');
    this.feed = new Feed(el.querySelector('#cam'), CLIPS.track, {
      mirror: left,
      onFrame: (row) => {
        const now = performance.now(); this.fpsT.push(now); while (this.fpsT.length && now - this.fpsT[0] > 1000) this.fpsT.shift();
        const inView = !!row && this.part !== 'LEG_R';
        let vals = {};
        if (inView) { const v = Cal.apply(row.rawValues, cal); vals = this.all ? v : channelsOf(v); }
        for (const [k, v] of Object.entries(vals)) { const r = this.rom[k] || (this.rom[k] = [v, v]); r[0] = Math.min(r[0], v); r[1] = Math.max(r[1], v); }
        if (++n % 2) return;
        this.lastFps = this.fpsT.length;
        fpsEl.textContent = `${this.fpsT.length} fps`;
        st.textContent = `${this.part === 'LEG_R' ? legName() : partName(row?.side || (left ? 'LEFT' : 'RIGHT'))} · ${inView ? s().tracking : s().notInView}`;
        dotEl.innerHTML = dot(inView ? 'ok' : 'warn');
        grid.innerHTML = ids().map((id) => { const v = vals[id]; const r = this.rom[id]; return `<div class="anglecard"><div class="lbl">${label(id)}</div><div class="val" data-ch="${id}">${f0(v)}</div>${romBar(v, r?.[0], r?.[1], -10, 120)}<div class="b-md">${r ? `ROM ${Math.round(r[0])}–${Math.round(r[1])}° (${Math.round(r[1] - r[0])}°)` : 'ROM —'}</div></div>`; }).join('');
      },
    });
  },
  unmount() { this.feed?.destroy(); this.feed = null; },
};

// ---------------------------------------------------------------- wearable demo · squat (maths in squat.js)
let SQS = null;   // { cal: SquatCalibrator, startWall, startTime, done }
const SQ_COLORS = { sensor: '#FF5A1F', camera: '#3D7BFF', ref: '#8E8E8E' };
const jName = (j) => (j === 'knee' ? s().knee : s().hip);
const sensorName = (j) => (j === 'knee' ? s().kneeSensor : s().hipSensor);
const poseName = (p) => (p === 'stand' ? s().standUpright : s().deepSquat);
function squatStart() { SQS = { cal: new Squat.SquatCalibrator(Squat.SQ.meta.calibration), startWall: Date.now(), startTime: Date.now() }; SQS.cal.start(0); }
const squatElapsed = () => (SQS ? Date.now() - SQS.startWall : 0);
function sensorRing(prog, txt) {
  const C = 2 * Math.PI * 19;
  return `<svg viewBox="0 0 46 46" class="sring"><circle cx="23" cy="23" r="19" fill="none" stroke="var(--surface-var)" stroke-width="5"/><circle cx="23" cy="23" r="19" fill="none" stroke="${prog > 0.5 ? 'var(--ok)' : 'var(--accent)'}" stroke-width="5" stroke-linecap="round" stroke-dasharray="${C}" stroke-dashoffset="${C * (1 - prog)}" transform="rotate(-90 23 23)"/><text x="23" y="27" font-size="11" text-anchor="middle" font-weight="600" fill="currentColor">${txt}</text></svg>`;
}
function squatWindow(i, j, cal) {
  const D = Squat.SQ, from = Math.max(0, i - Math.round(6 * D.meta.video.fps)), t = [], se = [], ca = [], re = [];
  for (let k = from; k <= i; k += 2) { t.push(D.t[k] * 1000); se.push(Number.isFinite(D[`${j}_pf`][k]) ? Squat.calDegrees(cal[j], D[`${j}_pf`][k]) : NaN); ca.push(D[`${j}_deg_mp`][k] ?? NaN); re.push(D[`${j}_deg_video`][k] ?? NaN); }
  if (t.length < 2) { t.push(t[0] + 33); se.push(se[0]); ca.push(ca[0]); re.push(re[0]); }
  return { t, series: { sensor: se, camera: ca, ref: re } };
}
const sqChartOpt = () => ({ colors: SQ_COLORS, labels: { sensor: s().sensorCalibrated, camera: s().cameraMp, ref: s().referenceMarkers } });

SCREENS.squatIntro = {
  html() {
    const m = Squat.SQ.meta;
    return backBar(s().wearableDemoTitle) + `<div class="col">
      <div class="b-lg" data-test="squat-intro">${esc(s().squatIntro)}</div>
      ${card(`${eyebrow('Device')}<div class="h-lg mt4" data-test="squat-device">${esc(s().legSleeve)}</div>
        <div class="b-md mt4">${esc(s().kneeSensor)} · ${esc(s().hipSensor)} · pF</div>
        <div class="b-md">${esc(m.participant)} · ${(m.video.frames / m.video.fps).toFixed(0)} s · 6 squats · face blurred</div>
`)}
      ${card(`${eyebrow('Steps')}<div class="b-lg mt4">1&nbsp;&nbsp;${esc(s().standUpright)}</div><div class="b-lg mt4">2&nbsp;&nbsp;${esc(s().deepSquat)}</div>
        <div class="b-lg mt4">3&nbsp;&nbsp;Replay: ${esc(s().sensorCalibrated)} vs ${esc(s().cameraMp)} vs ${esc(s().referenceMarkers)}</div>
        <div class="b-md mt8">Captured automatically after 1.5 s steady.</div>`)}
      ${btn(s().start, 'squatStart')}
    </div>`;
  },
};

SCREENS.squatCal = {
  html() {
    const st = SQS.cal.state; const pose = st.pose || 'stand';
    return backBar('', `<span id="sqStep">${pose === 'stand' ? 1 : 2} / 2</span>`) + `<div style="padding:0 16px">
        <div class="h-md" data-test="squat-pose" id="sqTitle">${esc(st.retry ? s().retrySquat : poseName(pose))}</div>
        <div class="mt8" id="sqSteps">${stepsBar(pose === 'stand' ? 1 : 2, 2)}</div></div>
      <div class="cam squat mt12" id="cam"><div class="cue" id="sqWait" style="display:none"></div><div class="ring" id="ring">${ringSvg(0, '0%')}</div></div>
      <div class="col mt12">
        <div class="t-md" id="sqCue"></div>
        <div class="sensorcards" id="sqCards"></div>
        <div class="b-md">Ring = steady (pF range over the last 1.5 s vs the allowed range)</div>
        <div id="sqCaptured"></div>
        <div class="b-md" id="sqElapsed"></div>
      </div>`;
  },
  mount(el) {
    const cal = SQS.cal; const D = Squat.SQ;
    const $ = (id) => el.querySelector(`#${id}`);
    let shownPose = null; let ended = false;
    const cue = (p) => (p === 'stand' ? 'Stand still with straight legs. Capture is automatic when both sensors are steady for 1.5 s.' : 'Go down into a deep squat and hold. Capture is automatic when both sensors are steady for 1.5 s.');
    const ui = (i) => {
      const st = cal.state;
      if (st.kind === 'capturing') {
        if (st.pose !== shownPose) {
          shownPose = st.pose;
          $('sqTitle').textContent = st.retry ? s().retrySquat : poseName(st.pose);
          $('sqStep').textContent = `${st.pose === 'stand' ? 1 : 2} / 2`; $('sqSteps').innerHTML = stepsBar(st.pose === 'stand' ? 1 : 2, 2);
          $('sqCue').textContent = cue(st.pose);
        }
        $('ring').innerHTML = ringSvg(st.holdProgress, `${Math.round(st.holdProgress * 100)}%`, 'hold');
        const w = $('sqWait'); w.style.display = st.inPose ? 'none' : ''; w.textContent = `Waiting for: ${poseName(st.pose).toLowerCase()}`;
        $('sqCards').innerHTML = Squat.JOINTS.map((j) => `<div class="scard" data-j="${j}">${sensorRing(st.steadiness[j], Math.round(st.steadiness[j] * 100))}<div><div class="t-sm">${esc(sensorName(j))}</div><div class="h-lg" data-test="pf-${j}">${Number.isFinite(D[`${j}_pf`][i]) ? Math.round(D[`${j}_pf`][i]) : '—'} pF</div><div class="b-md">camera ${f0(D[`${j}_deg_video`][i])}</div></div></div>`).join('');
      }
      if (cal.stand) $('sqCaptured').innerHTML = card(`${eyebrow('Captured')}<div class="b-lg ok mt4" data-test="cap-stand">✓&nbsp;&nbsp;${esc(s().standUpright)}: ${Squat.JOINTS.map((j) => `${jName(j)} ${Math.round(cal.stand.pf[j])} pF = ${Math.round(cal.stand.deg[j])}°`).join(' · ')}</div>`);
      $('sqElapsed').textContent = `Elapsed ${fmtClock(squatElapsed())} · clip ${(i / D.meta.video.fps).toFixed(1)} s`;
    };
    const finish = (st) => {
      if (ended) return; ended = true;
      this.feed?.pause();
      if (st.kind === 'done') { toast('✓ Both poses captured'); setTimeout(() => nav.replace('squatLive'), AUTOTEST ? 250 : 800); } else nav.go('squatWarn');
    };
    this.feed = new Squat.SquatFeed(el.querySelector('#cam'), {
      labels: (i) => ({ knee: f0(D.knee_deg_video[i]), hip: f0(D.hip_deg_video[i]) }),
      onSample: (k) => {
        if (ended) return false;
        const before = cal.stand;
        const st = cal.update(Squat.tMs(k), Squat.pfAt(k), Squat.refAt(k), squatElapsed());
        if (cal.stand !== before && cal.stand) document.dispatchEvent(new CustomEvent('ht-squat', { detail: { pose: 'stand', cap: cal.stand, wall: squatElapsed() } }));
        if (st.kind !== 'capturing') {
          if (cal.squat) document.dispatchEvent(new CustomEvent('ht-squat', { detail: { pose: 'squat', cap: cal.squat, state: st.kind, wall: squatElapsed() } }));
          finish(st); return false;
        }
        return true;
      },
      onIndex: (i) => ui(i),
    });
    ui(0);
  },
  unmount() { this.feed?.destroy(); this.feed = null; },
};

SCREENS.squatWarn = {
  html() {
    const w = SQS.cal.state;
    if (w.kind !== 'warning') return backBar('') + `<div class="col">${card('No warning')}</div>`;
    const names = w.bad.map((c) => sensorName(c.joint).toLowerCase()).join(' and ');
    return backBar('', '2 / 2') + `<div class="col" style="padding:4px 20px">
      <div class="warnicon">!</div>
      <div class="h-md" data-test="squat-warn-title">Check the ${esc(names)}</div>
      <div class="b-lg">The squat − stand difference is only ${w.bad.map((c) => `${Math.round(c.fraction * 100)}%`).join(', ')} of what this sleeve usually shows (at least 50% expected). The stand reading was kept.</div>
      ${card(`${eyebrow(`Event · ${fmtClock(w.atMs)}`)}${w.checks.map((k) => `<div class="b-md mt4 ${k.plausible ? 'ok' : 'err'}">${k.plausible ? '✓' : '✕'}&nbsp;&nbsp;${esc(sensorName(k.joint))}: ${Math.round(w.stand.pf[k.joint])} → ${Math.round(w.squat.pf[k.joint])} pF (span ${Math.round(k.spanPf)} of ${Math.round(k.expectedPf)} pF expected)</div>`).join('')}`)}
      ${btn(s().retrySquat, 'squatRetry')}
      ${btn(s().startOver, 'squatStartOver', 'secondary')}
    </div>`;
  },
};

SCREENS.squatLive = {
  html() {
    const st = SQS?.cal.state;
    if (!st || st.kind !== 'done') return backBar(s().wearableDemoTitle) + `<div class="col">${card('Calibrate first')}</div>`;
    const F = this.fits = Squat.fits(st.cal); const D = Squat.SQ;
    return backBar(s().wearableDemoTitle) + `<div class="cam squat" id="cam"></div>
      <div class="col mt12">
        <div class="btnrow" style="align-items:center">${btn(`❚❚ ${s().pause}`, 'squatToggle', 'secondary', 'id="sqPlay" style="width:140px;flex:none"')}<input type="range" id="sqScrub" min="0" max="${D.n - 1}" value="0" class="scrub" data-test="scrub"></div>
        <div class="b-md" id="sqTime"></div>
        ${Squat.JOINTS.map((j) => card(`${eyebrow(`${jName(j)} flexion`)}
          <div class="three mt4"><div><div class="t-sm" style="color:${SQ_COLORS.sensor}">${esc(s().sensorCalibrated)}</div><div class="h-md" data-test="v-${j}-sensor" id="v-${j}-sensor">—</div></div>
            <div><div class="t-sm" style="color:${SQ_COLORS.camera}">${esc(s().cameraMp)}</div><div class="h-md" id="v-${j}-camera">—</div></div>
            <div><div class="t-sm" style="color:${SQ_COLORS.ref}">${esc(s().referenceMarkers)}</div><div class="h-md" id="v-${j}-ref">—</div></div></div>
          <div class="mt8" id="ch-${j}"></div>
          <div class="b-md mt4" data-test="fit-${j}" data-r="${F.sensor[j].r.toFixed(3)}" data-mae="${F.sensor[j].mae.toFixed(2)}" data-rcam="${F.camera[j].r.toFixed(3)}" data-maecam="${F.camera[j].mae.toFixed(2)}">Whole clip vs markers — sensor: r ${F.sensor[j].r.toFixed(2)} · MAE ${Math.round(F.sensor[j].mae)}° | camera: r ${F.camera[j].r.toFixed(2)} · MAE ${Math.round(F.camera[j].mae)}°</div>`)).join('')}
        ${card(`${eyebrow('Calibration')}${Squat.JOINTS.map((j) => `<div class="b-md mt4">${esc(sensorName(j))}: ${Math.round(st.stand.pf[j])} pF → ${Math.round(st.stand.deg[j])}° · ${Math.round(st.squat.pf[j])} pF → ${Math.round(st.squat.deg[j])}°</div>`).join('')}
          <div class="b-md mt4">Two-point linear map per sensor, clamped −10…anatomical deep squat + 15°.</div>`)}
        ${btn(s().saveSession, 'squatSave')}
        ${btn('Calibrate again', 'squatAgain', 'secondary')}
      </div>`;
  },
  mount(el) {
    const st = SQS?.cal.state; if (!st || st.kind !== 'done') return;
    const D = Squat.SQ; const cal = st.cal; const scrub = el.querySelector('#sqScrub'); const tEl = el.querySelector('#sqTime');
    let k = 0; this.updates = 0;
    const ui = (i) => {
      this.updates++;
      const redraw = (++k % 2 === 1) || this.feed?.paused;   // charts at ~15 Hz, numbers every sample
      for (const j of Squat.JOINTS) {
        const pf = D[`${j}_pf`][i];
        el.querySelector(`#v-${j}-sensor`).textContent = f0(Number.isFinite(pf) ? Squat.calDegrees(cal[j], pf) : NaN);
        el.querySelector(`#v-${j}-camera`).textContent = f0(D[`${j}_deg_mp`][i]);
        el.querySelector(`#v-${j}-ref`).textContent = f0(D[`${j}_deg_video`][i]);
        if (redraw) el.querySelector(`#ch-${j}`).innerHTML = chartSvg(squatWindow(i, j, cal), null, [], 130, sqChartOpt());
      }
      if (!this.dragging) scrub.value = String(i);
      tEl.textContent = `${(i / D.meta.video.fps).toFixed(1)} s / ${(D.n / D.meta.video.fps).toFixed(1)} s · ${D.meta.participant}`;
    };
    this.feed = new Squat.SquatFeed(el.querySelector('#cam'), {
      labels: (i) => { const o = {}; for (const j of Squat.JOINTS) { const pf = D[`${j}_pf`][i]; o[j] = Number.isFinite(pf) ? `${Math.round(Squat.calDegrees(cal[j], pf))}°` : ''; } return o; },
      onIndex: (i) => ui(i),
    });
    scrub.addEventListener('input', () => { this.dragging = true; this.feed.seekFrac(Number(scrub.value) / (D.n - 1)); });
    scrub.addEventListener('change', () => { this.dragging = false; });
    ui(0);
  },
  unmount() { this.feed?.destroy(); this.feed = null; },
};

function saveSquat(pid) {
  const st = SQS.cal.state; const D = Squat.SQ; const F = Squat.fits(st.cal);
  const idx = []; for (let i = 0; i < D.n; i += 6) idx.push(i);
  const ser = (j, kind) => idx.map((i) => { const v = kind === 'sensor' ? (Number.isFinite(D[`${j}_pf`][i]) ? Squat.calDegrees(st.cal[j], D[`${j}_pf`][i]) : NaN) : D[`${j}_deg_video`][i]; return Number.isFinite(v) ? Math.round(v * 10) / 10 : null; });
  const wall = squatElapsed();
  const events = [...SQS.cal.events,
    { tMs: wall, type: 'INFO', text: `Whole clip: knee r ${F.sensor.knee.r.toFixed(2)} / MAE ${Math.round(F.sensor.knee.mae)}°, hip r ${F.sensor.hip.r.toFixed(2)} / MAE ${Math.round(F.sensor.hip.mae)}° (sensor vs markers)` },
    { tMs: wall, type: 'SAVED', text: `Saved for ${pid}` }];
  const ss = {
    id: `s-${Date.now()}`, patientId: pid, kind: 'SQUAT', title: s().squatSession, bodyPart: 'LEG_R', device: 'Textile leg sleeve', side: 'RIGHT',
    startTime: SQS.startTime, durationMs: wall, passed: st.checks.filter((c) => c.plausible).length, total: st.checks.length,
    captures: Squat.JOINTS.map((j) => ({ ch: j, label: `${j} sensor`, passed: st.checks.find((c) => c.joint === j).plausible, values: { stand: st.stand.deg[j], squat: st.squat.deg[j] }, pf: { stand: st.stand.pf[j], squat: st.squat.pf[j] } })),
    fits: { knee: { r: F.sensor.knee.r, mae: F.sensor.knee.mae }, hip: { r: F.sensor.hip.r, mae: F.sensor.hip.mae } },
    series: { t: idx.map((i) => D.t[i] * 1000), series: { knee_sensor: ser('knee', 'sensor'), knee_ref: ser('knee', 'ref'), hip_sensor: ser('hip', 'sensor'), hip_ref: ser('hip', 'ref') } },
    events: events.map(({ tMs, type, text }) => ({ tMs, type, text })),
  };
  store.sessions.push(ss); store.lastPatient = pid; save();
  return ss;
}

function squatSessionHtml(ss, p) {
  const lab = { knee_sensor: `${s().knee} · sensor`, knee_ref: `${s().knee} · markers`, hip_sensor: `${s().hip} · sensor`, hip_ref: `${s().hip} · markers` };
  const col = { knee_sensor: '#FF5A1F', knee_ref: '#F2A27F', hip_sensor: '#3D7BFF', hip_ref: '#9DB8F5' };
  const tr = { t: ss.series.t, series: Object.fromEntries(Object.entries(ss.series.series).map(([k, v]) => [k, v.map((x) => (x === null ? NaN : x))])) };
  return backBar(p.saved ? s().savedSession : 'Session') + `<div class="col">
    ${card(`${eyebrow(s().squatSession)}<div class="h-md" data-test="session-patient">${esc(ss.patientId)}</div>
      <div class="b-md">${legName()} · ${esc(ss.device)} · ${fmtDate(ss.startTime)} · ${fmtClock(ss.durationMs)}</div>
      <div class="h-lg mt8 ${ss.passed === ss.total ? 'ok' : 'acc'}">${ss.passed} of ${ss.total} sensors calibrated</div>`, `data-act="go" data-v="patient" data-id="${ss.patientId}"`)}
    ${card(`${eyebrow('Sensors')}${ss.captures.map((c) => `<div class="resrow"><span class="mk ${c.passed ? 'ok' : 'err'}">${c.passed ? '✓' : '✕'}</span><div class="grow"><div class="b-lg">${cap1(c.label)}</div><div class="b-md">stand ${Math.round(c.pf.stand)} pF = ${Math.round(c.values.stand)}° · squat ${Math.round(c.pf.squat)} pF = ${Math.round(c.values.squat)}°</div><div class="b-md">r ${ss.fits[c.ch].r.toFixed(2)} · MAE ${Math.round(ss.fits[c.ch].mae)}° vs markers</div></div></div>`).join('')}`)}
    ${card(`${eyebrow('Angle chart · sensor vs markers')}<div class="mt8" data-test="squat-chart">${chartSvg(tr, null, [], 170, { colors: col, labels: lab })}</div>`)}
    ${card(`${eyebrow('Timeline')}<div data-test="timeline">${ss.events.map((e) => `<div class="tl"><span class="clk">${fmtClock(e.tMs)}</span>${dot(['RETRY_PASSED', 'SAVED', 'DONE', 'CAPTURED'].includes(e.type) ? 'ok' : ['WARNING', 'SKIPPED'].includes(e.type) ? 'warn' : '')}<span>${esc(e.text)}</span></div>`).join('')}</div>`)}
    ${p.saved ? btn(`Open ${s().sessions}`, 'tab', 'primary', 'data-v="sessions" data-test="to-sessions"') + btn(s().home, 'tab', 'secondary', 'data-v="home"') : ''}
  </div>`;
}

function freeSessionHtml(ss, p) {
  const rows = Object.entries(ss.rom || {}).map(([ch, [lo, hi]]) => ({ ch, min: lo, max: hi }));
  const marks = ss.events.filter((e) => e.type === 'MARK');
  return backBar(p.saved ? s().savedSession : 'Session') + `<div class="col">
    ${card(`${eyebrow(s().freeMovement)}<div class="h-md" data-test="session-patient">${esc(ss.patientId)}</div>
      <div class="h-lg acc" data-test="session-title">${esc(freeTitleShown(ss.title))}</div>
      <div class="b-md">${partName(ss.side)} · ${esc(ss.device)} · ${fmtDate(ss.startTime)} · ${fmtClock(ss.durationMs)}</div>`, `data-act="go" data-v="patient" data-id="${ss.patientId}"`)}
    ${romTable(rows)}
    ${ss.trace?.t?.length > 1 ? card(`${eyebrow('Angle chart')}<div class="mt8" data-test="session-chart">${chartSvg(ss.trace, null, marks.map((e, i) => ({ t: e.tMs, label: `${s().mark} ${i + 1}`, color: '#FF5A1F' })), 170)}</div>`) : ''}
    ${card(`${eyebrow('Timeline')}<div data-test="timeline">${ss.events.map((e) => `<div class="tl"><span class="clk">${fmtClock(e.tMs)}</span>${dot(['SAVED', 'STOP'].includes(e.type) ? 'ok' : e.type === 'MARK' ? 'warn' : '')}<span>${esc(e.text)}</span></div>`).join('')}</div>`)}
    ${p.saved ? btn(`Open ${s().sessions}`, 'tab', 'primary', 'data-v="sessions" data-test="to-sessions"') + btn(s().home, 'tab', 'secondary', 'data-v="home"') : ''}
  </div>`;
}

// ---------------------------------------------------------------- actions (event delegation)
function popToPose(name) { while (nav.stack.length > 1 && nav.top.name !== 'pose') nav.stack.pop(); nav.stack[nav.stack.length - 1] = { name, p: {} }; render(); }
const ACTIONS = {
  tab: (d) => nav.tab(d.v),
  back: () => nav.back(),
  go: (d) => nav.go(d.v, { id: d.id, purpose: d.purpose }),
  later: () => nav.reset('home'),
  forget: () => { store.device = { paired: false, side: store.device.side }; save(); nav.back(); toast('Glove removed'); },
  pickSide: (d) => { nav.top.p.side = d.v; render(); },
  pair: () => nav.replace('pairing', { side: nav.top.p.side }),
  startCal: () => { G = { side: store.device.paired ? store.device.side : 'RIGHT' }; nav.go('prepare'); },
  prepSide: (d) => { G = { ...(G || {}), side: d.v }; render(); },
  prepStart: () => {
    const side = G?.side || 'RIGHT';
    startGuided(); G.side = side;
    if (session.cameraGranted) nav.go('pose'); else nav.go('camera');
  },
  allowCam: () => { session.cameraGranted = true; nav.replace('pose'); },
  capture: () => SCREENS.pose.capture && SCREENS.pose.capture(),
  retryOnly: () => { G.retry = G.warning.ch; G.msg = null; popToPose('pose'); },
  skipCh: () => {
    const w = G.warning; ev('SKIPPED', `${cap1(FLABEL[w.ch])} skipped (pose ${w.stepIdx + 1})`, w.ch); G.warning = null; G.retry = null;
    if (G.stepIdx + 1 < STEPS.length) { G.stepIdx++; popToPose('pose'); } else { ev('DONE', 'All poses done'); G.done = true; G.durationMs = Date.now() - G.startWall; popToPose('results'); }
  },
  nsStart: () => {
    const p = nav.top.p; const pid = nsDefaultPatient(); if (!pid) return;
    const what = root.querySelector('#nsWhat')?.value || p.what || 'HAND_R'; p.what = what;
    store.lastPatient = pid; save();
    if (p.type === 'FREE') {
      p.part = root.querySelector('#nsPart')?.value || p.part || 'AUTO'; p.name = root.querySelector('#nsName')?.value ?? p.name;
      const side = p.part === 'HAND_L' || (p.part === 'AUTO' && SCREENS.track.lastHand === 'HAND_L') ? 'LEFT' : 'RIGHT';
      FR = { side, title: freeTitle(p.name), t: [], series: {}, marks: [], recording: false, done: false };
      nav.go('free'); return;
    }
    if (what === 'SQUAT') { nav.go('squatIntro'); return; }
    G = { side: what === 'HAND_L' ? 'LEFT' : 'RIGHT' }; nav.go('prepare');
  },
  nsType: (d) => { const p = nav.top.p; p.type = d.v; const w = root.querySelector('#nsWhat'); if (w) p.what = w.value; render(); },
  frStart: () => { if (!FR || !SCREENS.free.inView) return; Object.assign(FR, { startWall: Date.now(), startTime: Date.now(), t: [], series: {}, marks: [], recording: true }); SCREENS.free.ctl(); },
  frMark: () => { if (FR?.recording) { FR.marks.push(Date.now() - FR.startWall); SCREENS.free.ctl(); } },
  frStop: () => { if (!FR?.recording) return; FR.durationMs = Date.now() - FR.startWall; FR.recording = false; FR.done = true; render(); },
  frSave: () => { const pid = store.lastPatient; if (!FR?.done || !pid) return; const ss = frBuild(pid); store.sessions.push(ss); save(); FR = null; finishNewSession(ss); },
  frDiscard: () => { FR = null; nav.back(); },
  saveCal: () => { if (inNewSession() && (G?.patientId || store.lastPatient)) { finishNewSession(saveGuided()); return; } const ss = saveGuided(); G = null; nav.reset('home'); nav.stack.push({ name: 'session', p: { id: ss.id, saved: true } }); render(); toast(`Saved for ${ss.patientId}`); },
  calAgain: () => {
    G = { side: G?.side || 'RIGHT' };
    if (inNewSession()) { while (nav.top.name !== 'newSession') nav.stack.pop(); } else nav.stack = [{ name: 'home', p: {} }];
    nav.go('prepare');
  },
  pickPatient: (d) => { nav.top.p.sel = d.v; render(); },
  confirmPatient: () => {
    const { purpose, sel } = nav.top.p;
    if (!sel) return;
    store.lastPatient = sel; save();
    if (purpose === 'squatSave') {
      if (inNewSession()) { finishNewSession(saveSquat(sel)); return; }
      const ss = saveSquat(sel); nav.reset('home'); nav.stack.push({ name: 'session', p: { id: ss.id, saved: true } }); render(); toast(`Saved for ${sel}`);
      return;
    }
    if (purpose === 'results' && G) G.patientId = sel;
    nav.back();
  },
  createPatient: () => {
    const el = root;
    const num = el.querySelector('#pnum').value.trim(), ini = el.querySelector('#pini').value.trim().toUpperCase(), det = el.querySelector('#pdet').value.trim();
    const p = nav.top.p; Object.assign(p, { num, ini, det });
    if (!/^\d{2}$/.test(num)) { p.err = 'Enter two digits, e.g. 21'; render(); return; }
    const id = `P-${num}`;
    if (store.patients.some((x) => x.id === id)) { p.err = `${id} already exists`; render(); return; }
    store.patients.push({ id, initials: ini || null, details: det || null, created: Date.now() }); save();
    nav.back(); toast(`${id} created`);
  },
  lang: (d) => { store.lang = d.v; save(); render(); },
  smoothing: (d) => { feedSettings.smoothing = d.v; render(); },
  resetCal: () => { store.cal = { open: null, fist: null }; save(); render(); toast('Calibration reset to defaults'); },
  resetDemo: () => resetDemo(),
  trackPart: (d) => { const T = SCREENS.track; T.part = d.v; if (d.v === 'HAND_L' || d.v === 'HAND_R') T.lastHand = d.v; render(); },
  trackAll: () => { SCREENS.track.all = !SCREENS.track.all; render(); },
  resetRom: () => { SCREENS.track.rom = {}; },
  // wearable demo · squat
  squatStart: () => { squatStart(); nav.go('squatCal'); },
  squatRetry: () => { SQS.cal.retrySquat(squatElapsed()); nav.back(); },
  squatStartOver: () => { squatStart(); nav.back(); },
  squatToggle: () => {
    const f = SCREENS.squatLive.feed; if (!f) return;
    f.toggle(); const b = root.querySelector('#sqPlay'); if (b) b.textContent = f.paused ? `▶ ${s().play}` : `❚❚ ${s().pause}`;
  },
  squatSave: () => { if (inNewSession() && store.lastPatient) { finishNewSession(saveSquat(store.lastPatient)); return; } nav.go('picker', { purpose: 'squatSave' }); },
  squatAgain: () => { squatStart(); nav.replace('squatCal'); },
};
root.addEventListener('click', (e) => {
  const t = e.target.closest('[data-act]');
  if (!t || !root.contains(t) || t.disabled) return;
  const fn = ACTIONS[t.dataset.act];
  if (fn) { e.preventDefault(); fn(t.dataset); }
});
document.getElementById('resetDemo')?.addEventListener('click', () => resetDemo());
setInterval(() => { const c = document.getElementById('clock'); if (c) { const d = new Date(); c.textContent = `${d.getHours()}:${String(d.getMinutes()).padStart(2, '0')}`; } }, 10000);

// ---------------------------------------------------------------- boot
export const boot = { landmarkMs: 0, ready: null };
boot.ready = (async () => {
  root.innerHTML = `<div class="content"><div class="tabheader">${brand()}<h2 class="title">Loading…</h2></div><div class="col"><div class="b-md">Loading recorded clips and their hand landmarks.</div></div></div>`;
  CLIPS = await (await fetch('clips.json')).json();
  const names = [...new Set([...CLIPS.steps.map((x) => x.clip), ...Object.values(CLIPS.retry).map((x) => x.clip), CLIPS.track, ...(CLIPS.spare || [])])];
  boot.landmarkMs = await loadLandmarks(names);
  boot.clips = names;
  boot.squatMs = await Squat.loadSquat();
  render();
  import('./tour.js').then((m) => m.init());   // guided wearable tour (side-panel button, ?tour=squat)
})().catch((e) => { root.innerHTML = `<div class="content"><div class="col" style="padding-top:40px"><div class="h-lg err">Could not load the demo data</div><div class="b-md">${esc(e.message)}. Serve the folder over HTTP (python -m http.server) rather than opening the file directly.</div></div></div>`; throw e; });

export const internals = {
  get G() { return G; }, get store() { return store; }, STEPS, get CLIPS() { return CLIPS; }, SCREENS, ACTIONS, render, LM,
  get SQS() { return SQS; }, Squat, get FR() { return FR; },
  /** Test hook: a calibration whose stand reading is implausible (knee already near the squat level) -> squat warning. */
  squatForceWarning() {
    squatStart();
    const c = SQS.cal;
    c.forceStand({ pose: 'stand', tMs: 0, pf: { knee: 420, hip: 66 }, deg: { knee: 21, hip: 12 }, samples: 45 });
    for (let i = 0; i < Squat.SQ.n && c.state.kind === 'capturing'; i++) c.update(Squat.tMs(i), Squat.pfAt(i), Squat.refAt(i), 0);
    return c.state;
  },
};
if (AUTOTEST) import('./autotest.js').then((m) => m.run());
