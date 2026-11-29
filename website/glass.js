// Liquid Glass without blur: each .lg element bends what is behind it through an SVG displacement map,
// like a slab of glass with a rounded bezel. Chromium only (backdrop-filter: url()); other browsers keep
// a clear tinted panel with a bright rim.
(() => {
  const chromium = !!window.chrome || /Chrome\/|SamsungBrowser\//.test(navigator.userAgent);
  const els = [...document.querySelectorAll(".lg")];
  if (!chromium || !els.length) { document.documentElement.classList.add("lg-off"); return; }
  document.documentElement.classList.add("lg-on");

  const NS = "http://www.w3.org/2000/svg";
  const svg = document.createElementNS(NS, "svg");
  svg.setAttribute("width", "0"); svg.setAttribute("height", "0");
  svg.setAttribute("aria-hidden", "true");
  svg.style.cssText = "position:absolute;width:0;height:0;overflow:hidden";
  document.body.prepend(svg);

  // Displacement map for a rounded rect. Across the bezel the scene is pulled inward and squeezed into the
  // rim, steepest at the very edge (a convex glass profile); [zoom] > 1 also magnifies the middle, like a
  // lens. The pull stays below what would fold the image over itself, so nothing mirrors or tears.
  function map(w, h, r, bezel, zoom) {
    const pull = bezel * .36, k = 1 - 1 / zoom;
    const hw = w / 2, hh = h / 2, n = w * h;
    const dx = new Float32Array(n), dy = new Float32Array(n);
    let max = 1;
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
      const px = x + .5 - hw, py = y + .5 - hh;
      const qx = Math.abs(px) - (hw - r), qy = Math.abs(py) - (hh - r);
      const sdf = Math.hypot(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - r;
      let nx = 0, ny = 0;
      if (qx > 0 && qy > 0) { const l = Math.hypot(qx, qy) || 1; nx = qx / l * Math.sign(px); ny = qy / l * Math.sign(py); }
      else if (qx > qy) nx = Math.sign(px); else ny = Math.sign(py);
      const inside = -sdf, i = y * w + x;
      if (inside <= 0) continue;
      const m = inside < bezel ? (1 - inside / bezel) ** 2 : 0;
      dx[i] = -nx * pull * m - px * k; dy[i] = -ny * pull * m - py * k;
      max = Math.max(max, Math.abs(dx[i]), Math.abs(dy[i]));
    }
    const c = document.createElement("canvas"); c.width = w; c.height = h;
    const g = c.getContext("2d"), img = g.createImageData(w, h), d = img.data;
    for (let i = 0; i < n; i++) {
      d[i * 4] = 128 + dx[i] / max * 127; d[i * 4 + 1] = 128 + dy[i] / max * 127; d[i * 4 + 2] = 128; d[i * 4 + 3] = 255;
    }
    g.putImageData(img, 0, 0);
    return { url: c.toDataURL(), scale: max * 2 };
  }

  function filterFor(el, id) {
    const w = Math.max(2, Math.round(el.offsetWidth)), h = Math.max(2, Math.round(el.offsetHeight));
    const r = Math.min(parseFloat(getComputedStyle(el).borderTopLeftRadius) || 0, w / 2, h / 2);
    const bezel = Math.min(+el.dataset.bezel || 16, r || 16);
    const m = map(w, h, r, bezel, +el.dataset.zoom || 1), s = m.scale;
    const at = (k, v) => `${k}="${v}"`;
    const disp = (scale, res) => `<feDisplacementMap in="SourceGraphic" in2="m" scale="${scale.toFixed(2)}" xChannelSelector="R" yChannelSelector="G" result="${res}"/>`;
    const pick = (src, row, res) => `<feColorMatrix in="${src}" type="matrix" values="${row}" result="${res}"/>`;
    // Red, green and blue bend by slightly different amounts: a faint colour fringe where the glass bends most.
    return `<filter id="${id}" ${at("x", 0)} ${at("y", 0)} ${at("width", w)} ${at("height", h)} filterUnits="userSpaceOnUse" primitiveUnits="userSpaceOnUse" color-interpolation-filters="sRGB">
      <feImage href="${m.url}" x="0" y="0" width="${w}" height="${h}" preserveAspectRatio="none" result="m"/>
      ${disp(s, "dr")}${disp(s * .985, "dg")}${disp(s * .97, "db")}
      ${pick("dr", "1 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 1 0", "r")}
      ${pick("dg", "0 0 0 0 0 0 1 0 0 0 0 0 0 0 0 0 0 0 1 0", "g")}
      ${pick("db", "0 0 0 0 0 0 0 0 0 0 0 0 1 0 0 0 0 0 1 0", "b")}
      <feBlend in="r" in2="g" mode="screen" result="rg"/><feBlend in="rg" in2="b" mode="screen" result="rgb"/>
      <feColorMatrix in="rgb" type="saturate" values="1.35"/>
    </filter>`;
  }

  function build() {
    svg.innerHTML = "<defs>" + els.map((el, i) => filterFor(el, "lg" + i)).join("") + "</defs>";
    els.forEach((el, i) => { el.style.backdropFilter = `url(#lg${i})`; el.style.webkitBackdropFilter = `url(#lg${i})`; });
  }
  build();
  let t; addEventListener("resize", () => { clearTimeout(t); t = setTimeout(build, 150); });
  if (document.fonts) document.fonts.ready.then(build);
})();
