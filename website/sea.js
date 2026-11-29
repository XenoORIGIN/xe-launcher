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
    [[W * .12, horizon * .06, W * .1], [W * .74, horizon * .14, W * .14]].forEach(([cx, cy, r]) => puff(g, cx, cy, r, PINK, .7, 60));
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

  const SHIP = `<svg viewBox="0 0 420 330" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
<defs>
  <linearGradient id="sl" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#FBF9F4"/><stop offset=".45" stop-color="#ECE8E1"/><stop offset="1" stop-color="#BDB7B3"/></linearGradient>
  <linearGradient id="sd" x1="1" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#F6F3EC"/><stop offset=".55" stop-color="#E0DBD4"/><stop offset="1" stop-color="#ACA6A4"/></linearGradient>
  <filter id="paint" x="-5%" y="-5%" width="110%" height="110%"><feTurbulence type="fractalNoise" baseFrequency=".8" numOctaves="2" seed="3" result="n"/><feDisplacementMap in="SourceGraphic" in2="n" scale="1.8" xChannelSelector="R" yChannelSelector="G"/></filter>
  <linearGradient id="hl" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#3a3542"/><stop offset="1" stop-color="#1c1a22"/></linearGradient>
</defs>
<g filter="url(#paint)">
<!-- standing rigging behind the sails -->
<g stroke="#4a4452" stroke-width=".7" fill="none" opacity=".85">
  <path d="M160 30 56 262M160 30 264 42M262 42 416 238M262 70 404 244M160 34 138 268M160 34 184 268M262 46 244 266M262 46 286 264"/>
  <path d="M142 236h40M144 214h38M146 192h34M148 170h31M150 148h28M246 236h38M248 214h36M250 192h33M252 170h30M254 148h27" stroke-width=".45" opacity=".7"/>
</g>
<!-- spars -->
<g stroke="#2f2a35" stroke-linecap="round" fill="none">
  <path d="M170 272 159 22M272 270 261 34" stroke-width="3.2"/>
  <path d="M350 262 418 236" stroke-width="3"/>
  <path d="M168 248 46 254M270 250 176 255M164 122 82 96M268 134 194 112" stroke-width="2"/>
  <path d="M120 74h80M132 46h56M222 86h82M236 58h54" stroke-width="2.2"/>
</g>
<!-- sails -->
<g stroke="#9e978f" stroke-width=".8" stroke-linejoin="round">
  <path d="M163 124 84 98Q58 172 52 250Q110 260 167 247Z" fill="url(#sl)"/>
  <path d="M267 136 196 114Q180 182 178 252Q224 260 269 250Z" fill="url(#sl)"/>
  <path d="M122 76 198 76Q208 98 212 120Q162 129 110 120Q114 98 122 76Z" fill="url(#sl)"/>
  <path d="M134 48 186 48Q194 60 198 72Q160 78 122 72Q128 60 134 48Z" fill="url(#sl)"/>
  <path d="M224 88 302 88Q312 110 314 132Q262 141 214 132Q218 110 224 88Z" fill="url(#sl)"/>
  <path d="M238 60 288 60Q296 72 300 84Q262 90 226 84Q232 72 238 60Z" fill="url(#sl)"/>
  <path d="M266 52 412 238Q340 236 284 248Q290 150 266 52Z" fill="url(#sd)"/>
  <path d="M268 104 370 252Q328 250 288 254Q292 180 268 104Z" fill="url(#sd)" opacity=".96"/>
</g>
<!-- seams and the belly shadow of each sail -->
<g stroke="#8d867f" stroke-width=".5" opacity=".35" fill="none">
  <path d="M146 118Q122 180 120 252M128 112Q102 178 98 254M110 106Q84 176 78 252"/>
  <path d="M250 130Q234 190 234 254M232 124Q214 186 212 255"/>
  <path d="M148 76Q150 98 146 124M172 76Q176 98 176 124M250 88Q252 110 248 136M276 88Q280 110 280 136"/>
  <path d="M300 96Q306 170 296 247M330 134Q330 190 316 245"/>
</g>
<path d="M58 238Q110 248 165 236L166 246Q110 258 53 250Z" fill="#7d766f" opacity=".25"/>
<!-- hull -->
<path d="M52 262Q210 282 358 260L364 264Q354 288 330 296L86 298Q62 292 52 262Z" fill="url(#hl)"/>
<path d="M54 266Q210 286 360 263" stroke="#d8d2c4" stroke-width="3.2" fill="none"/>
<g fill="#26222c"><rect x="96" y="268" width="7" height="3.2"/><rect x="128" y="271" width="7" height="3.2"/><rect x="160" y="272.6" width="7" height="3.2"/><rect x="192" y="273.4" width="7" height="3.2"/><rect x="224" y="273.2" width="7" height="3.2"/><rect x="256" y="272" width="7" height="3.2"/><rect x="288" y="269.6" width="7" height="3.2"/></g>
<path d="M52 261Q210 280 358 259" stroke="#8b8796" stroke-width="1" fill="none"/>
<path d="M300 296Q340 294 362 268" stroke="#f1eee6" stroke-width="2.4" fill="none" opacity=".7"/>
<!-- colours: ensign at the gaff, streamers at the mastheads -->
<path d="M84 97 60 92Q56 100 60 108L84 104Z" fill="#E9E4DA" stroke="#9e978f" stroke-width=".5"/>
<path d="M60 92 72 94.5V105.6L60 108Q56 100 60 92Z" fill="#5E7FAE"/>
<path d="M159 22Q138 18 122 24Q136 22 150 26Q140 26 130 30Q146 28 159 27Z" fill="#EDEBE7"/>
<path d="M261 34Q244 30 232 35Q244 34 254 38Q246 38 238 41Q250 40 261 39Z" fill="#6E8DB8"/>
</g>
</svg>`;

  function build() {
    host.innerHTML = "";
    const W = host.clientWidth, H = host.clientHeight;
    if (!W || !H) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 1.5);
    const horizon = Math.round(Math.min(H * .4, innerHeight * (W < 700 ? .42 : .5)));
    seed = 7;

    const layer = (el, cls, z) => { el.className = "sea-l " + cls; el.style.zIndex = z; host.appendChild(el); return el; };

    const [sky, gs] = canvas(W, horizon + 4, dpr); paintSky(gs, W, H, horizon);
    layer(sky, "sky", 1);

    const bankH = 120, [bank, gb] = canvas(W * 2, bankH, dpr); paintCloudBank(gb, W, bankH - 22);
    const bankWrap = layer(document.createElement("div"), "bank", 2);
    bankWrap.style.top = horizon - bankH + 22 + "px"; bankWrap.appendChild(bank);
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
      wrap.style.setProperty("--bob", (amp * .22).toFixed(1) + "px");
      wrap.style.animationDuration = (lerp(9, 5.5, z) + rnd() * 2).toFixed(1) + "s";
      wrap.style.animationDelay = (-rnd() * 6).toFixed(1) + "s";
      c.classList.add("drift"); c.style.setProperty("--w", W + "px");
      c.style.animationDuration = lerp(160, 46, z).toFixed(0) + "s";
      if (i % 2) c.style.animationDirection = "reverse";
      wrap.appendChild(c);
      if (i === 1) {
        const ship = layer(document.createElement("div"), "ship", 5 + i * 2);
        const sw = Math.min(W * (W < 700 ? .5 : .32), 380);
        ship.style.width = sw + "px"; ship.style.left = W * .52 - sw / 2 + "px";
        ship.style.top = top - sw * .62 + amp * .5 + "px";
        ship.innerHTML = SHIP;
      }
    }
    layer(document.createElement("div"), "fade", 40);
    layer(document.createElement("div"), "grain", 41);
    host.classList.toggle("still", still);
  }

  // The same sea as one still picture, for the panel behind the phone.
  function paintStill(c) {
    const W = c.clientWidth, H = c.clientHeight; if (!W || !H) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 1.5);
    c.width = Math.ceil(W * dpr); c.height = Math.ceil(H * dpr);
    const g = c.getContext("2d"); g.scale(dpr, dpr);
    seed = 31;
    const horizon = Math.round(H * .3);
    const [sky, gs] = canvas(W, horizon + 4, 1); paintSky(gs, W, H, horizon); g.drawImage(sky, 0, 0, W, horizon + 4);
    const [bank, gb] = canvas(W * 2, 90, 1); paintCloudBank(gb, W, 68); g.drawImage(bank, 0, horizon - 68, W * 2, 90);
    g.fillStyle = "#5a6a84"; g.fillRect(0, horizon, W, H - horizon);
    for (let i = 0; i < 8; i++) {
      const z = i / 7, top = horizon + (H - horizon) * Math.pow(z, 1.5) * .92 - 6;
      const amp = lerp(2, Math.max(24, H * .05), Math.pow(z, 1.4));
      const [row, h, base] = paintRow(W, top, amp, z, 1);
      g.drawImage(row, 0, top - base + amp * .4, W * 2, h);
    }
    const fade = g.createLinearGradient(0, H * .55, 0, H);
    fade.addColorStop(0, "rgba(21,19,26,0)"); fade.addColorStop(1, "rgba(21,19,26,.9)");
    g.fillStyle = fade; g.fillRect(0, 0, W, H);
  }
  window.xeSeaStill = paintStill;

  build();
  document.querySelectorAll(".stage-sea").forEach(paintStill);
  let t, lastW = host.clientWidth;
  addEventListener("resize", () => {
    clearTimeout(t);
    t = setTimeout(() => { if (Math.abs(host.clientWidth - lastW) > 40) { lastW = host.clientWidth; build(); } }, 200);
  });
})();
