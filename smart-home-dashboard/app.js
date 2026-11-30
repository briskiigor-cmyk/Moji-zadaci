// Smart Home dashboard
// - Otvoren preko server.py (http://localhost:8080) -> pravi LSC/Tuya uređaji
// - Otvoren dvoklikom (file://) -> simulacija

const SIM_CONFIG = {
  cameras: [{ id: "ulaz", name: "Ulaz" }, { id: "dvoriste", name: "Dvorište" }],
  sensors: [{ id: "kupaonica", name: "Kupaonica" }, { id: "kuhinja", name: "Kuhinja" }],
  lights: [
    { id: "dnevni", name: "Dnevni boravak" },
    { id: "spavaca", name: "Spavaća soba" },
    { id: "hodnik", name: "Hodnik" },
  ],
};
const POLL_MS = 3000;
let LIVE = false;

// ---------------------------------------------------------------- pomoćne
const pad = n => String(n).padStart(2, "0");
const fmtTime = d => `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`;
const fmtDate = d => `${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${d.getFullYear()}.`;
const esc = s => String(s).replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));

async function api(path, body) {
  const r = await fetch(path, body === undefined ? {} : {
    method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body),
  });
  const data = await r.json().catch(() => ({}));
  if (!r.ok || data.error) throw new Error(data.error || `HTTP ${r.status}`);
  return data;
}

const STORE_KEY = "smart-home-state";
function loadSim() { try { return JSON.parse(localStorage.getItem(STORE_KEY)) || {}; } catch { return {}; } }
const simState = Object.assign({ lights: {} }, loadSim());
function saveSim() { try { localStorage.setItem(STORE_KEY, JSON.stringify(simState)); } catch {} }

// ---------------------------------------------------------------- sat
const clock = document.getElementById("clock");
function tickClock() { const d = new Date(); clock.textContent = `${fmtDate(d)} ${fmtTime(d)}`; }
tickClock(); setInterval(tickClock, 1000);

// ---------------------------------------------------------------- kamere
const camEls = [];
let hlsLoader = null;
function loadHls() {
  hlsLoader = hlsLoader || new Promise((ok, fail) => {
    const s = document.createElement("script");
    s.src = "https://cdn.jsdelivr.net/npm/hls.js@1.5.13/dist/hls.min.js";
    s.onload = () => ok(window.Hls); s.onerror = () => fail(new Error("hls.js se nije učitao"));
    document.head.appendChild(s);
  });
  return hlsLoader;
}

function buildCamera(cam, i) {
  const card = document.createElement("div");
  card.className = "card";
  card.innerHTML = `
    <h3>📷 ${esc(cam.name)}</h3>
    <div class="feed">
      <canvas width="320" height="180"></canvas>
      <div class="overlay"><span class="ts"></span><span class="recdot">● REC</span></div>
    </div>
    <div class="cam-actions">
      <button class="btn-rec">Snimaj</button>
      <span class="rec-info">Ne snima</span>
    </div>`;
  document.getElementById("cameras").appendChild(card);
  const canvas = card.querySelector("canvas");
  const c = { cam, card, canvas, ctx: canvas.getContext("2d"), w: canvas.width, h: canvas.height,
              ts: card.querySelector(".ts"), info: card.querySelector(".rec-info"),
              btn: card.querySelector(".btn-rec"), feed: card.querySelector(".feed"),
              seed: i * 97, recStart: null, x: 40 + i * 80, dir: 1, video: null, recorder: null };
  c.btn.addEventListener("click", () => toggleRecord(c));
  camEls.push(c);
  if (LIVE) startStream(c);
}

function showFeedMsg(c, html) {
  let m = c.feed.querySelector(".msg");
  if (!m) { m = document.createElement("div"); m.className = "msg"; c.feed.appendChild(m); }
  m.innerHTML = html;
  m.style.display = html ? "flex" : "none";
}

async function startStream(c, attempt = 0) {
  showFeedMsg(c, "Spajanje na kameru…");
  try {
    const { url } = await api(`/api/camera/${encodeURIComponent(c.cam.id)}/stream`, {});
    if (!c.video) {
      c.video = document.createElement("video");
      Object.assign(c.video, { muted: true, autoplay: true, playsInline: true, crossOrigin: "anonymous" });
      c.canvas.replaceWith(c.video);
    }
    const retry = () => { if (attempt < 5) setTimeout(() => startStream(c, attempt + 1), 5000); };
    if (c.video.canPlayType("application/vnd.apple.mpegurl")) {
      c.video.src = url;
      c.video.onerror = retry;
    } else {
      const Hls = await loadHls();
      if (c.hls) c.hls.destroy();
      c.hls = new Hls();
      c.hls.loadSource(url);
      c.hls.attachMedia(c.video);
      c.hls.on(Hls.Events.ERROR, (_, d) => {
        if (!d.fatal) return;
        showFeedMsg(c, `Stream je prekinut. <a href="${esc(url)}" target="_blank" rel="noopener">Otvori link</a> (npr. u VLC-u)`);
        retry();
      });
    }
    c.video.onplaying = () => showFeedMsg(c, "");
  } catch (e) {
    showFeedMsg(c, `Kamera nije dostupna:<br>${esc(e.message)}`);
  }
}

function toggleRecord(c) {
  if (c.recStart) {
    const secs = Math.round((Date.now() - c.recStart) / 1000);
    c.recStart = null;
    c.card.classList.remove("recording");
    c.btn.textContent = "Snimaj";
    if (c.recorder) { c.recorder.stop(); c.recorder = null; c.info.textContent = `Snimka preuzeta (${secs} s)`; }
    else c.info.textContent = `Snimka spremljena (${secs} s)`;
    return;
  }
  if (LIVE) {
    // Pravo snimanje: video iz preglednika se sprema kao .webm datoteka
    if (!c.video) { c.info.textContent = "Nema videa za snimanje"; return; }
    try {
      const chunks = [];
      const rec = new MediaRecorder(c.video.captureStream());
      rec.ondataavailable = e => e.data.size && chunks.push(e.data);
      rec.onstop = () => {
        const a = document.createElement("a");
        a.href = URL.createObjectURL(new Blob(chunks, { type: "video/webm" }));
        const d = new Date();
        a.download = `${c.cam.id}_${fmtDate(d).replace(/\./g, "-")}${pad(d.getHours())}-${pad(d.getMinutes())}.webm`;
        a.click();
      };
      rec.start(1000);
      c.recorder = rec;
    } catch (e) {
      c.info.textContent = "Snimanje nije podržano: " + e.message;
      return;
    }
  }
  c.recStart = Date.now();
  c.card.classList.add("recording");
  c.btn.textContent = "Zaustavi";
}

function drawCam(c) {
  const now = new Date();
  c.ts.textContent = `${fmtDate(now)} ${fmtTime(now)}`;
  if (c.recStart) {
    const s = Math.floor((Date.now() - c.recStart) / 1000);
    c.info.textContent = `Snima ${pad(Math.floor(s / 60))}:${pad(s % 60)}`;
  }
  if (c.video) return; // pravi video, nema simulacije
  const { ctx, w, h } = c;
  const g = ctx.createLinearGradient(0, 0, 0, h);
  g.addColorStop(0, c.seed ? "#2b3a2f" : "#2c3340");
  g.addColorStop(1, c.seed ? "#151c16" : "#14171d");
  ctx.fillStyle = g; ctx.fillRect(0, 0, w, h);
  ctx.fillStyle = "#3a4252";
  if (c.seed) { ctx.fillRect(20, 90, 60, 70); ctx.fillRect(230, 70, 70, 90); }
  else { ctx.fillRect(130, 40, 60, 120); ctx.fillStyle = "#555e70"; ctx.fillRect(178, 95, 6, 6); }
  c.x += c.dir * 0.6;
  if (c.x > w - 20 || c.x < 20) c.dir *= -1;
  ctx.fillStyle = "#9aa3b5";
  ctx.beginPath(); ctx.arc(c.x, 112, 7, 0, Math.PI * 2); ctx.fill();
  ctx.fillRect(c.x - 6, 120, 12, 26);
  const img = ctx.getImageData(0, 0, w, h), d = img.data;
  for (let p = 0; p < d.length; p += 4) {
    const n = (Math.random() - 0.5) * 28;
    d[p] += n; d[p + 1] += n; d[p + 2] += n;
  }
  ctx.putImageData(img, 0, 0);
}
let last = 0;
function loop(t) {
  if (t - last > 66) { camEls.forEach(drawCam); last = t; }
  requestAnimationFrame(loop);
}

// ---------------------------------------------------------------- senzori vode
const alarm = document.getElementById("alarm");
const alarmText = document.getElementById("alarm-text");
const sensorEls = {};
let beepTimer = null, audioCtx = null;

function beep() {
  try {
    audioCtx = audioCtx || new (window.AudioContext || window.webkitAudioContext)();
    const o = audioCtx.createOscillator(), gn = audioCtx.createGain();
    o.frequency.value = 880; gn.gain.value = 0.08;
    o.connect(gn); gn.connect(audioCtx.destination);
    o.start(); o.stop(audioCtx.currentTime + 0.2);
  } catch {}
}

function renderAlarm() {
  const leaking = Object.values(sensorEls).filter(s => s.leak || s.test).map(s => s.name);
  if (leaking.length) {
    alarmText.textContent = `⚠️ Otkriveno curenje vode: ${leaking.join(", ")}!`;
    alarm.classList.add("on");
    if (!beepTimer) { beep(); beepTimer = setInterval(beep, 1500); }
  } else {
    alarm.classList.remove("on");
    clearInterval(beepTimer); beepTimer = null;
  }
}

function renderSensor(s) {
  const bad = s.leak || s.test;
  s.card.classList.toggle("unavailable", !!s.error);
  s.card.classList.toggle("leak", bad && !s.error);
  s.card.classList.toggle("dry", !bad && !s.error);
  s.status.textContent = s.error ? "Nedostupan" : bad ? (s.test ? "CURENJE! (test)" : "CURENJE!") : "Suho";
  s.btn.textContent = s.test ? "Završi test" : LIVE ? "Testiraj alarm" : (s.leak ? "Resetiraj" : "Simuliraj curenje");
  const bat = s.battery == null ? "" : `Baterija ${typeof s.battery === "number" ? s.battery + "%" : s.battery} · `;
  s.meta.textContent = s.error ? s.error : `${bat}${bad ? "Alarm od " + s.since : "Zadnja provjera " + s.checked}`;
  renderAlarm();
}

function buildSensor(sen) {
  const card = document.createElement("div");
  card.className = "card dry";
  card.innerHTML = `
    <h3>💧 ${esc(sen.name)}</h3>
    <div class="status">Suho</div>
    <div class="meta"></div>
    <button></button>`;
  document.getElementById("sensors").appendChild(card);
  const s = { name: sen.name, card, leak: false, test: false, error: null,
              battery: LIVE ? null : 70 + Math.floor(Math.random() * 30),
              checked: fmtTime(new Date()), since: "",
              status: card.querySelector(".status"), meta: card.querySelector(".meta"), btn: card.querySelector("button") };
  sensorEls[sen.id] = s;
  s.btn.addEventListener("click", () => {
    if (LIVE) s.test = !s.test;
    else s.leak = !s.leak;
    if (s.leak || s.test) s.since = fmtTime(new Date());
    renderSensor(s);
  });
  renderSensor(s);
}

document.getElementById("alarm-ack").addEventListener("click", () => {
  Object.values(sensorEls).forEach(s => { s.test = false; if (!LIVE) s.leak = false; renderSensor(s); });
  clearInterval(beepTimer); beepTimer = null; // utišaj; ako curenje traje, alarm ostaje vidljiv
  if (Object.values(sensorEls).some(s => s.leak)) alarm.classList.add("on");
});

// ---------------------------------------------------------------- svjetla
const lightEls = {};

function buildLight(l) {
  const st = LIVE ? { on: false, level: 100, dimmable: true } :
    (simState.lights[l.id] || (simState.lights[l.id] = { on: false, level: 70 }));
  const card = document.createElement("div");
  card.className = "card light";
  card.innerHTML = `
    <h3>💡 ${esc(l.name)}
      <label class="switch"><input type="checkbox" aria-label="${esc(l.name)} uključeno"><span class="slider"></span></label>
    </h3>
    <div class="bulb"></div>
    <input type="range" min="1" max="100" aria-label="Jačina svjetla ${esc(l.name)}">
    <div class="range-row"><span>Jačina</span><span class="pct"></span></div>
    <div class="err"></div>`;
  document.getElementById("lights").appendChild(card);
  const el = { st, card, touched: 0, error: null,
               chk: card.querySelector("input[type=checkbox]"), rng: card.querySelector("input[type=range]"),
               pct: card.querySelector(".pct"), bulb: card.querySelector(".bulb"), err: card.querySelector(".err") };
  lightEls[l.id] = el;

  async function send(body) {
    el.touched = Date.now();
    if (!LIVE) { saveSim(); return; }
    try { await api(`/api/light/${encodeURIComponent(l.id)}`, body); el.err.textContent = ""; }
    catch (e) { el.err.textContent = "Greška: " + e.message; }
    el.touched = Date.now();
  }
  el.chk.addEventListener("change", () => { st.on = el.chk.checked; renderLight(el); send({ on: st.on }); });
  el.rng.addEventListener("input", () => { st.level = +el.rng.value; el.touched = Date.now(); renderLight(el); });
  el.rng.addEventListener("change", () => send({ level: st.level }));
  renderLight(el);
}

function renderLight(el) {
  const { st, card } = el;
  el.chk.checked = st.on; el.rng.value = st.level;
  el.rng.disabled = !st.on || !!el.error;
  el.chk.disabled = !!el.error;
  el.pct.textContent = el.error ? "Nedostupno" : st.on ? (st.dimmable === false ? "Uključeno" : `${st.level}%`) : "Isključeno";
  card.classList.toggle("off", !st.on);
  card.classList.toggle("nodim", st.dimmable === false);
  card.classList.toggle("unavailable", !!el.error);
  el.bulb.style.background = st.on ? `rgba(245,185,66,${0.15 + st.level / 120})` : "";
  el.bulb.style.boxShadow = st.on ? `0 0 ${st.level / 4}px rgba(245,185,66,.7)` : "none";
}

// ---------------------------------------------------------------- stanje s poslužitelja
async function poll() {
  try {
    const data = await api("/api/status");
    for (const [id, v] of Object.entries(data.lights || {})) {
      const el = lightEls[id];
      if (!el || Date.now() - el.touched < POLL_MS + 1000) continue; // ne prepisuj dok korisnik mijenja
      el.error = v.error || null;
      if (!v.error) Object.assign(el.st, { on: v.on, level: v.level, dimmable: v.dimmable });
      el.err.textContent = v.error ? v.error : "";
      renderLight(el);
    }
    for (const [id, v] of Object.entries(data.sensors || {})) {
      const s = sensorEls[id];
      if (!s) continue;
      s.error = v.error || null;
      if (!v.error) {
        if (v.leak && !s.leak) s.since = fmtTime(new Date());
        s.leak = !!v.leak;
        s.battery = v.battery ?? null;
        s.checked = fmtTime(new Date());
      }
      renderSensor(s);
    }
  } catch (e) {
    console.warn("Poslužitelj ne odgovara:", e.message);
  }
  setTimeout(poll, POLL_MS);
}

// ---------------------------------------------------------------- pokretanje
(async function init() {
  let cfg = SIM_CONFIG;
  if (location.protocol.startsWith("http")) {
    try { cfg = await api("/api/config"); LIVE = true; } catch {}
  }
  const mode = document.getElementById("mode");
  mode.textContent = LIVE ? "Uživo" : "Simulacija";
  mode.classList.toggle("live", LIVE);

  cfg.cameras.forEach(buildCamera);
  cfg.sensors.forEach(buildSensor);
  cfg.lights.forEach(buildLight);
  for (const [sec, list] of [["cameras", cfg.cameras], ["sensors", cfg.sensors], ["lights", cfg.lights]]) {
    if (!list.length) document.getElementById(sec).closest("section").style.display = "none";
  }
  requestAnimationFrame(loop);
  if (LIVE) poll();
})();
