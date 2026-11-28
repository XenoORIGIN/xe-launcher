# GPU Liquid Glass Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the CPU lens glass with an Apple-style Clear Liquid Glass drawn by an AGSL shader every frame, exact and smooth while swiping.

**Architecture:** One AGSL shader reads the wallpaper copy as a `BitmapShader` and maps each glass pixel onto it with the wallpaper's own mapping. A `Modifier.Node` draws it, reading its window position at draw time and re-drawing when its global position changes. Phones without `RuntimeShader` (and software canvases) get a frosted fallback drawn from the same copy.

**Tech Stack:** Kotlin, Jetpack Compose (BOM 2025.10.01), AGSL `RuntimeShader` (API 33+), Robolectric 4.16 + Roborazzi, Truth.

**Spec:** `docs/superpowers/specs/2026-11-28-gpu-liquid-glass-design.md`

## Global Constraints

- minSdk 29; shader path only when `Build.VERSION.SDK_INT >= 33`, the canvas is hardware accelerated, quality is not SAVER, and the shader compiled.
- Clear look only; no look toggle. No cyan/pink fringe strokes, no thick rims anywhere.
- No CPU per-pixel work, no per-frame bitmap/array allocation, no recomposition per frame while swiping or lifting the search bubble.
- Host previews: replace `x.eval(` with `sample(x, ` and inline uniform values as constants (host uniforms do not arrive).
- Delivery is an APK file only: no push, no GitHub release, no website change.
- Release signing: `XE_KEYSTORE_PATH=/home/claude/keys/xe-release.jks`, `XE_KEY_ALIAS=xe`, passwords from `/home/claude/keys/password.txt` (never print); certificate SHA-256 `ea0e6430304fb7f9df572e0deaec1b5caaf9b3f70cf9411d8d15b6a182a09c68`.

## Review Focus

- A panel moved only by placement (Home pager swipe, `Modifier.offset {}`) must draw the wallpaper for its new position, not the old one → test in Task 2.
- A panel moved by a `graphicsLayer` translation (drawer sliding up) must also follow → test in Task 2.
- Shader unavailable (API < 33, compile failure, software canvas) must draw the frosted fallback, never crash → test in Task 2.
- No wallpaper copy yet (`GlassCopy.NONE`, still rendering) must draw a light film, never crash → test in Task 2.
- A panel scaled by its layer (folder popping in) must map with the scale, so the wallpaper inside does not slide → test in Task 2 (`glassImageMap` with scale 0.5).

---

### Task 1: The shader and its host preview

**Files:**
- Create: `app/src/main/java/com/xenoorigin/xelauncher/design/GlassAgsl.kt`
- Create: `app/src/test/java/com/xenoorigin/xelauncher/testutil/HostShader.kt`
- Test: `app/src/test/java/com/xenoorigin/xelauncher/design/GlassAgslTest.kt`
- Delete: `app/src/test/java/com/xenoorigin/xelauncher/spike/RuntimeShaderProbeTest.kt`

**Interfaces:**
- Produces:
  - `object GlassAgsl { const val SOURCE: String }` — uniforms: `shader img; float4 rect (cx, cy, hw, hh, local px); float corner; float3 bubble (cx, cy, r; r = 0 → none); float melt; float2 imgOrigin; float imgStep; float3 lens (band px, strength px, chroma fraction); float2 light (unit, direction light comes from); float3 tone (film, dim, vibrancy); float dp`.
  - `data class GlassUniforms(rect: Rect, corner: Float, bubble: Offset = Offset.Zero, bubbleR: Float = 0f, melt: Float = 0f, imgOrigin: Offset, imgStep: Float, band: Float, strength: Float, chroma: Float, light: Offset, film: Float, dim: Float, vibrancy: Float, dp: Float)` with `fun toMap(): Map<String, FloatArray>` and `@RequiresApi(33) fun applyTo(s: RuntimeShader)`.
  - `fun glassLens(dp: Float, minSide: Float): Triple<Float, Float, Float>` = (band = min(22·dp, minSide·0.25), strength = min(14·dp, minSide·0.18), chroma = 0.08).
  - Test util `object HostShader { fun render(source: String, uniforms: Map<String, FloatArray>, inputs: Map<String, Bitmap>, w: Int, h: Int): Bitmap }` (rewrites the source for the host, renders through `RenderNode` + `HardwareRenderer` + `ImageReader`, converts BGRA planes to an ARGB bitmap).

Shader behaviour (the algorithm the tests pin): sdf = smooth-min(round-rect, circle) when bubble r > 0; AA alpha = clamp(0.5 − sd, 0, 1); outward normal from central differences; t = clamp(inside / band); prof = 1 − sqrt(1 − (1 − t)²); sample offset = −normal · strength · prof (toward the centre), R/G/B at (1 ± chroma·prof); image coord = imgOrigin + (p + offset) · imgStep; vibrancy mixes away from luminance; dim darkens, film whitens; rim = smoothstep(1.6·dp, 0, inside) · (0.35 + 0.65·spec), spec = max(n·light, 0)^1.5 + 0.45·max(−n·light, 0)^1.5; faint glow exp(−inside / 8dp); output premultiplied.

- [ ] **Step 1: Write the failing tests** (`GlassAgslTest`, Robolectric NATIVE, sdk 34, wallpaper = 200×400 flat grey 0xFF808080 unless noted, panel rect (100, 60, 80, 40), corner 24, dp 2.75)

```kotlin
@Test fun outsideTheShape_isClear()          // pixel (5, 5) alpha == 0
@Test fun centre_isOpaqueWallpaper()         // pixel (100, 60) alpha 255, |r - 128| <= 12
@Test fun topRim_isBrighterThanCentre_andThanBottomRim() // (100, 21) brighter than (100, 60); (100, 21) brighter than (100, 99)
@Test fun edgeBand_bendsStripes_centreDoesNot() // wallpaper = 4 px vertical stripes; pixel 3 px inside the left edge differs from the unbent sample, centre equals it
@Test fun bubbleMeltsIntoBar()                // bubble (205, 60, 30), melt 30, rect hw 80 → pixel (190, 60) in the gap has alpha > 0; with melt 0 alpha == 0
@Test fun uniformMap_hasEveryUniformOfTheSource() // GlassUniforms(...).toMap().keys == every "uniform float*" name in SOURCE
@Test fun lens_staysThinOnBigPanels()        // glassLens(2.75f, 600f).first == 22 * 2.75f; glassLens(2.75f, 40f).first == 10f
```

- [ ] **Step 2: Run** `/home/claude/bin/gt2 'com.xenoorigin.xelauncher.design.GlassAgslTest'` — Expected: compile FAIL (`GlassAgsl` unresolved).
- [ ] **Step 3: Implement** `GlassAgsl.kt` and `HostShader.kt` per the interfaces above; delete the spike probe.
- [ ] **Step 4: Run** the same command — Expected: 7 tests PASS.
- [ ] **Step 5: Add `GlassLookPreviewTest`** (review only, no assertions beyond non-null): composes a mock Home at 540×1170 — bokeh wallpaper copy, dock (corner 36 dp), a 4×2 widget (corner 28 dp), a 2×2 widget, the drawer bar with bubble at lift 0 and 0.6 — each panel rendered by `HostShader` onto the wallpaper; writes `app/build/glass_preview/home.png`, `bar.png`. Tune constants by viewing the PNGs until it reads as Apple Clear glass.
- [ ] **Step 6: Commit** `feat(glass): AGSL Liquid Glass shader with host previews`.

### Task 2: The glass node

**Files:**
- Modify: `app/src/main/java/com/xenoorigin/xelauncher/design/LiquidGlass.kt` (replace the `composed` `liquidGlass`; keep `GlassBackdrop`, `LocalGlassBackdrop`, `LocalLiquidGlass`, `backdropSource`, `glassDim`, luminance grid)
- Test: `app/src/test/java/com/xenoorigin/xelauncher/design/GlassNodeTest.kt`

**Interfaces:**
- Consumes: `GlassAgsl.SOURCE`, `GlassUniforms`, `glassLens` (Task 1); `home.wallMapping(bmp, screen, parallaxPx): WallMapping`.
- Produces:
  - `data class GlassShapeSpec(val rect: Rect, val corner: Float, val bubble: Offset = Offset.Zero, val bubbleR: Float = 0f, val melt: Float = 0f)`
  - `fun Modifier.glassShape(spec: (Size) -> GlassShapeSpec, film: Float = .06f): Modifier` — node: `DrawModifierNode`, `GlobalPositionAwareModifierNode` (stores coordinates; `invalidateDraw()` when origin or scale changed), `CompositionLocalConsumerModifierNode` (reads `LocalGlassBackdrop`, `LocalGlassStyle`, `GlassTilt`).
  - `fun Modifier.liquidGlass(shape: Shape, film: Float = .06f): Modifier` = `glassShape` with the shape's corner (rounded → its radius; generic outline → 0.22 × short side, clipped to the outline path).
  - `fun glassImageMap(origin: Offset, layerScale: Float, m: WallMapping): Pair<Offset, Float>` = ((origin − m.offset) / m.scale, layerScale / m.scale).
  - `fun glassLight(tilt: Offset): Offset` — unit vector, (−0.6, −0.8) at zero tilt, rotated by tilt.x · 40°.
  - `internal var glassShaderFactory: () -> android.graphics.RuntimeShader?` (default compiles `SOURCE` in `runCatching`, null below API 33) and `internal var glassDrawSpy: ((origin: Offset, scale: Float, shader: Boolean) -> Unit)?` for tests.
- Draw: origin = `coordinates.localToRoot(Offset.Zero)`, scale from `localToRoot(Offset(w, 0))`; skip when w or h < 1. Shader path when allowed (Global Constraints) and a wallpaper copy exists; otherwise fallback: wallpaper region via `drawImage` + dim + film + thin rim stroke + glow; no copy → white film 0.16 + rim. Soft shadow: two outlines offset 1.5 dp / 3 dp at alpha 0.06 / 0.035. Then `drawContent()`.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun imageMap_followsOriginAndScale()   // glassImageMap(Offset(100f, 200f), 1f, WallMapping(2f, Offset(-50f, -30f))) == (Offset(75f, 115f), .5f); with layerScale .5f → step .25f
@Test fun light_comesFromTopLeft_andTurnsWithTilt() // glassLight(Offset.Zero) ≈ (-.6, -.8); glassLight(Offset(1f, 0f)).x > -.6f
@Test fun placementMove_redrawsWithNewOrigin() // Box(Modifier.offset { IntOffset(x, 0) }) { Box(Modifier.size(80.dp).liquidGlass(RoundedCornerShape(20.dp))) }; set x = 0 then 300 → last spy origin.x moves by 300 px
@Test fun layerMove_redrawsWithNewOrigin()     // same with graphicsLayer { translationY = y }, y 0 → 500 → last spy origin.y moves by 500 px
@Test fun noShader_drawsFallback_withoutCrash() // glassShaderFactory = { null }; capture → spy shader == false; centre pixel not transparent
@Test fun noWallpaperCopy_drawsFilm_withoutCrash() // GlassBackdrop({ null }, ...) → capture succeeds, centre pixel alpha > 0
@Test fun zeroSize_drawsNothing()              // Modifier.size(0.dp).liquidGlass(...) → spy never called
```

- [ ] **Step 2: Run** `/home/claude/bin/gt2 'com.xenoorigin.xelauncher.design.GlassNodeTest'` — Expected: compile FAIL (`glassShape` unresolved).
- [ ] **Step 3: Implement** the node in `LiquidGlass.kt` per the interfaces; remove the old `liquidGlass(shape, film, body, rimOn)` (callers in `AppIcon.kt:127`, `WidgetUi.kt:50`, `HomeScreen.kt:395` keep compiling with the new signature).
- [ ] **Step 4: Run** the same command — Expected: 7 tests PASS.
- [ ] **Step 5: Commit** `feat(glass): glass node drawn per frame from layout position`.

### Task 3: Panels use the node; the CPU lens goes

**Files:**
- Modify: `design/LiquidGlass.kt` (`LiquidSurface`), `design/Glass.kt` (drop `refraction`, `chroma`, `magnify` from `GlassStyle` and `glassStyleFor`; `GlassSurface` without `.refraction`), `drawer/AppDrawer.kt` (`LensIconButton`, bento hero keep `LiquidSurface`)
- Delete: `design/LensGlass.kt`, `design/GlassShader.kt`, `res/raw/glass.agsl`, `test/.../design/LensGlassTest.kt`
- Test: `test/.../design/LiquidGlassTest.kt` (update)

**Interfaces:**
- Consumes: `Modifier.liquidGlass(shape, film)` (Task 2).
- Produces: `LiquidSurface(shape, modifier, content)` = `Box(modifier.liquidGlass(shape, film = .06f), content = content)` when a wallpaper copy exists or `LocalLiquidGlass` is true; `GlassSurface` otherwise.

- [ ] **Step 1: Update `LiquidGlassTest`**: drop assertions on `LensPanel`/lens pictures; add `@Test fun liquidSurface_usesTheGlassNode()` — with a backdrop provided, `LiquidSurface` draws (spy called once per frame for it).
- [ ] **Step 2: Run** `/home/claude/bin/gt2 'com.xenoorigin.xelauncher.design.LiquidGlassTest'` — Expected: FAIL (spy never called: `LensPanel` still draws).
- [ ] **Step 3: Implement** the changes above; fix compile errors in tests referencing removed fields (`GlassStyleTest`).
- [ ] **Step 4: Run** `/home/claude/bin/gt2 'com.xenoorigin.xelauncher.design.*'` — Expected: all PASS.
- [ ] **Step 5: Commit** `refactor(glass): panels on the GPU glass node, CPU lens removed`.

### Task 4: The gooey drawer bar on the node

**Files:**
- Modify: `drawer/GooeyBar.kt`
- Test: `test/.../drawer/GooeyBarShotTest.kt` (update)

**Interfaces:**
- Consumes: `Modifier.glassShape(spec, film)`, `GlassShapeSpec` (Task 2).
- Produces: unchanged `GooeyBar(onSearch, modifier, lift: Float? = null, bar)`. Spec lambda: rect = bar (left part, bottom aligned, height 66 dp, corner 33 dp); bubble centre = (w − 31 dp, barCy − lift · 42 dp), r = 31 dp; melt = 34 dp · (1 − 0.3 · lift). `lift`/`anim.value` read only inside draw and `offset {}` lambdas.

- [ ] **Step 1: Update `GooeyBarShotTest`**: remove `lensDispatcher`; keep `tapOpensSearch`, `layoutHeight_isBarHeight`; add `@Test fun liftingTheBubble_doesNotRecompose()` — count recompositions of the `GooeyBar` content via a `SideEffect` counter in the `bar` slot while animating lift 0 → 1; expect ≤ 2.
- [ ] **Step 2: Run** `/home/claude/bin/gt2 'com.xenoorigin.xelauncher.drawer.GooeyBarShotTest'` — Expected: FAIL (unresolved `lensDispatcher` removed / recomposes every frame).
- [ ] **Step 3: Implement** per interfaces.
- [ ] **Step 4: Run** the same command — Expected: PASS.
- [ ] **Step 5: Commit** `feat(glass): gooey drawer bar drawn by the shader`.

### Task 5: Sharper wallpaper copy, matching rims elsewhere

**Files:**
- Modify: `wallpaper/WallpaperRenderer.kt` (`glassBackdrop`: 720 px wide, blur radius 2, brighten 8 %), `design/Glass.kt` (`glassFilmAndRim`: remove the two fringe strokes and the 4.5× lip; keep a 1 dp rim and a soft top glow)
- Test: `test/.../wallpaper/WallpaperControllerTest.kt` (update width), `test/.../design/RimTintTest.kt` (still passes)

- [ ] **Step 1: Update test**: `glassBackdrop(src).width == 720`.
- [ ] **Step 2: Run** `/home/claude/bin/gt2 'com.xenoorigin.xelauncher.wallpaper.WallpaperControllerTest'` — Expected: FAIL (540).
- [ ] **Step 3: Implement** per Files.
- [ ] **Step 4: Run** `/home/claude/bin/gt2 'com.xenoorigin.xelauncher.wallpaper.*'` and `... design.*` — Expected: PASS.
- [ ] **Step 5: Commit** `feat(glass): 720 px glass copy, thin rims on sheets`.

### Task 6: Show, verify, build

- [ ] **Step 1:** Re-run `GlassLookPreviewTest`; send `home.png` and `bar.png` to the owner as a draft (proactive).
- [ ] **Step 2:** Full suite: `./gradlew --stop; rm -rf app/build/test-results/testDebugUnitTest; ./gradlew :app:testDebugUnitTest -q`, sum the XML results — Expected: 0 failures. Restore `app/src/test/screenshots/ascii_wallpapers.png` with `git checkout`.
- [ ] **Step 3:** Build signed release with `XE_VERSION=2.2.1 GITHUB_RUN_NUMBER=27`; verify the certificate digest and `application-label:'Xenion'` with apksigner/aapt2.
- [ ] **Step 4:** Commit locally (no push); send `Xenion-2.2.1.apk` with `SendUserFile`.
