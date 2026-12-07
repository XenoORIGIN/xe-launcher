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
    f5t: "Wallpapers", f5: "Three seas: dusk with a tall ship, a night sea in ASCII, and a storm. The waves and the ship can move. Use it on Home, the lock screen or both.",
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
    navPrivacy: "Privacy",
    featuresIntro: "Scroll down one topic at a time. The phone changes its screen to match, and the Earth and the Moon behind it move along.",
    m1: "Pick glass quality: High, Normal or Saver. You can also have the glass squish when pressed, and the wallpaper shift as you move.",
    m2: "Sort apps A–Z, most used or newest, hide the ones you don't want to see, and lock the layout so nothing gets dragged by mistake. The search box also does maths and can carry on to a web search. Both can be turned off in Settings.",
    m3: "Set up the grid yourself: columns, rows and the number of apps in the Dock, and add as many pages as you like.",
    m4: "Change the icon size, show or hide app names, choose a dark, light or automatic theme, and pick an accent colour. The theme set in Xe Studio, the companion app, can be picked up too.",
    m5: "Set them apart: one on the Home screen, another on the lock screen, or the same on both.",
    m6: "Back up your layout, categories, settings and wallpaper to a file, and restore it from Settings › Backup and restore.",
    privacyTitle: "What the app asks of your phone",
    privacyLead: "No ads, no trackers, and your usage data stays on the phone. The app only goes online to check for updates and fetch news. Here is what it asks for, and why.",
    p1t: "See the apps on your phone",
    p1: "To build the app drawer, sort apps into categories and search them.",
    p2t: "Time spent in each app (you turn it on)",
    p2: "To put your most-used apps first, and so Termi knows how long you've been on your phone today. It is worked out on the phone. If you leave it off, apps are ranked by how often you open them.",
    p3t: "Internet",
    p3: "Only to check GitHub for a new version and to fetch Xenion news.",
    p4t: "Notifications",
    p4: "Tells you when a new version or news is out. News alerts can be turned off in Settings.",
    p5t: "Start after a restart",
    p5: "So the news check, every 6 hours, carries on after the phone restarts.",
    p6t: "Set the wallpaper",
    p6: "To set the picture you choose as the Home or lock screen wallpaper.",
    p7t: "Uninstall apps",
    p7: "So the Uninstall button works. Android asks you to confirm every time.",
    p8t: "Notification shade and vibration",
    p8: "Opens the notification shade when you set a gesture to, and gives a light buzz when you press.",
    p9t: "Read the theme from Xe Studio",
    p9: "If Xe Studio is installed, Xenion reads the theme set there. Only apps signed with the same key can use this.",
    q5: "Is it really free? Are there ads?",
    a5: "Free, all of it, with no ads. All of the code is on GitHub.",
    q6: "Which phones does it work on?",
    a6: "Android 10 or newer, tested on a Samsung Galaxy A16 5G. The full light-bending glass needs Android 13 or newer; older phones get frosted glass.",
    q7: "Does Xenion collect my data?",
    a7: "Your usage data stays on the phone. The app only goes online to check for updates and fetch news. A problem report is sent as an email only if you tap send.",
    q8: "Will I lose my setup if I change phones?",
    a8: "Back up to a file under Settings › Backup and restore. It holds your layout, categories, settings and wallpaper, and you restore it on the new phone.",
    q9: "What can the gestures do?",
    a9: "Four gestures: swipe up, swipe down, double tap and two-finger swipe down. Each can open the app drawer, the notification shade, search, Settings or Home edit mode. Find them under Settings › Gestures.",
    siteNote: "This site has no ads or trackers. It only contacts GitHub to show the latest version, and remembers just the language you picked, on your device.",
    navWorks: "Work", worksTitle: "Everything we make",
    worksLead: "Apps and sites made under the Xenion name. Some are ready, some are still being built.",
    stReady: "Ready to download", stDev: "In development", stSoon: "Coming soon", forMc: "for Minecraft",
    wHome: "A Liquid Glass Home screen for Android, the one on this page.", wHomeGo: "How to install",
    wMc: "A Minecraft launcher for phones.", wMcGo: "See the project",
    wStudio: "A companion app for setting Xenion's theme. Not open for download yet.",
    wNews: "Xenion news and updates, with alerts in the app.",
    meaning: "comes from the Greek ξένιον, a gift given to a guest.",
    allVersions: "All versions", bug: "Report a problem", credit: "Earth and Moon imagery: NASA. Trirong and Anuphan typefaces (OFL). The 3D phone is drawn in code.",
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

  // ── Header: clear at the top, a dark glass bar once you scroll ────────────────────────────────
  const top = document.querySelector(".top");
  const menu = document.getElementById("menu"), menuBtn = document.getElementById("menu-btn");
  let menuOpen = false;
  function onScroll() {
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
