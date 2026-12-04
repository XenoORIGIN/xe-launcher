// The 3D phone. A champagne-gold phone with a glass face, drawn in three.js. Each section of the page names a pose
// (data-pose); the phone glides between poses as you scroll, leans toward the pointer (or the tilt of an Android phone),
// and its screen sweeps to the screen the chapter talks about. Glass tiles, gold rings and drifting dust keep it company.
import * as THREE from "./vendor/three.module.min.js";

const root = document.documentElement;
const canvas = document.getElementById("gl");
const still = matchMedia("(prefers-reduced-motion: reduce)").matches;
const fine = matchMedia("(hover: hover) and (pointer: fine)").matches;
const narrowQ = matchMedia("(max-width: 899px)");
const lite = !fine || (navigator.hardwareConcurrency || 8) <= 4;

const bail = () => { root.classList.add("gl-off"); dispatchEvent(new Event("scene:ready")); };

let renderer = null;
try {
  renderer = new THREE.WebGLRenderer({ canvas, antialias: true, alpha: true, powerPreference: "high-performance" });
} catch (e) { renderer = null; }
if (!renderer) bail();
else main().catch(err => { console.error(err); bail(); });

// ── Screen artwork (2D canvas, becomes the phone's screen texture) ───────────────────────────────────────────
const SW = 0.89, SH = 1.97;                       // screen size in scene units
const CW = 720, CH = Math.round(CW * SH / SW);    // screen canvas in pixels

const ICONS = {
  phone: "M6 4h3l2 5-2 1.5a11 11 0 0 0 4.5 4.5L15 13l5 2v3a2 2 0 0 1-2 2A15 15 0 0 1 4 6a2 2 0 0 1 2-2",
  msg: "M4 6h16v10H9l-5 4z",
  chat: "M12 4a8 8 0 1 0 0 16a8 8 0 1 0 0-16z M8.5 14.5L7 18l3.5-1.5",
  camera: "M6 7h2l1.5-2h5L16 7h2a3 3 0 0 1 3 3v6a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3v-6a3 3 0 0 1 3-3z M12 9.5a3.5 3.5 0 1 0 0 7a3.5 3.5 0 1 0 0-7z",
  photos: "M7 4h10a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3z M4 16l5-5 4 4 3-3 4 4",
  maps: "M12 21s-6-6-6-11a6 6 0 0 1 12 0c0 5-6 11-6 11z M12 8a2 2 0 1 0 0 4a2 2 0 1 0 0-4z",
  music: "M9 18V6l10-2v12 M7 16a2 2 0 1 0 0 4a2 2 0 1 0 0-4z M17 14a2 2 0 1 0 0 4a2 2 0 1 0 0-4z",
  mail: "M5 6h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z M3 7l9 6 9-6",
  settings: "M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6z M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M5.6 18.4l2.1-2.1M16.3 7.7l2.1-2.1",
  globe: "M12 4a8 8 0 1 0 0 16a8 8 0 1 0 0-16z M4 12h16M12 4c3 3 3 13 0 16M12 4c-3 3-3 13 0 16",
  calendar: "M7 5h10a3 3 0 0 1 3 3v9a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3z M4 10h16M9 3v4M15 3v4",
  clock: "M12 4a8 8 0 1 0 0 16a8 8 0 1 0 0-16z M12 8v4l3 2",
  folder: "M4 6h6l2 2h8v11H4z",
  doc: "M6 4h9l3 3v13H6z M9 11h6M9 15h4",
  video: "M6 6h7a3 3 0 0 1 3 3v6a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V9a3 3 0 0 1 3-3z M16 10l5-3v10l-5-3",
  calc: "M8 3h8a3 3 0 0 1 3 3v12a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3V6a3 3 0 0 1 3-3z M8 7h8M8 12h1M12 12h1M16 12h0M8 16h1M12 16h1",
  search: "M11 5a6 6 0 1 0 0 12a6 6 0 1 0 0-12z M16 16l4 4",
  play: "M8 5v14l11-7z",
  prev: "M6 6v12M18 6l-9 6 9 6z",
  next: "M18 6v12M6 6l9 6-9 6z",
};
const PATHS = {};
for (const k in ICONS) PATHS[k] = new Path2D(ICONS[k]);

const STR = {
  th: { search: "ค้นหาแอปและเว็บ", findApps: "ค้นหาแอป", social: "โซเชียล", tools: "เครื่องมือ", media: "รูปและเพลง", work: "งาน", battery: "แบตเตอรี่", note: "โน้ต", noteText: "รดน้ำต้นไม้ก่อนออกจากบ้าน", update: "มีเวอร์ชันใหม่ แตะเพื่ออัปเดต", shapes: "ไอคอน 5 ทรง · ธีม 3 แบบ", styles: ["กระจก", "ขาวดำ", "ต้นฉบับ"], swipe: "ปัดขึ้นเพื่อปลดล็อก", downloading: "กำลังดาวน์โหลด", playing: "กำลังเล่น" },
  en: { search: "Search apps and the web", findApps: "Search apps", social: "Social", tools: "Tools", media: "Photos & music", work: "Work", battery: "Battery", note: "Note", noteText: "Water the plants before you leave", update: "A new version is ready. Tap to update.", shapes: "5 icon shapes · 3 themes", styles: ["Glass", "Mono", "Original"], swipe: "Swipe up to unlock", downloading: "Downloading", playing: "Now playing" },
};
const TINTS = ["rgba(255,190,150,.22)", "rgba(170,200,255,.22)", "rgba(210,180,255,.22)", "rgba(160,230,210,.2)", "rgba(255,225,160,.22)", "rgba(255,170,190,.2)"];
const ORIGINAL = [["#FF9A6B", "#E8566E"], ["#6FB6FF", "#4C63E6"], ["#B58BFF", "#7A4FE0"], ["#62D6B4", "#2E9C8F"], ["#FFD36E", "#F0A23B"], ["#FF8FB1", "#D9507F"]];
const PET = ["..#.....#..", "..##...##..", "..#######..", ".#########.", ".##.###.##.", ".#########.", ".####.####.", "..#######..", "..#.#.#.#.."];

const lang = () => (window.xeLang ? window.xeLang() : root.lang === "en" ? "en" : "th");
const locale = () => (lang() === "en" ? "en-GB" : "th-TH");
const timeStr = () => new Date().toLocaleTimeString(locale(), { hour: "2-digit", minute: "2-digit" });
const dateStr = () => new Date().toLocaleDateString(locale(), { weekday: "long", day: "numeric", month: "long" });
const F = (w, size, fam = "Anuphan") => `${w} ${size}px ${fam}, system-ui, sans-serif`;

function rr(g, x, y, w, h, r) {
  g.beginPath();
  if (g.roundRect) { g.roundRect(x, y, w, h, r); return; }
  const k = Array.isArray(r) ? r[0] : r;
  g.moveTo(x + k, y); g.arcTo(x + w, y, x + w, y + h, k); g.arcTo(x + w, y + h, x, y + h, k); g.arcTo(x, y + h, x, y, k); g.arcTo(x, y, x + w, y, k); g.closePath();
}

function makeCanvas() { const c = document.createElement("canvas"); c.width = CW; c.height = CH; return c; }

// Dusk at sea, the same scene as Xenion's first wallpaper: twilight sky, a low sun, a schooner, rows of swell.
function paintWall() {
  const c = makeCanvas(), g = c.getContext("2d"), hz = CH * 0.66;
  let s = 11; const rnd = () => ((s = (s * 16807) % 2147483647) - 1) / 2147483646;
  let gr = g.createLinearGradient(0, 0, 0, hz);
  gr.addColorStop(0, "#17152A"); gr.addColorStop(0.42, "#4F4870"); gr.addColorStop(0.78, "#B88F9F"); gr.addColorStop(1, "#F2C9A0");
  g.fillStyle = gr; g.fillRect(0, 0, CW, hz + 2);
  for (let i = 0; i < 170; i++) {
    const x = rnd() * CW, y = rnd() * hz * 0.5, r = rnd() * 1.5 + 0.3;
    g.fillStyle = `rgba(255,250,235,${((0.25 + rnd() * 0.6) * (1 - y / (hz * 0.5))).toFixed(3)})`;
    g.beginPath(); g.arc(x, y, r, 0, 7); g.fill();
  }
  const sx = CW * 0.68, sy = hz - 8;
  gr = g.createRadialGradient(sx, sy, 0, sx, sy, CW * 0.8);
  gr.addColorStop(0, "rgba(255,232,180,1)"); gr.addColorStop(0.06, "rgba(255,214,160,.8)"); gr.addColorStop(0.25, "rgba(240,170,150,.25)"); gr.addColorStop(1, "rgba(0,0,0,0)");
  g.fillStyle = gr; g.fillRect(0, 0, CW, hz);
  g.filter = "blur(16px)";
  for (const [x, y, w, h, a] of [[0.2, 0.33, 0.55, 0.022, 0.28], [0.75, 0.27, 0.6, 0.018, 0.22], [0.45, 0.43, 0.8, 0.016, 0.35], [0.9, 0.48, 0.45, 0.012, 0.3]]) {
    g.fillStyle = `rgba(255,205,190,${a})`; g.beginPath(); g.ellipse(x * CW, y * CH, (w * CW) / 2, h * CH, 0, 0, 7); g.fill();
  }
  g.filter = "none";
  gr = g.createLinearGradient(0, hz, 0, CH);
  gr.addColorStop(0, "#857C9A"); gr.addColorStop(0.18, "#434A69"); gr.addColorStop(1, "#0B0E17");
  g.fillStyle = gr; g.fillRect(0, hz, CW, CH - hz);
  for (let i = 0; i < 110; i++) {
    const t = i / 110, y = hz + 3 + Math.pow(t, 1.7) * (CH - hz) * 0.85, w = 16 + t * 240 * rnd(), x = sx + (rnd() - 0.5) * (24 + t * 220);
    g.fillStyle = `rgba(255,222,175,${(0.55 * (1 - t)).toFixed(3)})`; g.fillRect(x - w / 2, y, w, 1.5 + t * 3);
  }
  for (let i = 0; i < 64; i++) {
    const t = i / 64, y = hz + Math.pow(t, 1.8) * (CH - hz);
    g.strokeStyle = `rgba(205,212,240,${(0.05 + 0.1 * t).toFixed(3)})`; g.lineWidth = 1 + t * 2; g.beginPath();
    for (let x = 0; x <= CW; x += 12) { const yy = y + Math.sin(x * 0.02 * (1.5 - t) + i * 1.7) * (2 + t * 8); x ? g.lineTo(x, yy) : g.moveTo(x, yy); }
    g.stroke();
  }
  ship(g, CW * 0.3, hz + 6, 110);
  return c;
}
function ship(g, x, y, s) {
  g.save(); g.translate(x, y);
  g.fillStyle = "rgba(28,24,42,.9)";
  g.beginPath(); g.moveTo(-s * 0.55, -s * 0.08); g.lineTo(s * 0.62, -s * 0.08); g.lineTo(s * 0.45, s * 0.04); g.lineTo(-s * 0.45, s * 0.04); g.closePath(); g.fill();
  g.fillRect(-s * 0.22, -s * 0.76, 2.5, s * 0.68); g.fillRect(s * 0.12, -s * 0.92, 2.5, s * 0.84);
  g.fillStyle = "rgba(246,232,214,.9)";
  const sail = (mx, top, w, h) => { g.beginPath(); g.moveTo(mx - w * 0.5, top); g.quadraticCurveTo(mx, top + h * 0.08, mx + w * 0.5, top); g.lineTo(mx + w * 0.45, top + h); g.quadraticCurveTo(mx, top + h * 0.92, mx - w * 0.45, top + h); g.closePath(); g.fill(); };
  sail(-s * 0.22, -s * 0.7, s * 0.28, s * 0.55); sail(s * 0.12, -s * 0.86, s * 0.32, s * 0.69);
  g.beginPath(); g.moveTo(s * 0.15, -s * 0.84); g.lineTo(s * 0.62, -s * 0.12); g.lineTo(s * 0.17, -s * 0.12); g.closePath(); g.fill();
  g.restore();
}

let WALL, WALL_SOFT, APP_ICON;
// Liquid Glass in 2D: the wallpaper under the panel, magnified a little like a lens, lit from above, with a bright rim.
function glass(g, x, y, w, h, r, o = {}) {
  const src = o.src || WALL, k = o.zoom || 1.07, cx = x + w / 2, cy = y + h / 2;
  g.save(); rr(g, x, y, w, h, r); g.clip();
  g.translate(cx, cy); g.scale(k, k); g.translate(-cx, -cy); g.drawImage(src, 0, 0);
  g.setTransform(1, 0, 0, 1, 0, 0);
  g.fillStyle = o.tint || "rgba(255,255,255,.12)"; g.fillRect(x, y, w, h);
  const hl = g.createLinearGradient(0, y, 0, y + h);
  hl.addColorStop(0, "rgba(255,255,255,.24)"); hl.addColorStop(0.32, "rgba(255,255,255,.03)"); hl.addColorStop(1, "rgba(255,255,255,.08)");
  g.fillStyle = hl; g.fillRect(x, y, w, h);
  g.restore();
  g.save(); rr(g, x + 1, y + 1, w - 2, h - 2, r);
  const st = g.createLinearGradient(x, y, x + w * 0.4, y + h);
  st.addColorStop(0, "rgba(255,255,255,.8)"); st.addColorStop(0.5, "rgba(255,255,255,.1)"); st.addColorStop(1, "rgba(255,255,255,.38)");
  g.strokeStyle = st; g.lineWidth = 2; g.stroke(); g.restore();
}
function glyph(g, cx, cy, s, key, color, lw = 1.7) {
  g.save(); g.translate(cx - s / 2, cy - s / 2); g.scale(s / 24, s / 24);
  g.strokeStyle = color; g.fillStyle = color; g.lineWidth = lw; g.lineCap = "round"; g.lineJoin = "round";
  key === "play" ? g.fill(PATHS[key]) : g.stroke(PATHS[key]); g.restore();
}
function shapeR(shape, s) {
  return { circle: s / 2, squircle: s * 0.3, square: s * 0.14, tear: [s / 2, s / 2, s * 0.1, s / 2], pebble: [s * 0.5, s * 0.2, s * 0.5, s * 0.2] }[shape] ?? s * 0.3;
}
function icon(g, cx, cy, s, key, k = 0, shape = "squircle", style = "glass", src) {
  const x = cx - s / 2, y = cy - s / 2, r = shapeR(shape, s);
  let ink = "#fff";
  if (style === "glass") glass(g, x, y, s, s, r, { tint: TINTS[k % TINTS.length], src, zoom: 1.12 });
  else if (style === "mono") { g.fillStyle = "#F3EFE7"; rr(g, x, y, s, s, r); g.fill(); ink = "#15131A"; }
  else {
    const [a, b] = ORIGINAL[k % ORIGINAL.length], gr = g.createLinearGradient(x, y, x + s, y + s);
    gr.addColorStop(0, a); gr.addColorStop(1, b); g.fillStyle = gr; rr(g, x, y, s, s, r); g.fill();
    g.save(); rr(g, x, y, s, s, r); g.clip(); const hl = g.createLinearGradient(0, y, 0, y + s); hl.addColorStop(0, "rgba(255,255,255,.3)"); hl.addColorStop(0.5, "rgba(255,255,255,0)"); g.fillStyle = hl; g.fillRect(x, y, s, s); g.restore();
  }
  glyph(g, cx, cy, s * 0.5, key, ink, 1.8);
}
function label(g, text, x, y, size = 24, align = "center", alpha = 1, weight = 500) {
  g.save(); g.font = F(weight, size); g.textAlign = align; g.textBaseline = "middle";
  g.shadowColor = "rgba(0,0,0,.35)"; g.shadowBlur = 10; g.fillStyle = `rgba(255,255,255,${alpha})`; g.fillText(text, x, y); g.restore();
}
function status(g) {
  label(g, timeStr(), 64, 54, 28, "left", 1, 600);
  g.fillStyle = "#000"; rr(g, CW / 2 - 72, 30, 144, 46, 23); g.fill();
  g.fillStyle = "#fff";
  for (let i = 0; i < 4; i++) { rr(g, CW - 196 + i * 12, 64 - 10 - i * 6, 8, 10 + i * 6, 2); g.fill(); }
  g.strokeStyle = "#fff"; g.lineWidth = 2.5; rr(g, CW - 122, 41, 50, 26, 8); g.stroke();
  rr(g, CW - 117, 46, 34, 16, 4); g.fill(); rr(g, CW - 69, 49, 4, 10, 2); g.fill();
}
function homeBar(g) { g.fillStyle = "rgba(255,255,255,.85)"; rr(g, CW / 2 - 84, CH - 34, 168, 8, 4); g.fill(); }
function dots(g, y) { [0, 1, 2].forEach(i => { g.fillStyle = i ? "rgba(255,255,255,.4)" : "#fff"; g.beginPath(); g.arc(CW / 2 - 26 + i * 26, y, 7, 0, 7); g.fill(); }); }
function dock(g, keys) { glass(g, 36, 1340, 648, 176, 64); keys.forEach((k, i) => icon(g, 36 + 81 + i * 162, 1428, 116, k, i + 2)); }

const SCREENS = {
  home(g, L) {
    g.drawImage(WALL, 0, 0); status(g);
    glass(g, 48, 120, 624, 290, 56);
    g.save(); g.fillStyle = "#fff"; g.shadowColor = "rgba(0,0,0,.25)"; g.shadowBlur = 20; g.font = F(600, 150, "Trirong"); g.textBaseline = "alphabetic"; g.fillText(timeStr(), 84, 300); g.restore();
    label(g, dateStr(), 90, 362, 30, "left", 0.88);
    glass(g, 48, 440, 624, 96, 48);
    glyph(g, 104, 488, 40, "search", "#fff"); label(g, L.search, 140, 490, 29, "left", 0.88);
    const apps = [["phone", "Phone"], ["msg", "Messages"], ["camera", "Camera"], ["photos", "Photos"], ["maps", "Maps"], ["music", "Music"], ["mail", "Mail"], ["settings", "Settings"]];
    apps.forEach(([k, name], i) => { const cx = 126 + (i % 4) * 156, cy = 672 + Math.floor(i / 4) * 210; icon(g, cx, cy, 116, k, i); label(g, name, cx, cy + 88, 23); });
    dots(g, 1270); dock(g, ["phone", "msg", "globe", "camera"]); homeBar(g);
  },
  drawer(g, L) {
    g.drawImage(WALL_SOFT, 0, 0); g.fillStyle = "rgba(12,12,24,.4)"; g.fillRect(0, 0, CW, CH); status(g);
    glass(g, 48, 116, 624, 96, 48, { src: WALL_SOFT });
    glyph(g, 104, 164, 40, "search", "#fff"); label(g, L.findApps, 140, 166, 29, "left", 0.88);
    [[L.social, ["msg", "chat", "phone", "mail"]], [L.tools, ["calendar", "calc", "clock", "folder"]], [L.media, ["photos", "camera", "video", "music"]], [L.work, ["doc", "mail", "calendar", "globe"]]].forEach(([title, keys], j) => {
      const y = 282 + j * 290;
      label(g, title, 64, y, 28, "left", 0.95, 600);
      glass(g, 48, y + 30, 624, 200, 46, { src: WALL_SOFT, tint: "rgba(255,255,255,.08)" });
      keys.forEach((k, i) => icon(g, 126 + i * 156, y + 130, 104, k, i + j, "squircle", "glass", WALL_SOFT));
    });
    homeBar(g);
  },
  widgets(g, L) {
    g.drawImage(WALL, 0, 0); status(g);
    glass(g, 48, 120, 300, 300, 56);
    g.lineCap = "round"; g.lineWidth = 16;
    g.strokeStyle = "rgba(255,255,255,.22)"; g.beginPath(); g.arc(198, 250, 82, 0, 7); g.stroke();
    const arc = g.createLinearGradient(110, 160, 290, 340); arc.addColorStop(0, "#F2DDA6"); arc.addColorStop(1, "#D8B46A");
    g.strokeStyle = arc; g.beginPath(); g.arc(198, 250, 82, -Math.PI / 2, -Math.PI / 2 + Math.PI * 2 * 0.82); g.stroke();
    label(g, "82%", 198, 252, 46, "center", 1, 600); label(g, L.battery, 198, 380, 25, "center", 0.85);
    glass(g, 372, 120, 300, 300, 56);
    g.fillStyle = "#F6EBD8"; PET.forEach((row, ry) => [...row].forEach((ch, rx) => { if (ch === "#") g.fillRect(412 + rx * 20, 158 + ry * 20, 20.5, 20.5); }));
    label(g, "Termi", 522, 380, 25, "center", 0.85);
    glass(g, 48, 450, 624, 200, 48, { tint: "rgba(255,236,200,.14)" });
    label(g, L.note, 88, 510, 24, "left", 0.7, 600); label(g, L.noteText, 88, 572, 33, "left", 1, 500);
    // analog clock
    glass(g, 48, 680, 300, 300, 150);
    const now = new Date(), cx = 198, cy = 830;
    for (let i = 0; i < 12; i++) { const a = (i / 12) * Math.PI * 2; g.strokeStyle = i % 3 ? "rgba(255,255,255,.45)" : "#fff"; g.lineWidth = i % 3 ? 3 : 5; g.beginPath(); g.moveTo(cx + Math.sin(a) * 112, cy - Math.cos(a) * 112); g.lineTo(cx + Math.sin(a) * 126, cy - Math.cos(a) * 126); g.stroke(); }
    const hand = (a, len, w, c) => { g.strokeStyle = c; g.lineWidth = w; g.beginPath(); g.moveTo(cx, cy); g.lineTo(cx + Math.sin(a) * len, cy - Math.cos(a) * len); g.stroke(); };
    hand(((now.getHours() % 12) + now.getMinutes() / 60) / 12 * Math.PI * 2, 62, 9, "#fff");
    hand(now.getMinutes() / 60 * Math.PI * 2, 96, 6, "#fff");
    hand(now.getSeconds() / 60 * Math.PI * 2, 104, 3, "#E9C987");
    g.fillStyle = "#E9C987"; g.beginPath(); g.arc(cx, cy, 8, 0, 7); g.fill();
    // music
    glass(g, 372, 680, 300, 300, 56);
    const cov = g.createLinearGradient(404, 712, 484, 792); cov.addColorStop(0, "#F2C9A0"); cov.addColorStop(1, "#4F4870");
    g.fillStyle = cov; rr(g, 404, 712, 84, 84, 18); g.fill();
    label(g, L.playing, 506, 740, 22, "left", 0.7); label(g, "Xenion", 506, 774, 27, "left", 1, 600);
    for (let i = 0; i < 18; i++) { const h = 10 + Math.abs(Math.sin(i * 1.7) * 34); g.fillStyle = i < 8 ? "#F2DDA6" : "rgba(255,255,255,.4)"; rr(g, 404 + i * 14.5, 864 - h / 2, 8, h, 4); g.fill(); }
    glyph(g, 444, 936, 34, "prev", "#fff", 2); glyph(g, 522, 936, 40, "play", "#fff"); glyph(g, 600, 936, 34, "next", "#fff", 2);
    // week
    glass(g, 48, 1010, 624, 200, 48);
    const d0 = new Date(); d0.setDate(d0.getDate() - ((d0.getDay() + 6) % 7));
    for (let i = 0; i < 7; i++) {
      const d = new Date(d0); d.setDate(d0.getDate() + i); const x = 104 + i * 85.3, today = d.toDateString() === new Date().toDateString();
      label(g, d.toLocaleDateString(locale(), { weekday: "narrow" }), x, 1066, 22, "center", 0.65);
      if (today) { g.fillStyle = "#E9C987"; g.beginPath(); g.arc(x, 1140, 32, 0, 7); g.fill(); }
      g.save(); g.font = F(600, 28); g.textAlign = "center"; g.textBaseline = "middle"; g.fillStyle = today ? "#17130B" : "#fff"; g.fillText(String(d.getDate()), x, 1141); g.restore();
    }
    dots(g, 1270); dock(g, ["phone", "msg", "globe", "camera"]); homeBar(g);
  },
  icons(g, L) {
    g.drawImage(WALL, 0, 0); g.fillStyle = "rgba(10,10,22,.3)"; g.fillRect(0, 0, CW, CH); status(g);
    label(g, L.shapes, CW / 2, 160, 32, "center", 1, 600);
    glass(g, 48, 210, 624, 88, 44);
    g.fillStyle = "rgba(255,255,255,.92)"; rr(g, 56, 218, 200, 72, 36); g.fill();
    L.styles.forEach((s, i) => { g.save(); g.font = F(600, 26); g.textAlign = "center"; g.textBaseline = "middle"; g.fillStyle = i ? "rgba(255,255,255,.85)" : "#15131A"; g.fillText(s, 156 + i * 204, 255); g.restore(); });
    const rows = [["circle", "glass"], ["squircle", "mono"], ["square", "original"], ["tear", "glass"], ["pebble", "original"]];
    const keys = [["phone", "msg", "camera", "photos"], ["maps", "music", "mail", "settings"], ["globe", "calendar", "clock", "folder"], ["doc", "video", "calc", "chat"], ["music", "camera", "mail", "globe"]];
    rows.forEach(([shape, style], j) => keys[j].forEach((k, i) => icon(g, 126 + i * 156, 400 + j * 178, 112, k, i + j, shape, style)));
    homeBar(g);
  },
  wall(g, L) {
    g.drawImage(WALL, 0, 0); status(g);
    label(g, dateStr(), CW / 2, 228, 30, "center", 0.9);
    g.save(); g.font = F(600, 190, "Trirong"); g.textAlign = "center"; g.textBaseline = "alphabetic"; g.fillStyle = "rgba(255,255,255,.95)"; g.shadowColor = "rgba(0,0,0,.25)"; g.shadowBlur = 30; g.fillText(timeStr(), CW / 2, 430); g.restore();
    label(g, L.swipe, CW / 2, CH - 110, 25, "center", 0.7);
    homeBar(g);
  },
  update(g, L) {
    SCREENS.home(g, L);
    g.fillStyle = "rgba(0,0,0,.3)"; g.fillRect(0, 0, CW, CH);
    glass(g, 36, 104, 648, 214, 48, { tint: "rgba(255,255,255,.2)" });
    if (APP_ICON) { g.save(); rr(g, 70, 140, 84, 84, 22); g.clip(); g.drawImage(APP_ICON, 70, 140, 84, 84); g.restore(); }
    label(g, "Xenion", 176, 162, 30, "left", 1, 600);
    label(g, L.update, 176, 204, 24, "left", 0.9);
    g.fillStyle = "rgba(255,255,255,.2)"; rr(g, 176, 248, 468, 10, 5); g.fill();
    const pg = g.createLinearGradient(176, 0, 476, 0); pg.addColorStop(0, "#F2DDA6"); pg.addColorStop(1, "#D8B46A");
    g.fillStyle = pg; rr(g, 176, 248, 468 * 0.64, 10, 5); g.fill();
    label(g, L.downloading + " · 64%", 176, 286, 21, "left", 0.7);
  },
};

function drawScreen(c, name) {
  const g = c.getContext("2d");
  g.setTransform(1, 0, 0, 1, 0, 0); g.clearRect(0, 0, CW, CH);
  g.textAlign = "left"; g.textBaseline = "alphabetic"; g.filter = "none"; g.shadowBlur = 0;
  SCREENS[name](g, STR[lang()]);
}

// ── Scene helpers ────────────────────────────────────────────────────────────────────────────────────────────
function rrect(w, h, r) {
  const s = new THREE.Shape(), x = -w / 2, y = -h / 2;
  s.moveTo(x + r, y); s.lineTo(x + w - r, y); s.quadraticCurveTo(x + w, y, x + w, y + r);
  s.lineTo(x + w, y + h - r); s.quadraticCurveTo(x + w, y + h, x + w - r, y + h);
  s.lineTo(x + r, y + h); s.quadraticCurveTo(x, y + h, x, y + h - r);
  s.lineTo(x, y + r); s.quadraticCurveTo(x, y, x + r, y);
  return s;
}
function slab(w, h, r, depth, bevel, segs = 8) {
  const g = new THREE.ExtrudeGeometry(rrect(w - bevel * 2, h - bevel * 2, Math.max(0.01, r - bevel)), { depth, bevelEnabled: true, bevelThickness: bevel, bevelSize: bevel, bevelSegments: segs, curveSegments: 40 });
  g.center(); return g;
}
function shapePlane(w, h, r) {
  const g = new THREE.ShapeGeometry(rrect(w, h, r), 40), pos = g.attributes.position, uv = g.attributes.uv;
  for (let i = 0; i < pos.count; i++) uv.setXY(i, pos.getX(i) / w + 0.5, pos.getY(i) / h + 0.5);
  return g;
}

// A studio to reflect: a soft box overhead, a warm strip on the right, a cool one on the left, a lavender glow behind.
function studio(renderer) {
  const env = new THREE.Scene();
  env.add(new THREE.Mesh(new THREE.BoxGeometry(24, 24, 24), new THREE.MeshBasicMaterial({ color: 0x08080c, side: THREE.BackSide })));
  const panel = (w, h, color, k, pos) => {
    const m = new THREE.Mesh(new THREE.PlaneGeometry(w, h), new THREE.MeshBasicMaterial({ color: new THREE.Color(color).multiplyScalar(k), side: THREE.DoubleSide }));
    m.position.set(...pos); m.lookAt(0, 0, 0); env.add(m);
  };
  panel(9, 3, 0xffffff, 2.6, [0, 8, 3]);
  panel(2.2, 12, 0xffd39a, 3.6, [9, 0, 2]);
  panel(2.2, 12, 0x9fb2ff, 2.4, [-9, 1, 1]);
  panel(12, 2, 0xffe4c0, 1.2, [0, -7, 4]);
  panel(7, 7, 0xc6b5ff, 1.0, [0, 0, -10]);
  panel(3, 3, 0xffffff, 4, [5, 4, 8]);
  const pm = new THREE.PMREMGenerator(renderer), tex = pm.fromScene(env, 0.03).texture;
  pm.dispose(); return tex;
}

function radialTexture(stops, size = 256) {
  const c = document.createElement("canvas"); c.width = c.height = size;
  const g = c.getContext("2d"), gr = g.createRadialGradient(size / 2, size / 2, 0, size / 2, size / 2, size / 2);
  stops.forEach(([o, col]) => gr.addColorStop(o, col)); g.fillStyle = gr; g.fillRect(0, 0, size, size);
  const t = new THREE.CanvasTexture(c); t.colorSpace = THREE.SRGBColorSpace; return t;
}
function glyphTexture(key) {
  const c = document.createElement("canvas"); c.width = c.height = 256;
  const g = c.getContext("2d"); glyph(g, 128, 128, 200, key, "#F2DDA6", 1.4);
  const t = new THREE.CanvasTexture(c); t.colorSpace = THREE.SRGBColorSpace; return t;
}

// Poses, desktop first. ry keeps climbing toward the end so the phone turns a full circle before the finale.
const POSES = {
  hero: { x: 0, y: -0.04, z: 0, rx: 0.1, ry: -0.42, rz: 0.08, s: 1, fx: 1, screen: "home" },
  intro: { x: 0, y: -0.05, z: -2.4, rx: 0.2, ry: 0.55, rz: -0.06, s: 0.9, fx: 0.6, screen: "wall" },
  c1: { x: 1.3, y: 0, z: 0, rx: 0.04, ry: -0.55, rz: 0.04, s: 1.02, fx: 0.5, screen: "home" },
  c2: { x: -1.3, y: 0, z: 0, rx: 0.06, ry: 0.55, rz: -0.04, s: 1.02, fx: 0.5, screen: "drawer" },
  c3: { x: 1.3, y: 0, z: 0, rx: -0.1, ry: -0.32, rz: 0.03, s: 1.02, fx: 0.5, screen: "widgets" },
  c4: { x: -1.3, y: 0, z: 0, rx: 0.05, ry: 0.42, rz: -0.05, s: 1.02, fx: 0.5, screen: "icons" },
  c5: { x: 1.25, y: 0, z: 0, rx: 0.08, ry: -0.7, rz: 0.05, s: 1.02, fx: 0.5, screen: "wall" },
  c6: { x: -1.25, y: 0, z: 0, rx: 0.04, ry: 0.32, rz: -0.03, s: 1.02, fx: 0.5, screen: "update" },
  away: { x: 0.6, y: 3.8, z: -1.5, rx: -0.6, ry: 3.4, rz: 0.4, s: 0.8, fx: 0, screen: "update" },
  final: { x: 1.25, y: 0, z: 0, rx: 0.08, ry: Math.PI * 2 - 0.55, rz: 0.05, s: 1, fx: 1, screen: "home" },
  end: { x: 1.25, y: -4, z: -1, rx: 0.5, ry: Math.PI * 2 + 0.4, rz: -0.1, s: 0.8, fx: 0, screen: "home" },
};
const KEYS = ["x", "y", "z", "rx", "ry", "rz", "s", "fx"];
function adapt(name, p) {
  if (!narrowQ.matches) return p;
  const q = { ...p, x: 0 };
  if (name === "hero") Object.assign(q, { y: 0.42, s: 0.62 });
  else if (name === "intro") q.s = 0.7;
  else if (name === "final") Object.assign(q, { y: 0.62, s: 0.6 });
  else if (/^c\d/.test(name)) Object.assign(q, { y: 0.6, s: 0.62, ry: p.ry * 0.7 });
  return q;
}

async function main() {
  const DPR = Math.min(devicePixelRatio || 1, lite ? 1.5 : 2);
  renderer.setPixelRatio(DPR);
  renderer.outputColorSpace = THREE.SRGBColorSpace;
  renderer.toneMapping = THREE.ACESFilmicToneMapping;
  renderer.toneMappingExposure = 1.0;
  renderer.setClearColor(0x000000, 0);

  // Fonts first, so the screen is painted with the page's typefaces.
  const fontsReady = document.fonts ? Promise.all([
    document.fonts.load("600 150px Trirong", "0123456789:"), document.fonts.load("500 30px Anuphan", "กขAa"), document.fonts.load("600 30px Anuphan", "กขAa"),
  ]).catch(() => {}) : Promise.resolve();
  const iconReady = new Promise(res => { const im = new Image(); im.onload = () => { APP_ICON = im; res(); }; im.onerror = res; im.src = "assets/icon.png"; });
  await Promise.race([Promise.all([fontsReady, iconReady]), new Promise(r => setTimeout(r, 2500))]);

  WALL = paintWall();
  WALL_SOFT = makeCanvas(); { const g = WALL_SOFT.getContext("2d"); g.filter = "blur(26px)"; g.drawImage(WALL, -40, -40, CW + 80, CH + 80); g.filter = "none"; }

  const scene = new THREE.Scene();
  const camera = new THREE.PerspectiveCamera(30, 1, 0.1, 60);
  camera.position.set(0, 0, 7.2);
  scene.environment = studio(renderer);

  const key = new THREE.DirectionalLight(0xfff0da, 1.5); key.position.set(3, 4, 5); scene.add(key);
  const rimCool = new THREE.DirectionalLight(0x93a6ff, 2.2); rimCool.position.set(-4, 2, -3); scene.add(rimCool);
  const rimWarm = new THREE.DirectionalLight(0xffb46b, 1.8); rimWarm.position.set(4, -1.5, -3); scene.add(rimWarm);
  const torch = new THREE.PointLight(0xffe2b0, 3, 9, 2); torch.position.set(0, 0, 3); scene.add(torch);

  // ── Phone ──
  const rig = new THREE.Group(), phone = new THREE.Group();
  rig.add(phone); scene.add(rig);
  const W = 1, H = 2.08, D = 0.13;
  const frame = new THREE.MeshPhysicalMaterial({ color: 0xcdb183, metalness: 1, roughness: 0.24, clearcoat: 0.5, clearcoatRoughness: 0.18 });
  const blackGlass = new THREE.MeshPhysicalMaterial({ color: 0x050507, metalness: 0, roughness: 0.06, clearcoat: 1, clearcoatRoughness: 0.03 });
  const backGlass = new THREE.MeshPhysicalMaterial({ color: 0x2a2633, metalness: 0.2, roughness: 0.32, clearcoat: 1, clearcoatRoughness: 0.08, sheen: 1, sheenColor: new THREE.Color(0xd8b46a), sheenRoughness: 0.5 });
  const body = new THREE.Mesh(slab(W, H, 0.19, D - 0.07, 0.035, 10), [blackGlass, frame]);
  phone.add(body);
  // back plate (frosted, warm sheen) just behind the back face
  const back = new THREE.Mesh(shapePlane(W - 0.075, H - 0.075, 0.16), backGlass);
  back.position.z = -D / 2 - 0.0012; back.rotation.y = Math.PI; phone.add(back);

  const texA = new THREE.CanvasTexture(makeCanvas()), texB = new THREE.CanvasTexture(makeCanvas());
  const aniso = renderer.capabilities.getMaxAnisotropy();
  [texA, texB].forEach(t => { t.colorSpace = THREE.SRGBColorSpace; t.anisotropy = Math.min(8, aniso); });
  const screenMat = new THREE.ShaderMaterial({
    uniforms: { a: { value: texA }, b: { value: texB }, p: { value: 0 }, bright: { value: 1 } },
    vertexShader: "varying vec2 vUv; void main(){ vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }",
    fragmentShader: `
      varying vec2 vUv; uniform sampler2D a, b; uniform float p, bright;
      void main(){
        vec3 ca = texture2D(a, vUv).rgb, cb = texture2D(b, vUv).rgb;
        float d = (1.0 - vUv.y) + (vUv.x - 0.5) * 0.25;
        float f = p * 1.5 - 0.15;
        float w = 1.0 - smoothstep(f - 0.12, f, d);
        vec3 col = mix(ca, cb, w);
        float g = (1.0 - smoothstep(0.0, 0.09, abs(d - f + 0.04))) * step(0.001, p) * step(p, 0.999);
        col += vec3(1.0, 0.86, 0.6) * g * 0.6;
        gl_FragColor = vec4(col * bright, 1.0);
        #include <colorspace_fragment>
      }`,
    toneMapped: false,
  });
  const screen = new THREE.Mesh(shapePlane(SW, SH, 0.15), screenMat);
  screen.position.z = D / 2 + 0.0008; phone.add(screen);
  // a clear coat over the screen that only adds reflections
  const coat = new THREE.Mesh(shapePlane(SW, SH, 0.15), new THREE.MeshPhysicalMaterial({ color: 0x000000, roughness: 0.22, metalness: 0, transparent: true, blending: THREE.AdditiveBlending, depthWrite: false }));
  coat.position.z = D / 2 + 0.0016; phone.add(coat);

  // camera island, lenses with gold rings, side keys, logo on the back
  const island = new THREE.Mesh(slab(0.4, 0.4, 0.12, 0.012, 0.012, 6), [blackGlass, frame]);
  island.position.set(-0.24, 0.73, -D / 2 - 0.012); phone.add(island);
  const lensGeo = new THREE.CylinderGeometry(0.068, 0.068, 0.03, 48), ringGeo = new THREE.TorusGeometry(0.072, 0.008, 12, 48);
  const lensMat = new THREE.MeshPhysicalMaterial({ color: 0x0a0a12, metalness: 0.4, roughness: 0.05, clearcoat: 1, iridescence: 0.8, iridescenceIOR: 1.6 });
  [[-0.32, 0.81], [-0.16, 0.81], [-0.32, 0.65]].forEach(([x, y]) => {
    const l = new THREE.Mesh(lensGeo, lensMat); l.rotation.x = Math.PI / 2; l.position.set(x, y, -D / 2 - 0.035); phone.add(l);
    const r = new THREE.Mesh(ringGeo, frame); r.position.set(x, y, -D / 2 - 0.05); phone.add(r);
  });
  const keyGeo = new THREE.CapsuleGeometry(0.012, 0.16, 4, 12);
  [[W / 2 + 0.006, 0.42], [W / 2 + 0.006, 0.16], [-W / 2 - 0.006, 0.5]].forEach(([x, y], i) => {
    const k = new THREE.Mesh(i === 0 ? new THREE.CapsuleGeometry(0.012, 0.24, 4, 12) : keyGeo, frame); k.position.set(x, y, 0); phone.add(k);
  });
  if (APP_ICON) {
    const t = new THREE.Texture(APP_ICON); t.colorSpace = THREE.SRGBColorSpace; t.needsUpdate = true;
    const logo = new THREE.Mesh(new THREE.PlaneGeometry(0.2, 0.2), new THREE.MeshBasicMaterial({ map: t, transparent: true, opacity: 0.9 }));
    logo.position.set(0, -0.15, -D / 2 - 0.0025); logo.rotation.y = Math.PI; phone.add(logo);
  }

  // ── Company: aura, gold rings, glass tiles, dust ──
  const fx = new THREE.Group(); scene.add(fx);
  const aura = new THREE.Mesh(new THREE.PlaneGeometry(6, 6), new THREE.MeshBasicMaterial({ map: radialTexture([[0, "rgba(255,214,160,.55)"], [0.25, "rgba(190,170,240,.22)"], [0.6, "rgba(120,110,190,.06)"], [1, "rgba(0,0,0,0)"]]), transparent: true, blending: THREE.AdditiveBlending, depthWrite: false }));
  aura.position.z = -1.2; fx.add(aura);
  const ringMat = new THREE.MeshBasicMaterial({ color: 0xd8b46a, transparent: true, opacity: 0.55 });
  const ring1 = new THREE.Mesh(new THREE.TorusGeometry(1.7, 0.0045, 8, 220), ringMat);
  const ring2 = new THREE.Mesh(new THREE.TorusGeometry(2.15, 0.003, 8, 220), new THREE.MeshBasicMaterial({ color: 0xf2ddA6, transparent: true, opacity: 0.3 }));
  ring1.rotation.set(1.15, 0.2, 0); ring2.rotation.set(1.3, -0.35, 0.4);
  fx.add(ring1, ring2);
  const tileMat = lite
    ? new THREE.MeshPhysicalMaterial({ color: 0xffffff, metalness: 0, roughness: 0.05, transparent: true, opacity: 0.28, clearcoat: 1, iridescence: 0.6, iridescenceIOR: 1.3 })
    : new THREE.MeshPhysicalMaterial({ color: 0xffffff, metalness: 0, roughness: 0.04, transmission: 1, thickness: 0.45, ior: 1.45, clearcoat: 1, iridescence: 0.5, iridescenceIOR: 1.3, attenuationColor: new THREE.Color(0xf3dcc0), attenuationDistance: 1.8 });
  const tileGeo = slab(0.46, 0.46, 0.13, 0.04, 0.03, 6);
  const tiles = [["music", -1.05, 0.78, 0.45], ["camera", 1.0, -0.58, 0.6], ["globe", -0.8, -0.98, -0.35]].map(([k, x, y, z], i) => {
    const t = new THREE.Group(), m = new THREE.Mesh(tileGeo, tileMat);
    const gl = new THREE.Mesh(new THREE.PlaneGeometry(0.24, 0.24), new THREE.MeshBasicMaterial({ map: glyphTexture(k), transparent: true, depthWrite: false }));
    gl.position.z = 0.052; t.add(m, gl); t.position.set(x, y, z); t.userData = { x, y, z, ph: i * 2.1 }; fx.add(t); return t;
  });

  const N = lite ? 420 : 1300;
  const pos = new Float32Array(N * 3), seed = new Float32Array(N), size = new Float32Array(N);
  for (let i = 0; i < N; i++) {
    pos[i * 3] = (Math.random() - 0.5) * 14; pos[i * 3 + 1] = (Math.random() - 0.5) * 10; pos[i * 3 + 2] = -6 + Math.random() * 8;
    seed[i] = Math.random(); size[i] = 1 + Math.random() * 3.2;
  }
  const dustGeo = new THREE.BufferGeometry();
  dustGeo.setAttribute("position", new THREE.BufferAttribute(pos, 3));
  dustGeo.setAttribute("aSeed", new THREE.BufferAttribute(seed, 1));
  dustGeo.setAttribute("aSize", new THREE.BufferAttribute(size, 1));
  const dustMat = new THREE.ShaderMaterial({
    uniforms: { uTime: { value: 0 }, uPix: { value: DPR }, uMouse: { value: new THREE.Vector2() }, uScroll: { value: 0 } },
    vertexShader: `
      uniform float uTime, uPix, uScroll; uniform vec2 uMouse;
      attribute float aSeed, aSize; varying float vA; varying float vHue;
      void main(){
        vec3 p = position;
        p.y = mod(p.y + uTime * 0.05 * (0.4 + aSeed) + uScroll * (0.2 + aSeed * 0.5) + 5.0, 10.0) - 5.0;
        p.x += sin(uTime * 0.3 + aSeed * 6.283) * 0.15;
        p.xy += uMouse * (p.z + 6.0) * 0.04;
        vec4 mv = modelViewMatrix * vec4(p, 1.0);
        gl_Position = projectionMatrix * mv;
        gl_PointSize = aSize * uPix * (6.0 / -mv.z);
        vA = 0.2 + 0.8 * (0.5 + 0.5 * sin(uTime * (0.6 + aSeed) + aSeed * 40.0));
        vHue = aSeed;
      }`,
    fragmentShader: `
      varying float vA; varying float vHue;
      void main(){
        float d = length(gl_PointCoord - 0.5);
        float a = smoothstep(0.5, 0.0, d);
        vec3 c = mix(vec3(1.0, 0.84, 0.55), vec3(0.86, 0.86, 1.0), step(0.6, vHue));
        gl_FragColor = vec4(c, a * vA * 0.75);
      }`,
    transparent: true, depthWrite: false, blending: THREE.AdditiveBlending,
  });
  scene.add(new THREE.Points(dustGeo, dustMat));

  // ── Screen switching: paint the next screen into the spare canvas, then sweep a line of light across ──
  let current = "", pending = null, sweep = -1;
  function show(name) {
    if (name === current) { pending = null; return; }
    if (sweep >= 0) { pending = name; return; }
    if (!current || still) {
      drawScreen(screenMat.uniforms.a.value.image, name); screenMat.uniforms.a.value.needsUpdate = true; current = name; needs = true; return;
    }
    const next = screenMat.uniforms.a.value === texA ? texB : texA;
    drawScreen(next.image, name); next.needsUpdate = true;
    screenMat.uniforms.b.value = next; screenMat.uniforms.p.value = 0; sweep = 0; current = name;
  }
  function repaint() { if (!current) return; const t = screenMat.uniforms.a.value; drawScreen(t.image, current); t.needsUpdate = true; needs = true; }
  addEventListener("xe:lang", repaint);
  setInterval(() => { if (sweep < 0) repaint(); }, 20000);

  // ── Anchors: the scroll position at which each section sits mid-screen ──
  let anchors = [];
  const sections = [...document.querySelectorAll("[data-pose]")];
  function measure() {
    anchors = sections.map(el => { const r = el.getBoundingClientRect(); return { y: r.top + scrollY + r.height / 2 - innerHeight / 2, name: el.dataset.pose }; }).sort((a, b) => a.y - b.y);
  }
  const smooth = t => { t = Math.min(1, Math.max(0, (t - 0.12) / 0.76)); return t * t * t * (t * (t * 6 - 15) + 10); };
  function target(y) {
    const out = {};
    if (!anchors.length) return { ...adapt("hero", POSES.hero), screen: "home" };
    let i = 0;
    while (i < anchors.length - 1 && y > anchors[i + 1].y) i++;
    const A = anchors[i], B = anchors[Math.min(i + 1, anchors.length - 1)];
    const pa = adapt(A.name, POSES[A.name]), pb = adapt(B.name, POSES[B.name]);
    const raw = B === A || y <= A.y ? 0 : Math.min(1, (y - A.y) / (B.y - A.y || 1));
    const t = still ? Math.round(raw) : smooth(raw);
    KEYS.forEach(k => (out[k] = pa[k] + (pb[k] - pa[k]) * t));
    out.screen = raw < 0.5 ? pa.screen : pb.screen;
    return out;
  }

  // ── Input ──
  const mouse = new THREE.Vector2(), mTarget = new THREE.Vector2();
  if (!still) {
    if (fine) addEventListener("pointermove", e => mTarget.set((e.clientX / innerWidth) * 2 - 1, (e.clientY / innerHeight) * 2 - 1), { passive: true });
    else addEventListener("deviceorientation", e => {
      if (e.gamma == null) return;
      mTarget.set(Math.max(-1, Math.min(1, e.gamma / 30)), Math.max(-1, Math.min(1, (e.beta - 45) / 30)));
    }, { passive: true });
  }

  // ── Size ──
  let needs = true;
  function resize() {
    const w = canvas.clientWidth || innerWidth, h = canvas.clientHeight || innerHeight;
    renderer.setSize(w, h, false);
    camera.aspect = w / h; camera.updateProjectionMatrix();
    measure(); needs = true;
  }
  resize();
  addEventListener("resize", resize);
  narrowQ.addEventListener("change", resize);
  if ("ResizeObserver" in window) new ResizeObserver(() => { measure(); needs = true; }).observe(document.body);
  if (still) addEventListener("scroll", () => (needs = true), { passive: true });

  // ── Opening: the phone rises and turns into place once the curtain parts ──
  let intro = still ? 1 : 0, introT = -1;
  addEventListener("xe:start", () => { root.classList.add("gl-ready"); introT = performance.now(); });
  if (root.classList.contains("started")) { root.classList.add("gl-ready"); introT = performance.now(); }

  const cur = { ...adapt("hero", POSES.hero) };
  let first = true, prev = performance.now(), vTilt = 0;
  const clock = new THREE.Clock();

  show("home");
  renderer.compile(scene, camera);
  root.classList.remove("gl-off");
  dispatchEvent(new Event("scene:ready"));

  function tick(now) {
    requestAnimationFrame(tick);
    const dt = Math.min(0.05, (now - prev) / 1000); prev = now;
    const time = clock.getElapsedTime();
    const tg = target(scrollY);
    if (tg.screen !== current && !pending) show(tg.screen); else if (pending && sweep < 0) show(pending);

    if (still) {
      if (!needs) return;
      Object.assign(cur, tg); needs = false;
    } else {
      const k = first ? 1 : 1 - Math.exp(-dt * 3.2);
      KEYS.forEach(key => (cur[key] += (tg[key] - cur[key]) * k));
      first = false;
    }

    if (introT >= 0 && intro < 1) { intro = Math.min(1, (now - introT) / 2600); }
    const e = 1 - Math.pow(1 - intro, 4);

    mouse.lerp(mTarget, still ? 1 : 1 - Math.exp(-dt * 4));
    const vel = window.xeVelocity || 0;
    vTilt += (Math.max(-0.18, Math.min(0.18, vel * 0.004)) - vTilt) * (1 - Math.exp(-dt * 5));

    const bob = still ? 0 : Math.sin(time * 0.8) * 0.035;
    rig.position.set(cur.x + mouse.x * 0.06, cur.y + bob - (1 - e) * 2.8, cur.z);
    rig.scale.setScalar(cur.s * (0.7 + 0.3 * e));
    phone.rotation.set(
      cur.rx + mouse.y * 0.16 + vTilt + (still ? 0 : Math.sin(time * 0.6) * 0.02),
      cur.ry + mouse.x * 0.3 + (1 - e) * 2.6,
      cur.rz + (still ? 0 : Math.sin(time * 0.5) * 0.015)
    );

    // the company follows the phone a beat behind and fades with fx
    const fxs = Math.max(0.0001, cur.fx * e);
    fx.position.lerp(new THREE.Vector3(cur.x, cur.y, cur.z), still ? 1 : 1 - Math.exp(-dt * 2));
    fx.scale.setScalar(fxs * cur.s);
    fx.visible = cur.fx > 0.01;
    ring1.rotation.z = time * 0.08; ring2.rotation.z = -time * 0.05;
    aura.material.opacity = 0.9 + Math.sin(time * 0.7) * 0.1;
    tiles.forEach(t => {
      const u = t.userData;
      t.position.set(u.x + Math.sin(time * 0.5 + u.ph) * 0.06 - mouse.x * 0.12 * (1 + u.z), u.y + Math.cos(time * 0.6 + u.ph) * 0.08 + mouse.y * 0.1, u.z);
      t.rotation.set(Math.sin(time * 0.4 + u.ph) * 0.35 + mouse.y * 0.3, Math.cos(time * 0.3 + u.ph) * 0.5 + mouse.x * 0.4, Math.sin(time * 0.2 + u.ph) * 0.2);
    });

    torch.position.set(mouse.x * 3.2, -mouse.y * 2.2, 2.6);
    camera.position.x = mouse.x * 0.12; camera.position.y = -mouse.y * 0.08; camera.lookAt(0, 0, 0);

    dustMat.uniforms.uTime.value = still ? 0 : time;
    dustMat.uniforms.uMouse.value.copy(mouse);
    dustMat.uniforms.uScroll.value = scrollY / innerHeight;

    if (sweep >= 0) {
      sweep = Math.min(1, sweep + dt / 0.9);
      screenMat.uniforms.p.value = sweep;
      if (sweep >= 1) { screenMat.uniforms.a.value = screenMat.uniforms.b.value; screenMat.uniforms.p.value = 0; sweep = -1; }
    }
    renderer.render(scene, camera);
  }
  requestAnimationFrame(tick);
}
