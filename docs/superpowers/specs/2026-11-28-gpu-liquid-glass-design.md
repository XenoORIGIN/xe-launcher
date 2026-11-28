# GPU Liquid Glass (Xenion 2.2) — design

## Intent
The owner finds the Liquid Glass over the wallpaper unattractive, and swiping makes the wallpaper inside the
glass jump and the phone lag. He wants it as good as Apple's Liquid Glass. He picked Apple's default
**Clear** look (not Tinted). This round is delivered as an APK file only (no GitHub release, no website).

## Why it is bad today (found in code)
- Dock, widgets, folders and the drawer bar draw the lens on the CPU, pixel by pixel (`LensGlass.render`),
  recomputed on a background thread whenever a panel moves 6 px. During a swipe the picture arrives late, so
  the wallpaper inside the glass jumps and does not match what is behind; the work and allocations cause lag.
- The wallpaper copy the glass reads is only 540 px wide, so it looks soft and blocky.
- The look is busy: thick rim, a dark inner line, cyan and pink fringe strokes, stepped shadows.

## Goals
- Every glass panel over the wallpaper is drawn on the GPU each frame from the wallpaper, so it stays exact
  while swiping Home pages, opening the drawer, popping folders: dock, Home widgets, folders, drawer bottom
  bar with its search bubble (gooey melt kept), drawer top buttons, bento hero tile, clear glass icons,
  widget-edit frame.
- Clear look: wallpaper behind slightly blurred and a little more vivid; a lens band along the edge that bends
  what is behind with a slight colour split; a thin bright specular rim lit from the top-left (opposite edge
  softer); a faint inner glow; automatic darkening over bright wallpapers so white text stays readable; a
  subtle shadow. No fringe strokes, no thick rims.
- No CPU per-pixel work, no per-frame allocations and no recomposition per frame while swiping.
- Light on the rim follows phone tilt (existing `GlassTilt`).

## Non-goals
- No Tinted mode or look toggle.
- Sheets, menus and settings cards (Haze blur over app content) keep their blur; only their rim is restyled
  to the same thin highlight (fringes removed).
- Animated wallpapers stay a still copy inside the glass (ASCII scene refreshed each minute, as today).
- No publishing, no website change.

## Anti-goals
- Glass content lagging or swimming behind its panel during a swipe.
- Visible jank on the Galaxy A16 5G.
- A crash on any phone where the shader fails to compile.

## Constraints
- minSdk 29. `RuntimeShader` exists from API 33; the A16 qualifies, the father's Android 11 phone does not.
- Robolectric: software canvases reject `RuntimeShader`; host SkSL wants `sample(s, p)` instead of `s.eval(p)`;
  uniforms set from Java do not reach the host shader. Previews therefore render through `HardwareRenderer`
  with the same source, rewritten for the host (uniform values inlined as constants).
- Release signing rules unchanged (keystore path/alias, certificate SHA-256 check).

## Approaches
- **A. AGSL shader sampling the wallpaper bitmap, positioned per frame from layout coordinates (chosen).**
  The wallpaper is ours, so the shader can read it directly (`BitmapShader` input) and map each glass pixel to
  the wallpaper with the same mapping the wallpaper layer uses. One draw per panel, all on the GPU. The node
  re-draws when its global position changes (`GlobalPositionAwareModifierNode` → `invalidateDraw`). Same
  pattern already works for the Home drag lens (`home/GlassLens.kt`).
- B. Record the whole backdrop into a graphics layer and apply `RenderEffect` per panel (what backdrop
  libraries do). Works over any content, but more moving parts, a new dependency, and harder to verify here.
- C. Keep the CPU lens and cache/throttle harder. Cannot remove the jump or the cost.

Owner chose the Clear look; approach A is my call (he handed over the how).

## Design
- `design/GlassShader.kt` (rewritten): the AGSL source, a uniform setter, and a host-preview rewriter.
  Shape = rounded rect, optionally smooth-unioned with a circle (the gooey search bubble).
- `design/LiquidGlass.kt`: `Modifier.liquidGlass(...)` becomes a `Modifier.Node` that draws the shader on
  API 33+ hardware canvases and a frosted fallback elsewhere (API 29–32, SAVER quality, shader compile
  failure, software canvases in tests). `LiquidSurface` uses it. `LensPanel` and `LensGlass` are deleted.
- `GooeyBar` draws one glass shape (bar ∪ bubble) through the same node; the lift animates every frame.
- Wallpaper copy for glass: 720 px wide, light blur, slight brighten; the luminance grid for darkening stays.
- `GlassStyle` loses `refraction/chroma/magnify`; the old `refraction()` modifier and `res/raw/glass.agsl` go.
- Left to the builder: exact constants, tuned on preview renders of the real shader.
