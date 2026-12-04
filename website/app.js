(() => {
  const root = document.documentElement;
  const still = matchMedia("(prefers-reduced-motion: reduce)").matches;
  const fine = matchMedia("(hover: hover) and (pointer: fine)").matches;

  // ── Language: Thai lives in the page; English is swapped in from here ──────────────────────────
  const EN = {
    skip: "Skip to content", navFeatures: "Features", navInstall: "Install", navFaq: "FAQ", downloadShort: "Download", scroll: "Scroll",
    name: "ξένιον, a gift given to a guest who has travelled far",
    title: "A Home screen as clear as glass, for Android",
    lead: "Calm, tidy, and see-through: your wallpaper shows through Liquid Glass.",
    showTitle: "Glass that really bends the light",
    showText: "The dock, folders and widgets bend what's behind them at the edges, like a pane of glass resting on your wallpaper.",
    download: "Download APK", req: "Android 10 or newer", version: "Latest %s",
    featuresTitle: "Everything a Home screen should have",
    f1: "The dock, folders and widgets are clear glass that bends the wallpaper at its edges. On Android 13 and newer it's drawn on the GPU; older phones and battery saver get frosted glass.",
    f2t: "Apps sorted for you", f2: "Swipe up to see every app, sorted into categories automatically. Rename, reorder or hide categories. Search finds apps even with typos or the wrong keyboard language.",
    f3t: "Widgets", f3: "Clock, calendar, search, battery, notes and Termi, a pixel pet. Resize from 1×1 to 4×4, and use other apps' widgets too.",
    f4t: "Icons and themes", f4: "Glass, black-and-white or original icons in 5 shapes, plus 3 ready-made themes that change the wallpaper, icons and colour in one tap.",
    f5t: "Wallpapers", f5: "Three seas like the ones on this page: dusk with a tall ship, a night sea in ASCII, and a storm. The waves and the ship can move. Use it on Home, the lock screen or both.",
    f6t: "Easy updates", f6: "Xenion tells you when a new version is out. Install it over the old one and keep your settings. Report a problem by email right from the app.",
    specsTitle: "Xenion in numbers",
    sp1: "Runs on Android 10 and newer", sp2: "Ads. Free, all of it", sp3: "Icon shapes to choose from", sp4: "Of the code, open on GitHub",
    installTitle: "How to install",
    s1: "Tap Download APK and open the file",
    s2: "Allow your browser to “Install unknown apps”, then tap Install",
    s3: "Go to Settings › Apps › Choose default apps › Home app and pick Xenion",
    installNote: "Tested on a Samsung Galaxy A16 5G. Should work on Android 10 or newer from any brand that lets you change the Home app.",
    faqTitle: "Questions",
    q1: "My phone says the app isn't safe", a1: "Phones warn about every app that isn't from the Play Store. Tap “Install anyway”. Xenion doesn't ask for access to your personal data, and all of its code is on GitHub.",
    q2: "How do I go back to my old Home screen?", a2: "Go to Settings › Apps › Choose default apps › Home app and pick your old one. On Samsung it's One UI Home.",
    q3: "Does it use a lot of battery?", a3: "Glass takes some power. To save battery, set Glass quality to Saver under Appearance and turn off tilt light.",
    q4: "How do I update?", a4: "When a new version is out, Xenion shows a notification. Tap it to download, then install over the old one. Or go to Settings › About › Check for updates.",
    finaleTitle: "A gift for your Home screen", finaleText: "Free, no ads, and you can switch back to your old Home screen any time.",
    meaning: "comes from the Greek ξένιον, a gift given to a guest.",
    allVersions: "All versions", bug: "Report a problem", credit: "Trirong and Anuphan typefaces (OFL). The 3D phone and the sea are drawn in code.",
  };
  const TH = { version: "เวอร์ชันล่าสุด %s" };

  const nodes = [...document.querySelectorAll("[data-i18n]")];
  nodes.forEach(n => (n.dataset.th = n.textContent));
  let saved = null; try { saved = localStorage.getItem("xe-lang"); } catch (e) {}
  let lang = (saved || (navigator.language || "th").slice(0, 2)) === "en" ? "en" : "th";
  let ver = "";
  const btn = document.getElementById("lang");
  const verEl = document.getElementById("version");

  function apply() {
    root.lang = lang;
    nodes.forEach(n => (n.textContent = lang === "en" ? EN[n.dataset.i18n] ?? n.dataset.th : n.dataset.th));
    btn.textContent = lang === "en" ? "ไทย" : "EN";
    verEl.textContent = ver ? (lang === "en" ? EN.version : TH.version).replace("%s", ver) : "";
    splitScrub();
    dispatchEvent(new CustomEvent("xe:lang", { detail: lang }));
  }
  btn.addEventListener("click", () => { lang = lang === "en" ? "th" : "en"; try { localStorage.setItem("xe-lang", lang); } catch (e) {} apply(); });
  window.xeLang = () => lang;

  // ── Story text: split into words (Thai has no spaces, so ask the browser where words end) ───────
  const scrub = document.querySelector(".scrub");
  function splitScrub() {
    if (!scrub) return;
    const text = scrub.textContent;
    let words;
    if (window.Intl && Intl.Segmenter) words = [...new Intl.Segmenter(lang, { granularity: "word" }).segment(text)].map(s => s.segment);
    else words = text.split(/(\s+)/);
    scrub.textContent = "";
    words.forEach(w => {
      if (/^\s+$/.test(w)) { scrub.append(w); return; }
      const s = document.createElement("span"); s.className = "w"; s.textContent = w; scrub.append(s);
    });
    scrubWords = [...scrub.querySelectorAll(".w")];
    lastLit = -1;
  }
  let scrubWords = [], lastLit = -1;
  apply();

  // ── Smooth scroll ──────────────────────────────────────────────────────────────────────────────
  let lenis = null;
  if (!still && window.Lenis) {
    lenis = new Lenis({ lerp: 0.085, smoothWheel: true, wheelMultiplier: 0.95 });
    lenis.stop();
  }
  const scrollTo = target => {
    const el = typeof target === "string" ? document.querySelector(target) : target;
    if (!el) return;
    if (lenis) lenis.scrollTo(el, { offset: -20, duration: 1.6, easing: t => 1 - Math.pow(1 - t, 4) });
    else el.scrollIntoView({ behavior: still ? "auto" : "smooth" });
  };
  document.querySelectorAll('a[href^="#"]').forEach(a => a.addEventListener("click", e => {
    const id = a.getAttribute("href");
    if (id === "#" || id.length < 2) return;
    const el = id === "#top" ? document.body : document.querySelector(id);
    if (!el) return;
    e.preventDefault(); closeMenu();
    if (id === "#top") { lenis ? lenis.scrollTo(0, { duration: 1.6 }) : scrollTo(document.body); return; }
    scrollTo(el);
    history.replaceState(null, "", id);
  }));

  // ── Opening titles: counts to 100 while the 3D scene builds, then the curtain parts ────────────
  const loader = document.querySelector(".loader");
  const lnum = loader.querySelector(".lnum b"), lline = loader.querySelector(".lline");
  let sceneReady = false, pageLoaded = document.readyState === "complete", shown = 0, started = false;
  const t0 = performance.now(), MIN = 1300, MAX = 5000;
  addEventListener("scene:ready", () => (sceneReady = true));
  addEventListener("load", () => (pageLoaded = true));
  function start() {
    if (started) return; started = true;
    if (!sceneReady) root.classList.add("gl-off");   // no 3D yet: show the still glow; scene.js lifts this if it arrives late
    root.classList.add("loaded");
    root.classList.remove("loading");
    setTimeout(() => { root.classList.add("started"); dispatchEvent(new Event("xe:start")); }, still ? 0 : 350);
    setTimeout(() => loader.classList.add("gone"), still ? 0 : 1700);
    if (lenis) lenis.start();
  }
  if (still) { lnum.textContent = "100"; start(); }
  else (function count() {
    const el = performance.now() - t0;
    const goal = sceneReady && pageLoaded ? 100 : Math.min(90, el / 18);
    shown += (goal - shown) * 0.12;
    if (goal === 100 && shown > 99.5) shown = 100;
    lnum.textContent = Math.round(shown);
    lline.style.setProperty("--p", (shown / 100).toFixed(3));
    if ((shown === 100 && el > MIN) || el > MAX) start();
    else requestAnimationFrame(count);
  })();

  // ── Reveals ────────────────────────────────────────────────────────────────────────────────────
  const items = [...document.querySelectorAll(".rv")];
  if (still || !("IntersectionObserver" in window)) items.forEach(el => el.classList.add("in"));
  else {
    const io = new IntersectionObserver(es => es.forEach(e => { if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); } }), { rootMargin: "0px 0px -10% 0px" });
    items.forEach(el => io.observe(el));
  }

  // ── Which chapter is on stage: tints the background, lights the rail ───────────────────────────
  const poses = [...document.querySelectorAll("[data-pose]")];
  const rail = document.querySelector(".rail"), railItems = rail ? [...rail.querySelectorAll("li")] : [];
  const chapters = [...document.querySelectorAll(".chapter")];
  if ("IntersectionObserver" in window) {
    const pio = new IntersectionObserver(es => es.forEach(e => {
      if (!e.isIntersecting) return;
      root.dataset.chapter = e.target.dataset.pose;
      const i = chapters.indexOf(e.target);
      railItems.forEach((li, j) => li.classList.toggle("on", j === i));
    }), { rootMargin: "-50% 0px -50% 0px" });
    poses.forEach(p => pio.observe(p));
  }

  // ── Header hides on the way down, returns on the way up ────────────────────────────────────────
  const top = document.querySelector(".top"), hero = document.querySelector(".hero"), giant = document.querySelector(".giant");
  const features = document.getElementById("features"), menu = document.getElementById("menu"), menuBtn = document.getElementById("menu-btn");
  let lastY = scrollY, menuOpen = false;

  function frame() {
    const y = scrollY, vh = innerHeight;
    // header
    top.classList.toggle("scrolled", y > 40);
    if (!menuOpen) top.classList.toggle("hide", y > vh * 0.6 && y > lastY + 2);
    if (y < lastY - 2) top.classList.remove("hide");
    lastY = y;
    // hero name drifts up and fades as you leave
    const hp = Math.min(1, Math.max(0, y / (hero.offsetHeight * 0.85)));
    hero.style.setProperty("--hp", hp.toFixed(4));
    giant.style.setProperty("--hp", hp.toFixed(4));
    giant.classList.toggle("past", hp >= 1);
    // story words
    if (scrubWords.length && !still) {
      const r = scrub.closest(".story").getBoundingClientRect();
      const p = Math.min(1, Math.max(0, (-r.top + vh * 0.15) / (r.height - vh * 0.9)));
      const lit = Math.round(p * scrubWords.length);
      if (lit !== lastLit) { scrubWords.forEach((w, i) => w.classList.toggle("lit", i < lit)); lastLit = lit; }
    }
    // rail progress
    if (rail) {
      const r = features.getBoundingClientRect();
      const on = r.top < vh * 0.5 && r.bottom > vh * 0.5;
      rail.classList.toggle("on", on);
      rail.style.setProperty("--rp", Math.min(1, Math.max(0, (vh * 0.5 - r.top) / r.height)).toFixed(4));
    }
  }

  // ── Marquee: drifts on its own, speeds up and turns with your scroll ───────────────────────────
  const tracks = [...document.querySelectorAll(".mq-row")].map((row, i) => {
    const t = row.querySelector(".mq-track");
    row.append(t.cloneNode(true));
    return { row, dir: i % 2 ? 1 : -1, x: 0, w: 0 };
  });
  const measure = () => tracks.forEach(t => (t.w = t.row.firstElementChild.offsetWidth));
  measure(); addEventListener("resize", measure);
  let mqOn = false, scrollDir = 1;
  const mq = document.querySelector(".marquee");
  if (mq && "IntersectionObserver" in window) new IntersectionObserver(es => (mqOn = es[0].isIntersecting)).observe(mq);

  // ── Counters ───────────────────────────────────────────────────────────────────────────────────
  const counters = [...document.querySelectorAll("[data-count]")];
  if (!still && "IntersectionObserver" in window) {
    const cio = new IntersectionObserver(es => es.forEach(e => {
      if (!e.isIntersecting) return; cio.unobserve(e.target);
      const el = e.target, to = +el.dataset.count, t1 = performance.now(), dur = 1600;
      (function step(now) {
        const k = Math.min(1, (now - t1) / dur), v = 1 - Math.pow(2, -10 * k);
        el.textContent = Math.round(to * (k === 1 ? 1 : v));
        if (k < 1) requestAnimationFrame(step);
      })(t1);
    }), { threshold: 0.6 });
    counters.forEach(c => { c.textContent = "0"; cio.observe(c); });
  }

  // ── Cursor, magnetic buttons, tilting cards (mouse only) ───────────────────────────────────────
  const cursor = document.querySelector(".cursor");
  const mouse = { x: innerWidth / 2, y: innerHeight / 2 }, ring = { x: mouse.x, y: mouse.y };
  const cDot = cursor.querySelector(".c-dot"), cRing = cursor.querySelector(".c-ring"), cLabel = cRing.querySelector("em");
  if (fine && !still) {
    root.classList.add("has-cursor");
    addEventListener("pointermove", e => { mouse.x = e.clientX; mouse.y = e.clientY; cursor.classList.remove("out"); }, { passive: true });
    document.addEventListener("pointerleave", () => cursor.classList.add("out"));
    addEventListener("pointerdown", () => cursor.classList.add("down"));
    addEventListener("pointerup", () => cursor.classList.remove("down"));
    document.addEventListener("pointerover", e => {
      const t = e.target.closest("a,button,summary,[data-cursor]");
      cursor.classList.toggle("hover", !!t && !t.dataset.cursor);
      cursor.classList.toggle("label", !!(t && t.dataset.cursor));
      cLabel.textContent = t && t.dataset.cursor ? t.dataset.cursor : "";
    });

    document.querySelectorAll(".magnetic").forEach(el => {
      const inner = el.querySelector(".dl-text");
      el.addEventListener("pointermove", e => {
        const r = el.getBoundingClientRect();
        const dx = e.clientX - r.left - r.width / 2, dy = e.clientY - r.top - r.height / 2;
        el.style.transition = "transform .25s cubic-bezier(.16,1,.3,1)";
        el.style.transform = `translate(${(dx * 0.28).toFixed(1)}px,${(dy * 0.4).toFixed(1)}px)`;
        if (inner) inner.style.transform = `translate(${(dx * 0.08).toFixed(1)}px,${(dy * 0.1).toFixed(1)}px)`;
      });
      el.addEventListener("pointerleave", () => {
        el.style.transition = "transform .9s cubic-bezier(.16,1,.3,1)";
        el.style.transform = "";
        if (inner) { inner.style.transition = "transform .9s cubic-bezier(.16,1,.3,1)"; inner.style.transform = ""; }
      });
    });

    document.querySelectorAll(".tilt").forEach(el => {
      el.addEventListener("pointermove", e => {
        const r = el.getBoundingClientRect(), x = (e.clientX - r.left) / r.width, y = (e.clientY - r.top) / r.height;
        el.style.setProperty("--mx", (x * 100).toFixed(1) + "%"); el.style.setProperty("--my", (y * 100).toFixed(1) + "%");
        el.style.setProperty("--ry", ((x - 0.5) * 12).toFixed(2) + "deg"); el.style.setProperty("--rx", (-(y - 0.5) * 10).toFixed(2) + "deg");
      });
      el.addEventListener("pointerleave", () => { el.style.setProperty("--rx", "0deg"); el.style.setProperty("--ry", "0deg"); });
    });
  }

  // ── Mobile menu ────────────────────────────────────────────────────────────────────────────────
  function openMenu() {
    menuOpen = true; menu.hidden = false; menuBtn.setAttribute("aria-expanded", "true");
    requestAnimationFrame(() => menu.classList.add("open"));
    if (lenis) lenis.stop();
    top.classList.remove("hide");
  }
  function closeMenu() {
    if (!menuOpen) return;
    menuOpen = false; menu.classList.remove("open"); menuBtn.setAttribute("aria-expanded", "false");
    setTimeout(() => { if (!menuOpen) menu.hidden = true; }, still ? 0 : 500);
    if (lenis) lenis.start();
  }
  menuBtn.addEventListener("click", () => (menuOpen ? closeMenu() : openMenu()));
  addEventListener("keydown", e => { if (e.key === "Escape" && menuOpen) { closeMenu(); menuBtn.focus(); } });

  // ── One loop for everything that follows the scroll or the pointer ─────────────────────────────
  let prev = performance.now();
  function loop(now) {
    const dt = Math.min(0.05, (now - prev) / 1000); prev = now;
    if (lenis) lenis.raf(now);
    frame();
    const vel = lenis ? lenis.velocity : 0;
    window.xeVelocity = vel;
    if (vel > 0.5) scrollDir = 1; else if (vel < -0.5) scrollDir = -1;
    if (mqOn && !still) tracks.forEach(t => {
      const speed = (40 + Math.min(600, Math.abs(vel) * 40)) * scrollDir;
      t.x += t.dir * speed * dt;
      if (t.w) { t.x = ((t.x % t.w) + t.w) % t.w; }
      const x = t.dir < 0 ? -t.x : t.x - t.w;
      for (const tr of t.row.children) tr.style.transform = `translate3d(${x.toFixed(2)}px,0,0)`;
    });
    if (fine && !still) {
      ring.x += (mouse.x - ring.x) * 0.16; ring.y += (mouse.y - ring.y) * 0.16;
      cDot.style.transform = `translate3d(${mouse.x}px,${mouse.y}px,0)`;
      cRing.style.transform = `translate3d(${ring.x.toFixed(1)}px,${ring.y.toFixed(1)}px,0)`;
    }
    requestAnimationFrame(loop);
  }
  requestAnimationFrame(loop);
  if (still) addEventListener("scroll", frame, { passive: true });

  fetch("https://api.github.com/repos/XenoORIGIN/xe-launcher/releases/latest", { headers: { Accept: "application/vnd.github+json" } })
    .then(r => (r.ok ? r.json() : null))
    .then(j => { if (j && j.tag_name) { ver = j.tag_name.replace(/^v/, ""); apply(); } })
    .catch(() => {});
})();
