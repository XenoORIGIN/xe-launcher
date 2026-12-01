# Sea-Glass Settings Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Rebuild Settings as Liquid Glass floating over the live wallpaper, with a live Home preview, a 2-column tile grid, pages that grow out of the tapped tile, and Xe Studio hidden.

**Architecture:** `SettingsHost` keeps its route stack but draws the real `WallpaperLayer` behind glass (in every theme) instead of a blurred still or paper. The shared kit (`SettingsKit.kt`) is restyled once so every sub-page follows. A new main page composes search, update pill, `HomePreview`, `SettingsTile` grid and a short glass list. Page changes are a spring container transform from the tile's bounds.

**Tech Stack:** Kotlin, Jetpack Compose (animation springs, `onGloballyPositioned`), existing `design/LiquidGlass.kt`, Robolectric + Roborazzi.

**Spec:** `docs/superpowers/specs/2026-12-01-space-wallpapers-settings-design.md` (section "Settings" and "Calls made after the builder review" items 2–4)

## Global Constraints

- Every route reachable today stays reachable, except `studio` (hidden: not on the main page, not in search; code kept).
- "How to add widgets" (`widgets_help`) moves to the Home page settings (`pages/home`).
- Main page order: search · update pill (only when `newVersion != null`) · live preview · tiles (Wallpaper, Themes, Appearance, Icons, Home, App drawer, Search, Animation, Badges, Gestures, Backup) · glass list (Click sounds switch, Report a bug, About, Developer only when `devMode`).
- Behind Settings: the wallpaper as on Home (moving if Home's moves, else the still copy) in dark AND light; light = lighter glass + dark text, no `paper()`.
- Animation speed OFF (or system animations off) → no transform, instant page change.
- Thai and English strings; Thai labels must fit 2-column tiles at font scale 1.3 (ellipsis allowed, never clipped mid-glyph).
- Test-first; `./gradlew -q --stop` before full runs; full suite green after every task.
- Own git worktree on branch `settings-2.4` off `sea-a`. The wallpaper session (branch `wallpapers-2.4`) merges first; you then rebase and keep its Wallpaper-page test tags (`thumb_space_*`, `wallpaper_zone`, `zone_*`, `fps_30`, `fps_60`). Do not push, do not build a release.

## Review Focus

1. Settings opened straight into a sub-page (`settingsRoute = "wallpaper"` from the edit bar, `"bugs"` from the crash sheet): no tile to grow from → fade/scale in, back closes Settings → test in Task 5.
2. Back pressed mid-transition: lands on the right page, no stuck half-grown page → test in Task 5.
3. Light theme over the bright dusk sea: text contrast ≥ 4.5:1 on glass tiles → test in Task 2.
4. Font scale 1.3 with Thai: tile labels don't overflow → test in Task 3.
5. Search still finds every route except Studio → test in Task 4.

---

### Task 1: Hide Xe Studio; move "How to add widgets"

**Files:**
- Modify: `settings/ui/SettingsScreens.kt` (`MainEntries`, `HomePageScreen`)
- Test: `app/src/test/java/com/xenoorigin/xelauncher/settings/SettingsSearchTest.kt`, `StudioScreenTest.kt`

**Interfaces:**
- Produces: `HomePageScreen` has a row with test tag `widgets_help_row` pushing `"widgets_help"`.

- [ ] **Step 1: Failing tests**
```kotlin
@Test fun studioNotFoundBySearch() // SettingsRoot with query "studio" → node with text R.string.xe_studio does not exist; "สตูดิโอ" too
@Test fun studioNotOnMainPage()
@Test fun widgetsHelpReachableFromHomePage() // HomePageScreen → click widgets_help_row → push("widgets_help")
```
Update `StudioScreenTest` so it still tests `StudioScreen` directly (the screen stays in code).
- [ ] **Step 2:** Run the three → FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** PASS; full suite green.
- [ ] **Step 5:** Commit `feat(settings): hide Xe Studio for now; widgets help moves to Home settings`.

### Task 2: Live wallpaper behind glass, in every theme

**Files:**
- Modify: `settings/ui/SettingsHost.kt`, `XeApp.kt` (pass what Home shows into Settings)
- Test: `app/src/test/java/com/xenoorigin/xelauncher/settings/ui/SettingsBackdropTest.kt`

**Interfaces:**
- Produces: `SettingsHost(graph, start, onClose, backdrop: @Composable () -> Unit)`; XeApp passes `{ WallpaperLayer(graph.wallpaper, { Offset.Zero }, animate = <same as Home>, sea = <same as Home>, tint = <same>) }` (after the wallpaper session merges, `moving = movingSceneFor(settings)`, `fps = settings.wallpaperFps`). Test tag `settings_backdrop` on the backdrop box; no `paper()` in either theme.
- Contrast helper: `fun contrastRatio(fg: Color, bg: Color): Double` in `design/Color.kt`.

- [ ] **Step 1: Failing tests**
```kotlin
@Test fun lightTheme_drawsTheWallpaperNotPaper() // XeTheme(dark = false) { SettingsHost(..., backdrop = { Box(Modifier.testTag("fake_wall")) }) } → fake_wall exists
@Test fun darkTheme_drawsTheWallpaper()
@Test fun lightGlassTextIsReadableOverDusk() { val bg = /* composite of the light glass tint over the dusk sea's brightest sky colour (from SeaPainter DUSK palette) */; assertThat(contrastRatio(lightSchemeText, bg)).isAtLeast(4.5) }
```
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement; light glass tint dark enough to pass the contrast test (tune the tint, not the text).
- [ ] **Step 4:** PASS; full suite green.
- [ ] **Step 5:** Commit `feat(settings): Settings floats over the live wallpaper`.

### Task 3: Sea-glass kit and tiles

**Files:**
- Modify: `settings/ui/SettingsKit.kt` (`SettingsPage`, `SettingsGroup`, `ChoiceRow`, `SliderRow`, `NavRow` restyled on `LiquidSurface` with press-squish springs; page title large, left aligned, ASCII wave kept)
- Create: `settings/ui/SettingsTile.kt`
- Test: `app/src/test/java/com/xenoorigin/xelauncher/settings/ui/SettingsTileTest.kt`, `SettingsScreenshotTest.kt` (re-record)

**Interfaces:**
- Produces: `@Composable fun SettingsTile(title: String, icon: Int, tint: Color, onClick: (bounds: Rect) -> Unit, modifier: Modifier = Modifier, subtitle: String? = null)` — reports its window bounds on click (used by Task 5); test tag supplied by caller.

- [ ] **Step 1: Failing tests**
```kotlin
@Test fun tileClick_reportsItsBounds() // click → bounds non-empty and inside the root
@Test fun thaiLabel_atFontScale130_fitsTwoColumns() // 2-col grid at w390dp, fontScale 1.3, title "แอนิเมชันและการเคลื่อนไหว" → text node's width ≤ tile width, maxLines 2
@Test fun pressSquishes() // down → graphicsLayer scale < 1 (read via semantics or a test hook); up → back to 1
```
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement; re-record `SettingsScreenshotTest` and look at every page image.
- [ ] **Step 4:** PASS; full suite green.
- [ ] **Step 5:** Commit `feat(settings): sea-glass kit and tiles`.

### Task 4: Live Home preview and the new main page

**Files:**
- Create: `settings/ui/HomePreview.kt`
- Modify: `settings/ui/SettingsScreens.kt` (`SettingsRoot` rebuilt), `settings/ui/SettingsHost.kt` (passes apps/layout to `SettingsRoot`)
- Test: `app/src/test/java/com/xenoorigin/xelauncher/settings/ui/SettingsRootTest.kt`, `HomePreviewTest.kt`

**Interfaces:**
- Consumes: `SettingsTile`, `HomeLook`, `HomeLayout`, `AppIcon`/`CellContent` from `home/HomeScreen.kt`.
- Produces: `@Composable fun HomePreview(look: HomeLook, layout: HomeLayout, backdrop: @Composable () -> Unit, modifier: Modifier = Modifier)` — non-interactive mini Home (first page's first row of up to 4 apps + dock), test tag `home_preview`, ~1/4 screen tall, label "Live preview"/"ตัวอย่างสด"; `SettingsRoot(s, push: (route: String, from: Rect?) -> Unit, onClose, newVersion, update, look, layout, backdrop)`; tile test tags `tile_<route>`.

- [ ] **Step 1: Failing tests**
```kotlin
@Test fun everyRouteReachable_exceptStudio() // routes = wallpaper, themes, appearance, icons, pages/home, pages/apps, pages/search, animation, badges, gestures, backup via tile_*, plus bugs, about via list rows; developer only when devMode
@Test fun updatePill_onlyWithNewVersion()
@Test fun preview_followsLabelsSetting() // showLabels true → app label text visible inside home_preview; false → not
@Test fun preview_followsIconShape_instantly() // change look.shape → recomposes in the same frame (compare a captured bitmap of home_preview before/after: differs)
@Test fun searchStillFindsRoutes() // "dock" → Home screen entry; "ลิ้นชัก" → App drawer entry; "studio" → none
```
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement. Tile titles reuse existing strings (`R.string.wallpaper`, `themes`, `appearance`, `icons`, `home_screen`, `app_page`, `search_page`, `animation`, `badges_title`, `gestures`, `backup`); add `settings_preview` = "Live preview" / "ตัวอย่างสด".
- [ ] **Step 4:** PASS; full suite green; screenshot of the main page in dark and light, look at both.
- [ ] **Step 5:** Commit `feat(settings): main page with live Home preview and glass tiles`.

### Task 5: Pages grow out of the tile

**Files:**
- Create: `settings/ui/TileTransform.kt`
- Modify: `settings/ui/SettingsHost.kt` (stack entries carry `from: Rect?`; replace the slide `AnimatedContent` with the transform)
- Test: `app/src/test/java/com/xenoorigin/xelauncher/settings/ui/TileTransformTest.kt`

**Interfaces:**
- Produces: `fun pageBounds(progress: Float, from: Rect, full: Rect): Rect` (linear interpolation of edges, progress 0..1 not clamped so spring overshoot works); `fun pageCorner(progress: Float, tileCornerDp: Float = 24f): Float` (24 → 0); spring `dampingRatio = .82f, stiffness = 420f` through `XeMotion.spring(speed, ...)`.

- [ ] **Step 1: Failing tests**
```kotlin
@Test fun boundsAtEnds() { assertThat(pageBounds(0f, tile, full)).isEqualTo(tile); assertThat(pageBounds(1f, tile, full)).isEqualTo(full) }
@Test fun cornerShrinks() { assertThat(pageCorner(0f)).isEqualTo(24f); assertThat(pageCorner(1f)).isEqualTo(0f) }
@Test fun animationOff_pageChangesInOneFrame() // LocalAnimationSpeed OFF, mainClock.autoAdvance = false; click tile_icons; advanceTimeByFrame(); Icons page title displayed
@Test fun openedStraightIntoSubPage_noTile_fadesIn_andBackCloses() // SettingsHost(start = "wallpaper") → back → onClose called once
@Test fun backMidTransition_landsOnMainPage() // click tile, advance 60 ms, press back, settle → main page shown, Icons page gone
```
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement: the page is clipped to `pageBounds` with corner `pageCorner`, content fades in over the first 40 % of progress; back runs the spring to 0 into the same tile; stagger list items as they appear (`appear()` already exists).
- [ ] **Step 4:** PASS; full suite green.
- [ ] **Step 5:** Commit `feat(settings): pages grow out of the tile you tap`.

### Task 6: Rebase on the wallpaper session and finish

**Files:**
- Modify: whatever conflicts in `settings/ui/WallpaperScreen.kt`, `XeApp.kt`

- [ ] **Step 1:** `git rebase wallpapers-2.4` (after it has merged to `sea-a`, rebase on `sea-a`). Keep the wallpaper session's rows and tags; restyle them with the new kit.
- [ ] **Step 2:** In `XeApp.kt` pass `moving = movingSceneFor(settings)` and `fps = settings.wallpaperFps` to the Settings backdrop.
- [ ] **Step 3:** Run `./gradlew -q --stop; ./gradlew -q :app:testDebugUnitTest` → all green, including `WallpaperPageTest`.
- [ ] **Step 4:** Re-record all Settings screenshots; look at each.
- [ ] **Step 5:** Commit `chore(settings): rebase on space wallpapers`.
