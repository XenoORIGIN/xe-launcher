(() => {
  const root = document.documentElement;
  const still = matchMedia("(prefers-reduced-motion: reduce)").matches;

  // ── Language: Thai lives in the page; English is swapped in from here ──────────────────────────
  const EN = {
    skip: "Skip to content", navFeatures: "Features", navInstall: "Install", navFaq: "FAQ", downloadShort: "Download",
    name: "ξένιον, a gift given to a guest who has travelled far",
    title: "A Home screen as clear as glass, for Android",
    lead: "Calm, tidy, and see-through: your wallpaper shows through Liquid Glass.",
    download: "Download APK", req: "Android 10 or newer", version: "Latest %s",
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
    dispatchEvent(new CustomEvent("xe:lang", { detail: lang }));
  }
  btn.addEventListener("click", () => { lang = lang === "en" ? "th" : "en"; try { localStorage.setItem("xe-lang", lang); } catch (e) {} apply(); });
  window.xeLang = () => lang;
  apply();

  // ── Smooth scroll ──────────────────────────────────────────────────────────────────────────────
  let lenis = null;
  if (!still && window.Lenis) lenis = new Lenis({ lerp: 0.1, smoothWheel: true });
  document.querySelectorAll('a[href^="#"]').forEach(a => a.addEventListener("click", e => {
    const id = a.getAttribute("href");
    if (id.length < 2) return;
    const el = id === "#top" ? document.body : document.querySelector(id);
    if (!el) return;
    e.preventDefault(); closeMenu();
    if (lenis) lenis.scrollTo(id === "#top" ? 0 : el, { offset: -20, duration: 1.4 });
    else id === "#top" ? scrollTo({ top: 0, behavior: still ? "auto" : "smooth" }) : el.scrollIntoView({ behavior: still ? "auto" : "smooth" });
    history.replaceState(null, "", id === "#top" ? location.pathname : id);
  }));

  // ── Reveals ────────────────────────────────────────────────────────────────────────────────────
  const items = [...document.querySelectorAll(".rv")];
  if (still || !("IntersectionObserver" in window)) items.forEach(el => el.classList.add("in"));
  else {
    const io = new IntersectionObserver(es => es.forEach(e => { if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); } }), { rootMargin: "0px 0px -8% 0px" });
    items.forEach(el => io.observe(el));
  }

  // ── Header reads what it floats over: ink over the painted sky and the paper band, light over the night ─
  const top = document.querySelector(".top"), bar = top.querySelector(".bar");
  const band = document.querySelector(".install"), hero = document.querySelector(".hero");
  const menu = document.getElementById("menu"), menuBtn = document.getElementById("menu-btn");
  let menuOpen = false;
  function onScroll() {
    const b = bar.getBoundingClientRect(), r = band.getBoundingClientRect(), h = hero.getBoundingClientRect(), mid = b.top + b.height / 2;
    const paper = mid > r.top && mid < r.bottom, sky = mid < h.top + h.height * 0.4;
    top.classList.toggle("dark", !paper && !sky);
    top.classList.toggle("scrolled", scrollY > 8);
  }
  addEventListener("scroll", onScroll, { passive: true });
  addEventListener("resize", onScroll);
  onScroll();

  // ── Mobile menu ────────────────────────────────────────────────────────────────────────────────
  function openMenu() {
    menuOpen = true; menu.hidden = false; menuBtn.setAttribute("aria-expanded", "true");
    top.classList.add("menu-open");
    requestAnimationFrame(() => menu.classList.add("open"));
    if (lenis) lenis.stop();
  }
  function closeMenu() {
    if (!menuOpen) return;
    menuOpen = false; menu.classList.remove("open"); menuBtn.setAttribute("aria-expanded", "false");
    top.classList.remove("menu-open");
    setTimeout(() => { if (!menuOpen) menu.hidden = true; }, still ? 0 : 300);
    if (lenis) lenis.start();
  }
  menuBtn.addEventListener("click", () => (menuOpen ? closeMenu() : openMenu()));
  addEventListener("keydown", e => { if (e.key === "Escape" && menuOpen) { closeMenu(); menuBtn.focus(); } });
  matchMedia("(min-width: 761px)").addEventListener("change", e => { if (e.matches) closeMenu(); });

  // ── One loop drives the smooth scroll and tells the 3D scene how fast we move ─────────────────
  if (lenis) (function loop(now) {
    lenis.raf(now);
    window.xeVelocity = lenis.velocity;
    requestAnimationFrame(loop);
  })(performance.now());

  root.classList.add("started");
  dispatchEvent(new Event("xe:start"));

  fetch("https://api.github.com/repos/XenoORIGIN/xe-launcher/releases/latest", { headers: { Accept: "application/vnd.github+json" } })
    .then(r => (r.ok ? r.json() : null))
    .then(j => { if (j && j.tag_name) { ver = j.tag_name.replace(/^v/, ""); apply(); } })
    .catch(() => {});
})();
