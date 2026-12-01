# Xenion 2.4 — Space wallpapers, livelier seas, sea-glass Settings

Status: draft for Kantaphon's approval · 1 Dec 2026 · branch `sea-a`

## Why

Kantaphon wants Xenion to feel like its own thing, not "like other apps". The wallpaper is what he looks at
all day: he wants it more realistic and more beautiful, and he wants a new kind of wallpaper where the sun and
the moon are where they really are right now. Settings today is a list of glass groups across ~20 pages; he
finds it not smooth enough and too much like every other settings app.

Success: on his Galaxy A16 5G, Home shows a wallpaper that is obviously alive and smooth, the sun/moon match
the real sky for the chosen time zone, and opening Settings feels like part of the same world (glass floating
over the sea), with fluid spring motion.

## Goals

1. **Three new space wallpapers** in the house style (painting + ASCII), all driven by real time:
   - **A — Earth from orbit.** Earth seen from above the chosen zone's city. The day/night line is where it
     really is now (sun direction for the current UTC time). The night side shows city lights drawn as ASCII
     glyphs. The moon sits in the sky at its real phase. Clouds over Earth drift slowly.
   - **B — Moon over Earth's limb.** A large moon above the curve of Earth. Its lit part is the real phase
     and lit from the real sun direction. Earth's limb has a thin atmosphere line; stars behind.
   - **C — Sun & moon orbit map.** A small Earth in the middle with orbit rings. The sun's and the moon's
     markers sit at their real angles (sun = local time of day around the ring; moon = its real position
     relative to the sun, so new moon is next to the sun, full moon opposite). Painted/ASCII "chart" look.
2. **Real sun and moon, offline.** Sun position, moon position and moon phase (illuminated fraction and
   waxing/waning) are computed on the phone (low-precision formulas, about 1° is plenty). No internet, no
   location permission: the place is the city centre of the chosen time zone (the existing `ZoneCentres`
   table, extended).
3. **Time zone for the wallpaper.** A setting "Wallpaper time zone": *Follow phone* (default) or a zone picked
   from a list of cities. Only the space wallpapers use it (the seas keep their fixed mood).
4. **The three seas, more beautiful** (Dusk, Night, Storm keep their identity and their fixed mood):
   - clouds and sky with depth: several cloud layers drifting at different speeds, light falling across them;
   - smoother waves and motion: the moving parts run on the GPU at the chosen frame rate;
   - finer painting and ASCII: denser, sharper ASCII; brush texture; ASCII weight following the light.
5. **Motion settings.** The existing "wallpaper motion" switch applies to all six. New choice
   **Smoothness**: *Battery saver (30 fps)* / *Smooth (60 fps, default)*. Battery saver mode of the phone still
   pauses motion as today.
6. **Settings redesign — "glass floating over the sea"** (style 1 of the mock-ups):
   - pages float over the live wallpaper (not a blurred still), as Liquid Glass cards;
   - the top of the main page is a **live preview of Home** (wallpaper + a few real icons + dock) that
     updates the moment a setting changes (icon style, shape, size, labels, wallpaper, accent);
   - main page is a 2-column grid of glass tiles for the main areas, instead of one long list;
   - spring motion everywhere: tiles press and bounce, pages open from the tile that was tapped (the tile
     grows into the page), going back shrinks it into the tile; lists stagger in;
   - **Xe Studio is hidden for now** (entry on the main page, its search keywords, and the "studio" route are
     not reachable; code stays).

## Non-goals

- No location permission, no network for the sky.
- No new widgets, no changes to Termi, drawer, or Home behaviour.
- The seas do not get real sun/moon (Kantaphon chose: only the new wallpapers).
- No Xe Studio work.

## Anti-goals (would be a failure even if it "works")

- The painted + ASCII identity disappears (looks like a generic shader demo or stock NASA photo).
- Wallpaper stutters on the A16, or drains the battery noticeably at idle (motion must stop when Xenion is not
  on screen, as today).
- Sun/moon visibly wrong (e.g. full moon drawn on a new-moon night, daylight over Bangkok at midnight).
- Settings becomes harder to find things in.

## Constraints

- Android minSdk 29; RuntimeShader (AGSL) needs API 33. The A16 has it. Below 33: the GPU parts fall back to
  the current CPU drawing (15 fps), still correct sun/moon.
- Existing pipeline: `WallpaperController` renders a still bitmap (also set as the system wallpaper and used
  for Liquid Glass); `SeaLayer` draws the moving version over it; `onGlassFrame` feeds glass a 720 px copy.
  New wallpapers must fit the same contract (still picture + moving layer + glass copy).
- Wallpaper ids are persisted (`wallpaperId`); add new ids, never rename old ones. `resolveWallpaperId` must
  accept them. Backups must restore them.
- The still copy set as the phone's system wallpaper must be refreshed for space wallpapers as the sky
  changes (every 15 minutes is enough; the existing `skyBucket` idea), only while the wallpaper is Xenion's.
- Everything test-first (Robolectric + Roborazzi screenshots), full suite green, as in the rest of the repo.
- Bug-fix session already landed on `sea-a` (commit 90669b3): live system-animation setting, paint retry,
  battery-saver re-read. New work builds on it.

## Approaches considered

1. **Extend the current CPU method** — pre-painted layers composited on the CPU at ~15 fps. Least work;
   little gain in smoothness; higher fps costs a lot of battery.
2. **All on the GPU** — every pixel from shaders at 60 fps. Smoothest and most realistic, but the hand-painted
   and ASCII look is hard to keep; risks the anti-goal.
3. **Hybrid (chosen by Kantaphon)** — the painted and ASCII parts are still painted once ahead of time
   (bitmaps), and the moving parts (wave displacement, cloud drift, star twinkle, light glints, atmosphere
   glow, Earth's slow rotation of cloud texture) run in AGSL shaders that sample those bitmaps, at 30 or 60 fps.
   Keeps the identity, gains the smoothness. More work than 1; API < 33 falls back to approach 1.

## Design (decided parts)

### Sky maths (`wallpaper/space/Sky*.kt`, pure Kotlin, unit-tested)
- `sunPosition(instant)`, `moonPosition(instant)`, `moonPhase(instant)` → illuminated fraction 0..1, waxing
  flag, and the bright-limb angle. Low-precision published formulas (sun: NOAA/Astronomical Almanac low
  precision; moon: the simplified Meeus series), checked in tests against known dates (e.g. full and new moons
  of 2026, solstice sunrise in Bangkok).
- `wallpaperZone(settings)`: `ZoneId.systemDefault()` or the chosen zone; place from `ZoneCentres` (extended
  to ~40 cities incl. all of SE Asia; unknown zone → its UTC offset's longitude, latitude 15°).

### Wallpapers
- New ids: `space_earth`, `space_moon`, `space_orbit`. `WallpaperPreset` grows a `Space` kind next to `Sea`.
  The Wallpaper page shows two rows: Seas and Space.
- Each space scene = `SpacePainter.layers(...)` (painted + ASCII bitmaps: Earth day/night textures and
  clouds, moon disc, star field, orbit chart) + `SpaceLayer` composable that animates them (shader when API ≥ 33,
  CPU fallback otherwise) and produces the glass copy like `SeaLayer` does.
- Seas: `SeaPainter` keeps painting; `SeaLayer` gains a GPU path where waves, cloud layers (now 3 banks at
  different speeds) and glints are animated by a shader over the painted rows. ASCII cloud/sea glyphs get a
  finer atlas and light-weighted density.
- Frame rate from the new Smoothness setting; the loop stops exactly when it stops today
  (`seaLoopRuns`: motion on, Xenion visible, no battery saver, system animations on).

### Settings (`settings/ui/*`)
- `SettingsHost` keeps its route stack but draws over the live wallpaper layer with Liquid Glass surfaces.
- New `SettingsHome` main page: live Home preview card on top (uses the real `HomeScreen` cells in a
  non-interactive mini layout, or a faithful mini-render of wallpaper + 4 icons + dock — builder's choice as
  long as it updates instantly), then a 2-column tile grid: Wallpaper, Themes, Appearance, Icons, Home, App
  drawer, Search, Animation, Badges, Gestures, Backup, Help & about. Settings search stays at the top.
- Page transition: container transform from the tapped tile's bounds (spring), reversed on back; respects the
  animation speed setting (Off = instant).
- Shared kit (`SettingsKit`): glass row, glass switch, slider, choice chips restyled to the sea-glass look;
  press = squish spring.
- Xe Studio hidden: removed from `MainEntries`, its route left out of search.
- New rows: Wallpaper page → "Wallpaper time zone" (Follow phone / city list with search) and "Smoothness".

### New settings fields (`XeSettings`)
- `wallpaperZone: String? = null` (null = follow phone), `wallpaperFps: Int = 60` (30 or 60).

## Sessions (Kantaphon asked for parallel sessions)
1. **Bug session** — done (90669b3).
2. **Wallpaper session** — sky maths, space wallpapers, sea upgrade, time zone + smoothness settings fields and
   their two rows on the Wallpaper page. Own git worktree/branch off `sea-a`.
3. **Settings session** — redesign, Xe Studio hidden. Own worktree/branch. Places the Wallpaper page's new
   rows wherever the new layout puts them (the wallpaper session adds them to the current page; the settings
   session restyles that page — merge order: wallpaper first, then settings rebases).
Merge both back to `sea-a`, full suite, signed test build (2.4.0 beta) for the A16. Release only when
Kantaphon says so.

## Left to the builder
- Exact palettes, glyph sets and brush textures (match the existing seas and the website).
- Shader code structure, texture sizes (keep memory within what the seas use today, ~×1.5 at most).
- Which cities go in the time-zone list beyond SE Asia and the existing ones.
- Live preview technique (see above).

## Calls made after the builder review (Claude's calls — Kantaphon, correct any)

1. **System-wallpaper refresh for space wallpapers.** No phone-waking alarms. The still copy is redrawn when
   Home comes back and every 15 minutes while Xenion is on screen, plus a periodic `JobScheduler` job
   (`SkyMirrorJob`, 15 min, runs when Android allows, never wakes the phone) so the lock screen and other apps
   see a roughly current sky. Only while the phone's wallpaper is still Xenion's (`isOurs()`); a LOCK/BOTH
   choice refreshes those too. (The manifest already declares `.wallpaper.SkyMirrorJob` but the class is
   missing — this implements it.)
2. **Behind Settings, every case:** glass over the wallpaper as it is on Home — moving if Home's is moving,
   the still picture otherwise (photo, motion off, lock-screen-only → the still copy). Light theme uses the same
   layout with lighter glass and dark text instead of the paper background.
3. **The style-1 mock-up** (from the chat): wallpaper preview card ~1/4 screen tall with a few real icons and
   the dock on it, label "Live preview"; below it a 2-column grid of rounded translucent tiles (icon + name);
   white text on the glass. Screenshot tests lock the structure, not exact pixels.
4. **Main page layout, top to bottom:** search field · update pill (only when a new version exists) · live
   preview · tile grid (Wallpaper, Themes, Appearance, Icons, Home, App drawer, Search, Animation, Badges,
   Gestures, Backup) · a glass list: Click sounds switch, Report a bug, About, Developer (only when on).
   "How to add widgets" moves into the Home page. Nothing reachable today becomes unreachable except Xe Studio.
5. **Earth's geography (A, B):** real coastlines and lights from Natural Earth 1:110m (public domain), stored
   as a small simplified asset (target < 300 KB), painted in the house style; city lights are ASCII glyphs
   placed from populated-places points, density by size. No photos.
