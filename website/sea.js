// A painted sea at dusk, drawn in code: sky with fine rain, a bank of cumulus on the horizon, a schooner,
// and rows of waves that swell and roll at their own pace (near rows faster and taller than far ones).
// Every layer is painted once into a canvas; motion is CSS transforms only, so it stays light on phones.
(() => {
  const host = document.getElementById("sea");
  if (!host) return;
  const still = matchMedia("(prefers-reduced-motion: reduce)").matches;

  // Seeded random so the painting looks the same on every visit.
  let seed = 7;
  const rnd = () => ((seed = (seed * 16807) % 2147483647) - 1) / 2147483646;
  const lerp = (a, b, t) => a + (b - a) * t;
  const mix = (c1, c2, t) => c1.map((v, i) => Math.round(lerp(v, c2[i], t)));
  const rgb = (c, a = 1) => `rgba(${c[0]},${c[1]},${c[2]},${a})`;

  const SKY_TOP = [184, 180, 203], SKY_MID = [211, 201, 209], SKY_LOW = [233, 214, 190];
  const CLOUD = [240, 224, 196], CLOUD_SHADE = [196, 176, 168], PINK = [242, 205, 198];
  const FAR = [[160, 170, 192], [104, 118, 146]];   // crest, body of the farthest row
  const NEAR = [[220, 226, 224], [80, 100, 116]];   // crest, body of the nearest row

  function canvas(w, h, dpr) {
    const c = document.createElement("canvas");
    c.width = Math.ceil(w * dpr); c.height = Math.ceil(h * dpr);
    c.style.width = w + "px"; c.style.height = h + "px";
    const g = c.getContext("2d"); g.scale(dpr, dpr);
    return [c, g];
  }

  function paintSky(g, W, H, horizon) {
    const gr = g.createLinearGradient(0, 0, 0, horizon);
    gr.addColorStop(0, rgb(SKY_TOP)); gr.addColorStop(.6, rgb(SKY_MID)); gr.addColorStop(1, rgb(SKY_LOW));
    g.fillStyle = gr; g.fillRect(0, 0, W, horizon + 4);
    // fine rain falling from the clouds
    for (let i = 0; i < W * .7; i++) {
      const x = rnd() * W, y = rnd() * horizon * .8, l = 20 + rnd() * 90;
      g.strokeStyle = rnd() < .5 ? "rgba(255,255,255,.10)" : "rgba(120,112,140,.07)";
      g.lineWidth = .6; g.beginPath(); g.moveTo(x, y); g.lineTo(x - l * .04, y + l); g.stroke();
    }
    // two soft pink clouds high up
    const [pc, pg] = canvas(W, horizon, 1);
    [[W * .12, horizon * .06, W * .1], [W * .74, horizon * .14, W * .14]].forEach(([cx, cy, r]) => puff(pg, cx, cy, r, PINK, .7, 60));
    asciiCloud(pc, W < 700 ? 9 : 11, [176, 132, 140]);
    g.drawImage(pc, 0, 0, W, horizon);
  }

  // Clouds written over in characters: denser cloud, heavier character. The grid divides the width exactly,
  // so a cloud painted twice side by side still loops without a seam.
  function asciiCloud(c, cell, ink, yMax) {
    const g = c.getContext("2d"), w = c.width, h = c.height, cssW = parseFloat(c.style.width) || w, s = w / cssW;
    const d = g.getImageData(0, 0, w, h).data, R = " .:-=+*#%";
    const cols = Math.round(cssW / (cell * .62)), cw = cssW / cols * s, chh = cell * 1.05 * s, lim = (yMax || h / s) * s;
    g.save(); g.setTransform(1, 0, 0, 1, 0, 0); g.font = `${(cell * s).toFixed(1)}px ${MONO}`; g.textBaseline = "top";
    for (let y = 0; y + chh <= lim; y += chh) for (let x = 0; x < w - 1; x += cw) {
      const i = (Math.floor(y + chh / 2) * w + Math.floor(x + cw / 2)) * 4, a = d[i + 3] / 255;
      if (a < .22) continue;
      const k = Math.min(R.length - 1, 1 + Math.floor((a - .22) / .78 * (R.length - 1)));
      g.fillStyle = `rgba(${ink[0]},${ink[1]},${ink[2]},${(.3 + a * .45).toFixed(2)})`;
      g.fillText(R[k], x, y);
    }
    g.restore();
  }

  // A cluster of soft puffs, lit from above, flattened at [floor] if given.
  function puff(g, cx, cy, r, col, alpha, n, floor) {
    g.save();
    if (floor) { g.beginPath(); g.rect(cx - r * 4, cy - r * 4, r * 8, floor - (cy - r * 4)); g.clip(); }
    for (let i = 0; i < n; i++) {
      const a = rnd() * Math.PI, d = Math.sqrt(rnd()) * r;
      const x = cx + Math.cos(a) * d * 1.8, y = cy - Math.sin(a) * d * .55 + r * .15, rr = r * (.18 + rnd() * .3);
      const lit = .35 + (1 - (y - (cy - r)) / (r * 1.6)) * .45;
      const gr = g.createRadialGradient(x - rr * .25, y - rr * .35, rr * .05, x, y, rr);
      gr.addColorStop(0, rgb(mix(col, [255, 250, 240], Math.max(0, lit)), alpha * .75));
      gr.addColorStop(.6, rgb(col, alpha * .45)); gr.addColorStop(1, rgb(col, 0));
      g.fillStyle = gr; g.beginPath(); g.arc(x, y, rr, 0, Math.PI * 2); g.fill();
    }
    g.restore();
  }

  // The cloud bank along the horizon, painted twice side by side so it can drift forever.
  function paintCloudBank(g, W, base) {
    const clusters = [];
    for (let x = 0; x < W; x += 50 + rnd() * 90) clusters.push([x, 16 + Math.pow(rnd(), 1.8) * 60]);
    for (const off of [0, W]) {
      for (const [x, h] of clusters) puff(g, x + off, base - h * .3, h * 1.1, CLOUD_SHADE, .45, 14, base + 2);
      for (const [x, h] of clusters) puff(g, x + off, base - h * .62, h, CLOUD, .9, 40, base - 1);
    }
    // blue haze where the clouds meet the sea
    const gr = g.createLinearGradient(0, base - 10, 0, base + 18);
    gr.addColorStop(0, "rgba(150,150,182,0)"); gr.addColorStop(1, "rgba(120,128,164,.9)");
    g.fillStyle = gr; g.fillRect(0, base - 10, W * 2, 30);
  }

  // One row of waves, [periods] crests across W, painted over 2W so it can roll seamlessly.
  function paintRow(W, top, amp, depth, dpr) {
    const h = amp * 2.6 + 40, [c, g] = canvas(W * 2, h, dpr);
    const crest = mix(FAR[0], NEAR[0], depth), body = mix(FAR[1], NEAR[1], depth);
    const n = Math.max(2, Math.round(W / lerp(70, 300, depth))), k0 = Math.PI * 2 / W;
    const m = [n, Math.round(n * 1.7) || 1, Math.round(n * 2.6), Math.round(n * 4.3)], w = [.55, .25, .14, .06];
    const ph = m.map(() => rnd() * 6.283), q = 1 + Math.floor(rnd() * 3), qp = rnd() * 6.283, base = amp * 1.3;
    const sAt = x => m.reduce((t, mj, j) => t + w[j] * Math.sin(mj * k0 * x + ph[j]), 0);
    const env = x => .62 + .38 * Math.sin(q * k0 * x + qp);
    const yAt = x => base - amp * 1.25 * env(x) * Math.pow((sAt(x) + 1) / 2, 2.2);
    g.beginPath(); g.moveTo(0, h);
    for (let x = 0; x <= W * 2; x += 2) g.lineTo(x, yAt(x));
    g.lineTo(W * 2, h); g.closePath();
    const gr = g.createLinearGradient(0, base - amp * 1.2, 0, h);
    gr.addColorStop(0, rgb(crest)); gr.addColorStop(.35, rgb(mix(crest, body, .7))); gr.addColorStop(1, rgb(body));
    g.fillStyle = gr; g.fill();
    // brushwork stays inside the water
    g.save(); g.clip();
    const strokes = W * 2 * (1.2 + depth * 1.5) / 6;
    for (let i = 0; i < strokes; i++) {
      const x = rnd() * W * 2, y0 = yAt(x), y = y0 + Math.pow(rnd(), 2) * (h - y0);
      const len = 4 + rnd() * lerp(10, 34, depth), slope = (yAt(x + 2) - y0) / 2;
      const nearCrest = y - y0 < amp * .35;
      g.strokeStyle = nearCrest ? rgb([240, 238, 228], .18 + rnd() * .35) : rnd() < .5 ? rgb(mix(crest, body, .3), .25) : rgb(mix(body, [20, 24, 34], .4), .25);
      g.lineWidth = lerp(.6, 2.2, depth) * (.5 + rnd());
      g.beginPath(); g.moveTo(x, y); g.lineTo(x + len, y + slope * len); g.stroke();
    }
    // shadow on the lee side, then whitecaps where the swell peaks
    for (let x = 0; x < W * 2; x += 2) {
      const y = yAt(x), sv = sAt(x);
      if (sv > .35) {
        g.fillStyle = rgb(mix(body, [18, 22, 32], .5), .1 + rnd() * .12);
        g.fillRect(x, y + amp * (.25 + rnd() * .3), 2.4, lerp(1, 4, depth));
      }
      if (sv > .55 && rnd() < .7) {
        g.strokeStyle = rgb([248, 246, 238], .35 + rnd() * .5); g.lineWidth = lerp(.5, 1.8, depth);
        const l = 2 + rnd() * lerp(4, 16, depth);
        g.beginPath(); g.moveTo(x, y + rnd() * 2); g.lineTo(x + l, yAt(x + l) + rnd() * amp * .15); g.stroke();
      }
    }
    g.restore();
    // fold the right half onto the left edge so the seam never shows
    return [c, h, base];
  }

  const SHIP = `<svg viewBox="0 0 520 400" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
<defs>
  <filter id="paint" x="-4%" y="-4%" width="108%" height="108%">
    <feTurbulence type="fractalNoise" baseFrequency=".75" numOctaves="2" seed="5" result="n"/>
    <feDisplacementMap in="SourceGraphic" in2="n" scale="1.6" xChannelSelector="R" yChannelSelector="G" result="d"/>
    <feTurbulence type="fractalNoise" baseFrequency="1.8" numOctaves="1" seed="9" result="g"/>
    <feColorMatrix in="g" type="matrix" values="0 0 0 0 .55  0 0 0 0 .5  0 0 0 0 .48  0 0 0 -.9 .55" result="gm"/>
    <feComposite in="gm" in2="d" operator="in" result="tex"/>
    <feBlend in="tex" in2="d" mode="multiply"/>
  </filter>
  <radialGradient id="sq0" cx="38%" cy="30%" r="80%"><stop offset="0" stop-color="#FFFFFF"/><stop offset=".5" stop-color="#F3EEE6"/><stop offset="1" stop-color="#C4BBB2"/></radialGradient>
  <radialGradient id="sq1" cx="36%" cy="32%" r="80%"><stop offset="0" stop-color="#FFFEFA"/><stop offset=".55" stop-color="#EEE8DF"/><stop offset="1" stop-color="#BAB1A8"/></radialGradient>
  <radialGradient id="sq2" cx="34%" cy="30%" r="85%"><stop offset="0" stop-color="#FDFAF3"/><stop offset=".55" stop-color="#E9E2D7"/><stop offset="1" stop-color="#B0A69D"/></radialGradient>
  <linearGradient id="fa" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#FFFDF7"/><stop offset=".6" stop-color="#EAE4DA"/><stop offset="1" stop-color="#B5ACA3"/></linearGradient>
  <linearGradient id="jb" x1="1" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FDFAF2"/><stop offset=".6" stop-color="#E6DFD4"/><stop offset="1" stop-color="#B1A89F"/></linearGradient>
  <linearGradient id="hull" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#3d3640"/><stop offset=".5" stop-color="#26212a"/><stop offset="1" stop-color="#15121a"/></linearGradient>
  <linearGradient id="band" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#b99b62"/><stop offset=".5" stop-color="#e2c98f"/><stop offset="1" stop-color="#a7884f"/></linearGradient>
  <radialGradient id="glow"><stop offset="0" stop-color="#FFD98A" stop-opacity=".9"/><stop offset="1" stop-color="#FFB24A" stop-opacity="0"/></radialGradient>
</defs>
<g filter="url(#paint)">
<g stroke="#433d48" stroke-width=".7" fill="none" opacity=".8">
  <path d="M250 26 136 92M250 26 350 46M352 46 512 286M352 80 494 292M352 120 470 300M136 92 64 314M250 30 222 318M250 30 276 318M352 50 330 316M352 50 374 314M136 96 118 318M136 96 152 318"/>
  <path d="M226 300h46M228 276h42M230 252h38M232 228h35M234 204h32M236 180h29M334 298h38M336 274h35M338 250h33M340 226h30M342 202h27" stroke-width=".45" opacity=".6"/>
</g>
<g stroke="#2a2530" stroke-linecap="round" fill="none">
  <path d="M136 324 136 86M252 326 248 20M356 324 350 40" stroke-width="3.4"/>
  <path d="M438 300 516 272M470 288 518 270" stroke-width="3"/>
  <path d="M136 300 34 304M136 150 70 116" stroke-width="2.1"/>
  <path d="M314.1 84L386.1 84 M300.5 116L396.5 116 M286.0 166L406.0 166 M268.9 228L416.9 228 M210.0 66L286.0 66 M194.2 102L298.2 102 M179.5 156L307.5 156 M162.2 222L318.2 222" stroke-width="2.3"/>
</g>
<g stroke="#968d85" stroke-width=".7" stroke-linejoin="round">
  <path d="M136 152 72 118Q46 210 40 300Q92 310 138 300Z" fill="url(#fa)"/>
  <path d="M136 96 112 120Q102 132 98 146L134 148Z" fill="url(#fa)"/>
  <path d="M216.0 66L280.0 66Q285.4 81.0 286.0 96Q246.0 101.4 206.0 96Q210.6 81.0 216.0 66Z" fill="url(#sq0)"/>
<path d="M200.2 102L292.2 102Q300.3 126.0 297.2 150Q243.2 158.1 189.2 150Q192.1 126.0 200.2 102Z" fill="url(#sq1)"/>
<path d="M185.5 156L301.5 156Q312.3 187.0 305.5 218Q239.5 228.8 173.5 218Q174.7 187.0 185.5 156Z" fill="url(#sq2)"/>
<path d="M168.2 222L312.2 222Q325.7 259.0 315.2 296Q235.2 309.5 155.2 296Q154.7 259.0 168.2 222Z" fill="url(#sq2)"/>
<path d="M320.1 84L380.1 84Q385.5 97.0 386.1 110Q348.1 115.4 310.1 110Q314.7 97.0 320.1 84Z" fill="url(#sq0)"/>
<path d="M306.5 116L390.5 116Q398.6 138.0 395.5 160Q345.5 168.1 295.5 160Q298.4 138.0 306.5 116Z" fill="url(#sq1)"/>
<path d="M292.0 166L400.0 166Q410.8 195.0 404.0 224Q342.0 234.8 280.0 224Q281.2 195.0 292.0 166Z" fill="url(#sq2)"/>
<path d="M274.9 228L410.9 228Q424.4 263.0 413.9 298Q337.9 311.5 261.9 298Q261.4 263.0 274.9 228Z" fill="url(#sq2)"/>
  <path d="M354 70 514 268Q440 270 386 296Q382 180 354 70Z" fill="url(#jb)"/>
  <path d="M354 112 490 284Q430 286 378 304Q376 210 354 112Z" fill="url(#jb)"/>
  <path d="M354 156 454 298Q412 302 370 312Q370 236 354 156Z" fill="url(#jb)"/>
</g>
<g stroke="#7e756d" stroke-width=".5" opacity=".38" fill="none"><path d="M336.6 86Q331.6 97.0 332.0 114.2 M350.1 86Q350.1 97.0 349.1 116.0 M363.6 86Q368.6 97.0 366.2 114.2 M329.6 118Q324.2 138.0 325.0 164.2 M348.5 118Q348.5 138.0 347.5 166.0 M367.4 118Q372.8 138.0 370.0 164.2 M321.7 168Q315.9 195.0 317.1 228.2 M346.0 168Q346.0 195.0 345.0 230.0 M370.3 168Q376.1 195.0 372.9 228.2 M312.3 230Q306.0 263.0 307.7 302.2 M342.9 230Q342.9 263.0 341.9 304.0 M373.5 230Q379.8 263.0 376.1 302.2 M233.6 68Q228.6 81.0 229.0 100.2 M248.0 68Q248.0 81.0 247.0 102.0 M262.4 68Q267.4 81.0 265.0 100.2 M225.5 104Q220.0 126.0 220.9 154.2 M246.2 104Q246.2 126.0 245.2 156.0 M266.9 104Q272.4 126.0 269.5 154.2 M217.4 158Q211.4 187.0 212.8 222.2 M243.5 158Q243.5 187.0 242.5 224.0 M269.6 158Q275.6 187.0 272.2 222.2 M207.8 224Q201.3 259.0 203.2 300.2 M240.2 224Q240.2 259.0 239.2 302.0 M272.6 224Q279.1 259.0 275.2 300.2"/>
  <path d="M120 140Q96 220 94 302M102 130Q76 214 72 302M84 124Q60 208 56 302"/></g>
<path d="M30 318Q250 346 446 300L452 304Q444 336 414 350L92 356Q50 346 30 318Z" fill="url(#hull)"/>
<path d="M28 312Q250 340 448 296L450 302Q250 346 30 318Z" fill="#4f4754"/>
<path d="M33 324Q250 352 446 306" stroke="url(#band)" stroke-width="5" fill="none"/>
<g fill="#1a161e" stroke="#e2c98f" stroke-width=".6"><rect x="70" y="328.5" width="8" height="4"/><rect x="104" y="332.3" width="8" height="4"/><rect x="138" y="335.0" width="8" height="4"/><rect x="172" y="336.6" width="8" height="4"/><rect x="206" y="337.3" width="8" height="4"/><rect x="240" y="337.1" width="8" height="4"/><rect x="274" y="335.9" width="8" height="4"/><rect x="308" y="333.8" width="8" height="4"/><rect x="342" y="330.6" width="8" height="4"/><rect x="376" y="326.2" width="8" height="4"/><rect x="408" y="320.9" width="8" height="4"/></g>
<g stroke="#5a5260" stroke-width=".5" opacity=".6" fill="none"><path d="M36 334Q250 360 440 316M44 342Q250 366 432 326"/></g>
<path d="M30 318 22 300 40 296 46 316Z" fill="#2c2731"/>
<g fill="#FFD27A"><rect x="27" y="303" width="4" height="5"/><rect x="34" y="302" width="4" height="5"/></g>
<circle cx="30" cy="292" r="9" fill="url(#glow)"/><circle cx="30" cy="292" r="1.8" fill="#FFE7B0"/>
<path d="M446 300Q462 296 468 284Q466 300 452 306Z" fill="#d6c08a"/>
<path d="M378 352Q420 348 450 312Q440 340 404 356Z" fill="#f4f1e8" opacity=".75"/>
<path d="M300 356Q360 356 412 350" stroke="#f4f1e8" stroke-width="2" opacity=".55" fill="none"/>
<path d="M70 116 44 108Q40 118 44 128L70 124Z" fill="#E9E4DA" stroke="#968d85" stroke-width=".5"/><path d="M44 108 56 111V125.6L44 128Q40 118 44 108Z" fill="#5E7FAE"/>
<path d="M248 20Q220 14 196 22Q216 19 236 25Q222 26 206 31Q228 28 248 27Z" fill="#EDEBE7"/>
<path d="M350 40Q328 35 312 41Q328 39 342 44Q330 45 318 49Q336 46 350 46Z" fill="#6E8DB8"/>
<path d="M136 86Q120 82 108 87Q120 86 130 90Q122 91 114 94Q126 92 136 92Z" fill="#EDEBE7"/>
</g>
</svg>`;

  function build() {
    host.innerHTML = "";
    const W = host.clientWidth, H = host.clientHeight;
    if (!W || !H) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 1.5);
    const horizon = Math.round(Math.min(H * .4, innerHeight * (W < 700 ? .42 : W >= 960 ? .44 : .5)));
    seed = 7;

    const layer = (el, cls, z) => { el.className = "sea-l " + cls; el.style.zIndex = z; host.appendChild(el); return el; };

    const [sky, gs] = canvas(W, horizon + 4, dpr); paintSky(gs, W, H, horizon);
    layer(sky, "sky", 1);

    const bankH = 120, [bank, gb] = canvas(W * 2, bankH, dpr); paintCloudBank(gb, W, bankH - 22);
    const bankWrap = layer(document.createElement("div"), "bank", 2);
    bankWrap.style.top = horizon - bankH + 22 + "px"; asciiCloud(bank, W < 700 ? 8 : 10, [150, 128, 138], bankH - 34); bankWrap.appendChild(bank);
    bank.classList.add("drift"); bank.style.setProperty("--w", W + "px"); bank.style.animationDuration = "240s";

    // the open sea beneath everything
    const deep = layer(document.createElement("div"), "deep", 3);
    deep.style.top = horizon + "px";

    const rows = 12;
    for (let i = 0; i < rows; i++) {
      const z = Math.min(1, Math.max(0, (i + (i ? (rnd() - .5) * .5 : 0)) / (rows - 1)));
      const top = horizon + (H - horizon) * Math.pow(z, 1.5) * .92 - 6;
      const amp = lerp(3, Math.max(36, H * .07), Math.pow(z, 1.4));
      const [c, h, base] = paintRow(W, top, amp, z, dpr);
      const wrap = layer(document.createElement("div"), "row", 4 + i * 2);
      wrap.style.top = top - base + amp * .4 + "px"; wrap.style.height = h + "px";
      wrap.style.setProperty("--bob", (amp * .55 + 1.5).toFixed(1) + "px");
      wrap.style.animationDuration = (lerp(5.5, 3.2, z) + rnd() * 1.2).toFixed(1) + "s";
      wrap.style.animationDelay = (-rnd() * 6).toFixed(1) + "s";
      c.classList.add("drift"); c.style.setProperty("--w", W + "px");
      c.style.animationDuration = lerp(80, 20, z).toFixed(0) + "s";
      if (i % 2) c.style.animationDirection = "reverse";
      wrap.appendChild(c);
      if (i === 1) {
        const ship = layer(document.createElement("div"), "ship", 5 + i * 2);
        const wide = W >= 960 && innerHeight >= 620;
        const sw = wide ? Math.min(W * .28, 480) : Math.min(W * (W < 700 ? .62 : .36), 440);
        ship.style.width = sw + "px"; ship.style.left = W * (W < 700 ? .5 : wide ? .55 : .56) - sw / 2 + "px";
        ship.style.top = top - sw * .655 + amp * .5 + "px";
        ship.innerHTML = SHIP;
      }
    }
    // The near water is also written out in characters, rising out of the paint toward the viewer.
    const aTop = Math.round(horizon - 4), aH = H - aTop;
    const [ac, ag] = canvas(W, aH, Math.min(dpr, 1.25));
    layer(ac, "ascii", 41); ac.style.top = aTop + "px";
    ascii = { g: ag, W, H: aH };
    // ASCII rain over the painted sky, the same slant as the painted streaks
    const [rc, rg] = canvas(W, horizon, Math.min(dpr, 1.25));
    layer(rc, "rain", 3);
    const drops = [];
    for (let i = 0, n = Math.round(W / 7); i < n; i++) drops.push([rnd() * W, rnd() * horizon, 40 + rnd() * 70, rnd()]);
    rain = { g: rg, W, H: horizon, drops };
    drawAscii(performance.now() / 1000);
    layer(document.createElement("div"), "fade", 40);
    layer(document.createElement("div"), "grain", 41);
    host.classList.toggle("still", still);
  }

  // ASCII water: rows of characters whose crests roll like the painted swell. Far rows are small and
  // tightly spaced, near rows large; each crest picks a heavier character, foam on top.
  const MONO = 'ui-monospace,"SF Mono",Menlo,Consolas,"Liberation Mono",monospace';
  const WAVE = " .,-~=+*#";
  function rows(H, min, max, fn) {
    for (let y = 0, r = 0; y < H; r++) {
      const z = y / H, size = lerp(min, max, z * z * .6 + z * .4);
      fn(y, size, z, r); y += size * 1.05;
    }
  }
  function swell(x, z, r, t) {
    const len = lerp(46, 190, z);
    return .5 + .38 * Math.sin(x / len * 6.283 - t * lerp(.9, 1.6, z) + r * 1.9)
              + .12 * Math.sin(x / (len * .37) + t * 2.1 + r * 3.3);
  }
  function waterText(g, W, H, t, min, max, alpha) {
    g.textBaseline = "top";
    rows(H, min, max, (y, size, z, r) => {
      g.font = `${size.toFixed(1)}px ${MONO}`;
      const cw = size * .62, shift = (t * lerp(4, 22, z)) % cw;
      for (let x = -shift; x < W; x += cw) {
        const v = swell(x + t * lerp(4, 22, z), z, r, t);
        const k = Math.max(0, Math.min(WAVE.length - 1, Math.floor((v - .06) * 1.12 * WAVE.length)));
        if (!k) continue;
        const crest = k >= WAVE.length - 3;
        g.fillStyle = crest ? `rgba(236,228,211,${(alpha * (.6 + z * .3)).toFixed(3)})` : `rgba(157,180,200,${(alpha * (.3 + v * .45)).toFixed(3)})`;
        g.fillText(WAVE[k], x, y);
      }
    });
  }
  let ascii = null, rain = null;
  function drawAscii(t) {
    if (!ascii) return;
    if (rain) {
      const { g, W, H, drops } = rain;
      g.clearRect(0, 0, W, H); g.textBaseline = "top"; g.font = `12px ${MONO}`;
      for (const [x0, y0, sp, k] of drops) {
        const y = (y0 + t * sp) % H, x = ((x0 - y * .18) % W + W) % W;
        g.fillStyle = `rgba(92,94,128,${(.22 + k * .3) * Math.min(1, (H - y) / 40)})`;
        g.fillText(k < .55 ? "'" : k < .85 ? "/" : ",", x, y);
      }
    }
    const { g, W, H } = ascii;
    g.clearRect(0, 0, W, H);
    waterText(g, W, H, t, W < 700 ? 9 : 11, W < 700 ? 22 : 30, .85);
  }

  // The phone's wallpaper scene: the same sea as an ASCII wallpaper, the way Xenion draws its ASCII scenes.
  const wallAsc = document.querySelector(".screen .asc");
  function drawWallAscii(t) {
    const c = wallAsc, W = c.clientWidth, H = c.clientHeight; if (!W || !H) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    if (c.width !== Math.ceil(W * dpr)) { c.width = Math.ceil(W * dpr); c.height = Math.ceil(H * dpr); }
    const g = c.getContext("2d"); g.setTransform(dpr, 0, 0, dpr, 0, 0);
    const hz = Math.round(H * .44), sky = g.createLinearGradient(0, 0, 0, H);
    sky.addColorStop(0, "#1E2233"); sky.addColorStop(.44, "#3A3B52"); sky.addColorStop(1, "#141621");
    g.fillStyle = sky; g.fillRect(0, 0, W, H);
    g.textBaseline = "top"; const fs = Math.max(7, W / 34); g.font = `${fs}px ${MONO}`;
    seed = 5;
    for (let i = 0; i < 46; i++) {
      const x = rnd() * W, y = rnd() * hz * .9, tw = .35 + .65 * Math.abs(Math.sin(t * (.6 + rnd()) + i));
      g.fillStyle = `rgba(236,228,211,${(.25 + .6 * tw).toFixed(2)})`; g.fillText(rnd() < .15 ? "*" : rnd() < .4 ? "+" : ".", x, y);
    }
    g.fillStyle = "rgba(236,228,211,.9)"; g.fillText("( )", W * .7, hz * .3);
    g.fillStyle = "rgba(236,228,211,.35)";
    for (let x = 0; x < W; x += fs * .62) g.fillText("_", x, hz - fs * .9);
    g.save(); g.translate(0, hz); waterText(g, W, H - hz, t, fs * .7, fs * 1.6, 1); g.restore();
  }

  // One small clock for both: about 14 frames a second, only while they can be seen.
  let heroOn = true;
  if ("IntersectionObserver" in window) new IntersectionObserver(es => (heroOn = es[0].isIntersecting)).observe(host);
  const stageEl = document.querySelector(".stage");
  let last = 0;
  function frame(now) {
    requestAnimationFrame(frame);
    if (document.hidden || now - last < 70) return;
    last = now; const t = now / 1000;
    if (heroOn) drawAscii(t);
    if (wallAsc && stageEl && stageEl.dataset.scene === "wall" && wallAsc.clientWidth) drawWallAscii(t);
  }
  if (!still) requestAnimationFrame(frame);
  else if (wallAsc) addEventListener("load", () => drawWallAscii(0));

  // The same sea as one still picture, for the panel behind the phone.
  function paintStill(c) {
    const W = c.clientWidth, H = c.clientHeight; if (!W || !H) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 1.5);
    c.width = Math.ceil(W * dpr); c.height = Math.ceil(H * dpr);
    const g = c.getContext("2d"); g.scale(dpr, dpr);
    seed = 31;
    const horizon = Math.round(H * (+c.dataset.horizon || .3));
    const [sky, gs] = canvas(W, horizon + 4, 1); paintSky(gs, W, H, horizon); g.drawImage(sky, 0, 0, W, horizon + 4);
    const [bank, gb] = canvas(W * 2, 90, 1); paintCloudBank(gb, W, 68); g.drawImage(bank, 0, horizon - 68, W * 2, 90);
    g.fillStyle = "#5a6a84"; g.fillRect(0, horizon, W, H - horizon);
    for (let i = 0; i < 8; i++) {
      const z = i / 7, top = horizon + (H - horizon) * Math.pow(z, 1.5) * .92 - 6;
      const amp = lerp(2, Math.max(24, H * .05), Math.pow(z, 1.4));
      const [row, h, base] = paintRow(W, top, amp, z, 1);
      g.drawImage(row, 0, top - base + amp * .4, W * 2, h);
    }
    if (!c.classList.contains("wall")) { g.save(); g.translate(0, horizon); g.globalAlpha = .8; waterText(g, W, H - horizon, 0, 7, 16, .85); g.restore(); }
    const fade = g.createLinearGradient(0, H * .55, 0, H);
    fade.addColorStop(0, "rgba(21,19,26,0)"); fade.addColorStop(1, "rgba(21,19,26,.9)");
    g.fillStyle = fade; g.fillRect(0, 0, W, H);
  }
  window.xeSeaStill = paintStill;

  // A strip of ASCII swell along the top of the footer, written twice so it can roll forever.
  const strip = document.querySelector(".foot-sea span");
  if (strip) {
    let out = "";
    for (let r = 0; r < 3; r++) {
      let line = "";
      for (let x = 0; x < 120; x++) {
        const v = .5 + .4 * Math.sin(x / 120 * 6.283 * 6 + r * 1.9) + .1 * Math.sin(x / 120 * 6.283 * 17 + r * 3.3);
        line += WAVE[Math.max(0, Math.min(WAVE.length - 1, Math.floor((v - .06) * 1.12 * WAVE.length)))];
      }
      out += line + line + "\n";
    }
    strip.textContent = out;
  }

  // A night sky of small stars, a few brighter ones, for the sections below the painting.
  function paintStars(c) {
    const W = c.clientWidth, H = c.clientHeight; if (!W || !H) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    c.width = Math.ceil(W * dpr); c.height = Math.ceil(H * dpr);
    const g = c.getContext("2d"); g.scale(dpr, dpr); seed = 99;
    const n = Math.round(W * H / 2600);
    for (let i = 0; i < n; i++) {
      const x = rnd() * W, y = Math.pow(rnd(), 1.4) * H, r = rnd() < .06 ? 1.3 + rnd() : .35 + rnd() * .6;
      g.fillStyle = `rgba(236,228,211,${(.25 + rnd() * .6) * (1 - y / H * .7)})`;
      g.beginPath(); g.arc(x, y, r, 0, Math.PI * 2); g.fill();
      if (r > 1.3) {
        g.fillStyle = "rgba(236,228,211,.08)"; g.beginPath(); g.arc(x, y, r * 4, 0, Math.PI * 2); g.fill();
        g.fillStyle = "rgba(236,228,211,.7)"; g.font = `${Math.round(r * 7)}px ${MONO}`; g.textAlign = "center"; g.textBaseline = "middle";
        g.fillText(rnd() < .5 ? "+" : "*", x, y);
      }
    }
  }

  build();
  document.querySelectorAll(".stage-sea").forEach(paintStill);
  document.querySelectorAll(".stars").forEach(paintStars);
  let t, lastW = host.clientWidth;
  addEventListener("resize", () => {
    clearTimeout(t);
    t = setTimeout(() => { if (Math.abs(host.clientWidth - lastW) > 40) { lastW = host.clientWidth; build(); } }, 200);
  });
})();
