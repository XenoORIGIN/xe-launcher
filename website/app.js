(() => {
  // Thai lives in the page; English is swapped in from here.
  const EN = {
    navFeatures: "Features", navInstall: "Install", navFaq: "FAQ", downloadShort: "Download", inDev: "In Dev",
    scFolder: "Work", scSearch: "Search apps", scSocial: "Social", scTools: "Tools", scMedia: "Photos & music", scBattery: "Battery", scNoteT: "Note", scNote: "Water the plants before you leave", scUpdate: "A new version is ready. Tap to update.",
    name: "ξένιον, a gift given to a guest who has travelled far",
    title: "A Home screen as clear as glass, for Android",
    lead: "Calm, tidy, and see-through: your wallpaper shows through Liquid Glass.",
    showTitle: "Glass that really bends the light",
    showText: "The dock, folders and widgets bend what's behind them at the edges, like a pane of glass resting on your wallpaper.",
    download: "Download APK", searchHint: "Search apps and the web", req: "Android 10 or newer", version: "Latest %s",

    featuresTitle: "Everything a Home screen should have",
    f1: "The dock, folders and widgets are clear glass that bends the wallpaper at its edges. On Android 13 and newer it's drawn on the GPU; older phones and battery saver get frosted glass.",
    f2t: "Apps sorted for you", f2: "Swipe up to see every app, sorted into categories automatically. Rename, reorder or hide categories. Search finds apps even with typos or the wrong keyboard language.",
    f3t: "Widgets", f3: "Clock, calendar, search, battery, notes and Termi, a pixel pet. Resize from 1×1 to 4×4, and use other apps' widgets too.",
    f4t: "Icons and themes", f4: "Glass, black-and-white or original icons in 5 shapes, plus 3 ready-made themes that change the wallpaper, icons and colour in one tap.",
    f5t: "Wallpapers", f5: "Three seas like the ones on this page: dusk with a tall ship, a night sea in ASCII, and a storm. The waves and the ship can move. Use it on Home, the lock screen or both.",
    f6t: "Easy updates", f6: "Xenion tells you when a new version is out. Install it over the old one and keep your settings. Report a problem by email right from the app.",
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
    meaning: "comes from the Greek ξένιον, a gift given to a guest.",
    allVersions: "All versions", bug: "Report a problem", credit: "Trirong and Anuphan typefaces (OFL). The sea is painted in code.",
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
    document.documentElement.lang = lang;
    nodes.forEach(n => (n.textContent = lang === "en" ? EN[n.dataset.i18n] ?? n.dataset.th : n.dataset.th));
    btn.textContent = lang === "en" ? "ไทย" : "EN";
    verEl.textContent = ver ? (lang === "en" ? EN.version : TH.version).replace("%s", ver) : "";
  }
  btn.addEventListener("click", () => { lang = lang === "en" ? "th" : "en"; try { localStorage.setItem("xe-lang", lang); } catch (e) {} apply(); });
  apply();

  // Content rises into view once; features follow each other in a short wave.
  const still = matchMedia("(prefers-reduced-motion: reduce)").matches;
  const items = [...document.querySelectorAll(".rv")];
  document.querySelectorAll(".list article").forEach((a, i) => a.style.setProperty("--d", (i % 3) * 90 + "ms"));
  if (still || !("IntersectionObserver" in window)) items.forEach(el => el.classList.add("in"));
  else {
    const io = new IntersectionObserver(es => es.forEach(e => { if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); } }), { rootMargin: "0px 0px -8% 0px" });
    items.forEach(el => io.observe(el));
  }

  // The phone leans a little toward the pointer.
  const stage = document.querySelector(".stage");
  if (!still && stage && matchMedia("(hover: hover)").matches) {
    stage.addEventListener("pointermove", e => {
      const r = stage.getBoundingClientRect();
      stage.classList.add("follow");
      stage.style.setProperty("--lx", ((e.clientX - r.left) / r.width * 100).toFixed(1) + "%");
      stage.style.setProperty("--ly", ((e.clientY - r.top) / r.height * 100).toFixed(1) + "%");
      const x = (e.clientX - r.left) / r.width - .5, y = (e.clientY - r.top) / r.height - .5;
      stage.style.setProperty("--ry", (x * 10).toFixed(2) + "deg");
      stage.style.setProperty("--rx", (-y * 8).toFixed(2) + "deg");
    });
    stage.addEventListener("pointerleave", () => { stage.classList.remove("follow"); stage.style.setProperty("--ry", "0deg"); stage.style.setProperty("--rx", "0deg"); });
  }

  // The glass bar reads what it floats over: ink over the painted sky and the paper band, light over the night sea.
  // The phone mock shows the real time and date.
  const tick = () => {
    const d = new Date(), t = d.toLocaleTimeString(lang === "en" ? "en-GB" : "th-TH", { hour: "2-digit", minute: "2-digit" });
    document.querySelectorAll(".clock-now").forEach(e => (e.textContent = t));
    document.querySelectorAll(".date-now").forEach(e => (e.textContent = d.toLocaleDateString(lang === "en" ? "en-GB" : "th-TH", { weekday: "long", day: "numeric", month: "long" })));
  };
  tick(); setInterval(tick, 15000); btn.addEventListener("click", tick);

  const top = document.querySelector(".top"), bar = top.querySelector(".bar"), band = document.querySelector(".install"), hero = document.querySelector(".hero");
  const onScroll = () => {
    const b = bar.getBoundingClientRect(), r = band.getBoundingClientRect(), h = hero.getBoundingClientRect(), mid = b.top + b.height / 2;
    const paper = mid > r.top && mid < r.bottom, sky = mid < h.top + h.height * .4;
    top.classList.toggle("paper", paper);
    top.classList.toggle("dark", !paper && !sky);
    top.classList.toggle("scrolled", scrollY > 8);
  };
  // On a wide screen the phone stays beside the text and acts out each feature as you read it,
  // then steps aside before the paper band.
  const rail = matchMedia("(min-width: 960px) and (min-height: 620px)");
  const stageEl = document.querySelector(".stage");
  const steps = [...document.querySelectorAll(".hero[data-scene], .show[data-scene], .list article[data-step]")];
  if ("IntersectionObserver" in window && stageEl) {
    const sio = new IntersectionObserver(es => es.forEach(e => {
      if (!e.isIntersecting) return;
      stageEl.dataset.scene = e.target.dataset.step || e.target.dataset.scene;
      steps.forEach(s => s.classList.toggle("on", s === e.target));
    }), { rootMargin: "-48% 0px -48% 0px" });
    steps.forEach(s => sio.observe(s));
  }
  const railOff = () => document.documentElement.classList.toggle("rail-off", rail.matches && band.getBoundingClientRect().top < innerHeight * .8);
  addEventListener("scroll", railOff, { passive: true }); rail.addEventListener("change", railOff); railOff();

  addEventListener("scroll", onScroll, { passive: true }); onScroll();

  fetch("https://api.github.com/repos/XenoORIGIN/xe-launcher/releases/latest", { headers: { Accept: "application/vnd.github+json" } })
    .then(r => (r.ok ? r.json() : null))
    .then(j => { if (j && j.tag_name) { ver = j.tag_name.replace(/^v/, ""); apply(); } })
    .catch(() => {});
})();
