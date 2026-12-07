// Aqualis page motion: smooth wheel scrolling, a scroll-linked hero, a tile that leans toward the pointer,
// a light that follows the pointer across cards, and a progress line. Nothing runs with reduced motion.
(() => {
  const root = document.documentElement;
  const still = matchMedia("(prefers-reduced-motion: reduce)").matches;
  const fine = matchMedia("(hover: hover) and (pointer: fine)").matches;
  root.classList.add("motion-ready");
  if (still) return;

  // Smooth scrolling for wheels and trackpads; touch keeps the phone's own scrolling.
  let lenis = null;
  if (window.Lenis) {
    root.style.scrollBehavior = "auto";
    lenis = new Lenis({ lerp: 0.09, smoothWheel: true, wheelMultiplier: 0.9 });
    document.querySelectorAll('a[href^="#"]').forEach(a => a.addEventListener("click", e => {
      const id = a.getAttribute("href");
      if (id.length < 2) return;
      const el = document.querySelector(id);
      if (!el) return;
      e.preventDefault();
      lenis.scrollTo(id === "#main" ? 0 : el, { offset: -84, duration: 1.3 });
      history.replaceState(null, "", id);
    }));
  }

  const hero = document.querySelector(".hero");
  const art = document.querySelector(".art-3d");
  const copy = hero && hero.firstElementChild;
  const sky = document.querySelector(".sky");
  const bar = document.querySelector(".top");
  const progress = document.querySelector(".progress");

  // Pointer: the tile leans toward it (eased), cards get a soft light under it.
  let px = 0, py = 0, tx = 0, ty = 0;
  if (fine) {
    addEventListener("pointermove", e => {
      tx = (e.clientX / innerWidth) * 2 - 1;
      ty = (e.clientY / innerHeight) * 2 - 1;
    }, { passive: true });
    document.querySelectorAll(".card, .panel, .versions").forEach(c => c.addEventListener("pointermove", e => {
      const r = c.getBoundingClientRect();
      c.style.setProperty("--mx", e.clientX - r.left + "px");
      c.style.setProperty("--my", e.clientY - r.top + "px");
    }, { passive: true }));
  }

  let last = -1;
  function frame(now) {
    if (lenis) lenis.raf(now);
    px += (tx - px) * 0.06; py += (ty - py) * 0.06;
    const y = lenis ? lenis.animatedScroll : scrollY;
    const vh = innerHeight;
    const max = Math.max(1, document.documentElement.scrollHeight - vh);
    if (Math.abs(y - last) > 0.1 || fine) {
      const p = Math.min(1, Math.max(0, y / (vh * 0.9)));       // hero leaves over most of a screen
      if (art) art.style.transform =
        `translate3d(0, ${(-p * 90).toFixed(1)}px, 0) rotateX(${(py * -8 + p * 18).toFixed(2)}deg) rotateY(${(px * 12 - p * 10).toFixed(2)}deg) scale(${(1 - p * 0.12).toFixed(3)})`;
      if (copy) { copy.style.transform = `translate3d(0, ${(-p * 40).toFixed(1)}px, 0)`; copy.style.opacity = (1 - p * 0.9).toFixed(3); }
      if (sky) sky.style.transform = `translate3d(0, ${(-Math.min(y * 0.08, vh * 0.3)).toFixed(1)}px, 0)`;
      if (progress) progress.style.transform = `scaleX(${(y / max).toFixed(4)})`;
      if (bar) bar.classList.toggle("scrolled", y > 12);
      last = y;
    }
    requestAnimationFrame(frame);
  }
  requestAnimationFrame(frame);
})();
