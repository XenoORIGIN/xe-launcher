// Aqualis page motion: scroll reveals, smooth wheel scrolling, a hero mark that settles as you scroll
// and leans toward the pointer, a light that follows the pointer across cards, a frosted header and a
// progress line. With reduced motion only the reveals' end state and the header remain.
(() => {
  const root = document.documentElement;
  const still = matchMedia("(prefers-reduced-motion: reduce)").matches;
  const fine = matchMedia("(hover: hover) and (pointer: fine)").matches;
  const bar = document.querySelector(".top");

  // Reveal on scroll, a short stagger between siblings.
  const els = document.querySelectorAll(".rv");
  if (still || !("IntersectionObserver" in window)) els.forEach(e => e.classList.add("in"));
  else {
    const io = new IntersectionObserver(es => es.forEach(e => {
      if (!e.isIntersecting) return;
      const el = e.target, sibs = [...el.parentElement.children].filter(c => c.classList.contains("rv"));
      el.style.transitionDelay = Math.min(sibs.indexOf(el), 5) * 70 + "ms";
      el.classList.add("in"); io.unobserve(el);
      setTimeout(() => (el.style.transitionDelay = ""), 1400);
    }), { threshold: 0.12, rootMargin: "0px 0px -6% 0px" });
    els.forEach(e => io.observe(e));
  }

  if (still) {
    const onScroll = () => bar && bar.classList.toggle("scrolled", scrollY > 8);
    addEventListener("scroll", onScroll, { passive: true }); onScroll();
    return;
  }
  root.classList.add("motion-ready");

  // Smooth scrolling for wheels and trackpads; touch keeps the phone's own scrolling.
  let lenis = null;
  if (window.Lenis) {
    root.style.scrollBehavior = "auto";
    lenis = new Lenis({ lerp: 0.085, smoothWheel: true, wheelMultiplier: 0.9 });
    document.querySelectorAll('a[href^="#"]').forEach(a => a.addEventListener("click", e => {
      const id = a.getAttribute("href");
      if (id.length < 2 || a.getAttribute("aria-disabled") === "true") return;
      const el = document.querySelector(id);
      if (!el) return;
      e.preventDefault();
      lenis.scrollTo(id === "#main" ? 0 : el, { offset: -72, duration: 1.3 });
      history.replaceState(null, "", id);
    }));
  }

  const stage = document.querySelector(".stage");
  const art = document.querySelector(".stage-3d");
  const copy = document.querySelector(".hero-in");
  const progress = document.querySelector(".progress");

  // Pointer: the mark leans toward it (eased); cards get a soft light under it.
  let px = 0, py = 0, tx = 0, ty = 0;
  if (fine) {
    addEventListener("pointermove", e => {
      tx = (e.clientX / innerWidth) * 2 - 1;
      ty = (e.clientY / innerHeight) * 2 - 1;
    }, { passive: true });
    document.querySelectorAll(".card, .panel, .versions, .install, .work").forEach(c => c.addEventListener("pointermove", e => {
      const r = c.getBoundingClientRect();
      c.style.setProperty("--mx", e.clientX - r.left + "px");
      c.style.setProperty("--my", e.clientY - r.top + "px");
    }, { passive: true }));
  }

  let last = -1, lpx = 9, lpy = 9;
  function frame(now) {
    if (lenis) lenis.raf(now);
    px += (tx - px) * 0.06; py += (ty - py) * 0.06;
    const y = lenis ? lenis.animatedScroll : scrollY;
    const vh = innerHeight;
    const moved = Math.abs(y - last) > 0.1, leaned = Math.abs(px - lpx) > 0.001 || Math.abs(py - lpy) > 0.001;
    if (moved || leaned) {
      if (art && stage) {
        // As the stage rises into view it tips up flat and grows a little; past centre it drifts away.
        const r = stage.getBoundingClientRect();
        const c = (r.top + r.height / 2 - vh / 2) / vh;               // 0 when centred, + below, - above
        const enter = Math.max(0, Math.min(1, c * 1.6));
        const leave = Math.max(0, Math.min(1, -c * 1.4));
        art.style.transform =
          `translate3d(0, ${(leave * -60).toFixed(1)}px, 0) rotateX(${(enter * 22 - leave * 12 + py * -7).toFixed(2)}deg) rotateY(${(px * 10).toFixed(2)}deg) scale(${(1 - enter * 0.1 - leave * 0.08).toFixed(3)})`;
      }
      if (moved) {
        const p = Math.min(1, Math.max(0, y / (vh * 0.8)));
        if (copy) { copy.style.transform = `translate3d(0, ${(-p * 30).toFixed(1)}px, 0)`; copy.style.opacity = (1 - p * 0.7).toFixed(3); }
        const max = Math.max(1, document.documentElement.scrollHeight - vh);
        if (progress) progress.style.transform = `scaleX(${(y / max).toFixed(4)})`;
        if (bar) bar.classList.toggle("scrolled", y > 8);
      }
      last = y; lpx = px; lpy = py;
    }
    requestAnimationFrame(frame);
  }
  requestAnimationFrame(frame);
})();
