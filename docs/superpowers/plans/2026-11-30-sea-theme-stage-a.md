# Sea theme, stage A (2.3.0-a) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace every old wallpaper with three painted-sea wallpapers (still or moving), re-theme the app's colours and fonts to match the website, cut the themes to three, and turn the About easter egg into a Termi captain's hat.

**Architecture:** One painter (`SeaPainter`) ports the website's `website/sea.js` to `android.graphics.Canvas`. It draws a still bitmap (system wallpaper, Liquid Glass copy, thumbnails) and pre-painted layers that `SeaLayer` moves on Home at about 15 fps when motion is on. The wallpaper model shrinks to one `Sea` type. Saved settings from 2.2.x go through a one-time, versioned migration.

**Tech Stack:** Kotlin, Jetpack Compose, android.graphics Canvas, kotlinx.serialization, Robolectric + Roborazzi tests, Gradle (`./gradlew :app:testDebugUnitTest`).

**Spec:** `docs/superpowers/specs/2026-11-30-xenion-sea-rework-design.md` (sections 1, 2, the easter-egg part of 1, and the delivery order). Stages B (glass) and C (animation + Home crash) get their own plans after Kantaphon tries this APK.

## Global Constraints

- minSdk 29, targetSdk 36; must install over 2.2.4 (same signing key, versionCode > 30).
- Exactly three wallpapers: `sea_dusk` (dusk sea + three-masted ship), `sea_night` (night sea in ASCII), `sea_storm` (stormy rain sea, painting + ASCII). No gallery import, no live sky, no old ASCII scenes, no secret wallpaper.
- Motion is a setting (`wallpaperMotion`, default on). Moving only while Home is visible, the screen is on and battery saver is off. The system (lock-screen) wallpaper is always still.
- Palette: night `#15131A`, ink `#1B1820`, parch `#ECE4D3`, sea `#9DB4C8`, gold `#E2C98F`, dusk `#B8B4CB` → `#E9D3BE`.
- Fonts: headings Trirong, body Anuphan (OFL), replacing `xe_*`.
- Three themes, one per wallpaper. Default accent = sea.
- The ASCII colour setting (mono / real colours / accent) stays and colours the ASCII in `sea_night` and `sea_storm`.
- Easter egg unlocks Termi item `CAPTAIN`; anyone with `novaUnlocked = true` already has it.
- No push, no GitHub release, no live website. Deliver a signed APK file only.
- All existing tests stay green. Tests tied to removed wallpapers and themes are deleted or rewritten, never skipped.

## Review Focus

1. Settings JSON saved by 2.2.x that names a removed wallpaper (`aurora`, `ascii_lake`, `live_sky`, `image:imported_123.png`) or carries removed fields (`liveSkyLock`, `asciiColor`): Home must open on `sea_dusk` with no crash. Test in Task 3.
2. A backup exported from 2.2.x and restored through Backup: same migration path as a stored file. Test in Task 3 (`importJson`).
3. Battery saver on, screen off or another app in front while motion is on: the frame loop stops. Test in Task 4 (`seaLoopRuns`).
4. Very tall, very wide, landscape and tablet sizes: the painting fills every pixel and the ship keeps its proportions. Test in Task 1.
5. Light mode: secondary text on parchment still reads (contrast ≥ 4.5:1). Test in Task 6.

---

### Task 1: SeaPainter — the three paintings

**Files:**
- Create: `app/src/main/java/com/xenoorigin/xelauncher/wallpaper/sea/SeaScene.kt`
- Create: `app/src/main/java/com/xenoorigin/xelauncher/wallpaper/sea/SeaPainter.kt`
- Create: `app/src/main/res/drawable-nodpi/sea_ship.png` (the ship from `website/sea.js` `SHIP`, rendered transparent, about 900 px wide, with `tools/render_ship.py` run through headless Chrome)
- Create: `tools/render_ship.py`
- Test: `app/src/test/java/com/xenoorigin/xelauncher/wallpaper/sea/SeaPainterTest.kt`

**Interfaces:**
- Produces:
  - `enum class SeaScene { DUSK, NIGHT, STORM }`
  - `class SeaLayers(val w: Int, val h: Int, val horizon: Float, ...)`: pre-painted layer bitmaps; fields are the builder's call
  - `object SeaPainter`
    - `fun layers(ctx: Context, scene: SeaScene, w: Int, h: Int): SeaLayers`
    - `fun drawFrame(c: Canvas, l: SeaLayers, t: Float, ascii: AsciiTint)`
    - `fun still(ctx: Context, scene: SeaScene, w: Int, h: Int, ascii: AsciiTint): Bitmap`, which is `drawFrame` at `t = 0`
  - `data class AsciiTint(val mode: com.xenoorigin.xelauncher.settings.AsciiColor, val accent: Int)`

Port `website/sea.js` as it stands: `paintSky`, `puff`, `paintCloudBank` + `asciiCloud`, `paintRow`, `waterText`/`swell`, the rain, and `paintStars`. Use a seeded RNG so the same size always gives the same picture. ASCII is drawn with `Canvas.drawText` in `Typeface.MONOSPACE`.

Ruling, recorded against the spec: the old pixel-glyph ASCII engine is not reused. Its fixed glyph grid can't draw the website's perspective rows, which shrink toward the horizon.

- **DUSK:** the website hero. Ship at 55% across, about 30% of the width.
- **NIGHT:** the website's phone ASCII wallpaper, scaled to full screen. Gradient `#1E2233` → `#3A3B52` → `#141621`, twinkling `+ * .` stars, `( )` moon, `_` horizon, and ASCII swell below. No painted sea.
- **STORM:** sky `#6E7183` → `#9A9CA8`, a heavy cloud bank, taller rows whose crests are foam, dense diagonal ASCII rain over everything, and the ship at 18% width, far off at 28% across.

`AsciiTint`: MONO = parch/grey, REAL = the website colours, ACCENT = the accent at the same alphas.

- [ ] **Step 1: Write the failing tests** in `SeaPainterTest`:

```kotlin
@Test fun duskTopIsLavenderAndSeaDarkerBelow() {
    val b = SeaPainter.still(ctx, SeaScene.DUSK, 360, 780, AsciiTint(AsciiColor.REAL, 0))
    val top = b.getPixel(180, 4); val low = b.getPixel(180, 770)
    assertTrue(Color.blue(top) > Color.red(top))          // #B8B4CB-ish
    assertTrue(luma(low) < luma(top) - 60)
}
@Test fun nightIsDark() = assertTrue(luma(SeaPainter.still(ctx, SeaScene.NIGHT, 360, 780, tint).getPixel(180, 40)) < 70)
@Test fun stormSitsBetween() { val l = avgLuma(SeaPainter.still(ctx, SeaScene.STORM, 360, 780, tint)); assertTrue(l in 60.0..170.0) }
@Test fun sameSizeSamePicture() = assertTrue(SeaPainter.still(ctx, SeaScene.DUSK, 200, 400, tint).sameAs(SeaPainter.still(ctx, SeaScene.DUSK, 200, 400, tint)))
@Test fun fillsEveryPixelAtOddSizes() = listOf(1080 to 2400, 2400 to 1080, 1600 to 2560, 320 to 1200).forEach { (w, h) ->
    val b = SeaPainter.still(ctx, SeaScene.DUSK, w, h, tint); assertEquals(0, transparentPixels(b)) }
@Test fun motionMovesTheWater() { val l = SeaPainter.layers(ctx, SeaScene.DUSK, 360, 780)
    assertFalse(frame(l, 0f).sameAs(frame(l, 1f))) }
```

- [ ] **Step 2: Run them and watch them fail.** `./gradlew :app:testDebugUnitTest --tests '*SeaPainterTest*'` → compilation fails, because `SeaPainter` doesn't exist yet.
- [ ] **Step 3: Render the ship.** Run `python3 tools/render_ship.py`. It loads the `SHIP` svg string from `website/sea.js` in Chrome, screenshots it on a transparent background, and writes `sea_ship.png`. Open the PNG and check it.
- [ ] **Step 4: Implement `SeaScene.kt` and `SeaPainter.kt`.**
- [ ] **Step 5: Run the tests.** The same command → PASS.
- [ ] **Step 6: Add a record-only `SeaShotTest`.** It writes `src/test/screenshots/sea_wallpapers.png`: all three scenes side by side at 360×780. Run it with `-Proborazzi.test.record=true` and look at the picture next to the website hero. Adjust until it reads as the same painting.
- [ ] **Step 7: Commit** with `feat(sea): painter for the three sea wallpapers`.

### Task 2: Wallpaper model, renderer and controller shrink to the sea

**Files:**
- Modify: `wallpaper/WallpaperPreset.kt` (replace whole file)
- Modify: `wallpaper/WallpaperRenderer.kt`. `render` goes through `SeaPainter.still`. Delete `mesh`, `bokeh`, `abstract`, `liquid`, `sky`, `ascii`, `image` and `asciiOrigin`. Keep `compose`, `backdrop`, `glassBackdrop`, `boxBlur` and `centerCrop` if anything still calls them.
- Modify: `wallpaper/WallpaperController.kt`. Remove `refreshLiveSky`, `refreshLockSky`, `reapplyAscii`, `asciiGlass`, `importFromUri`, `applyImage`, `imports`, `deleteImport` and `pruneImports`. Add `fun deleteLegacyFiles()`.
- Delete: `wallpaper/LiveSkyWallpaper.kt`, `wallpaper/LiveSkyLayer.kt`, `wallpaper/ascii/` (all), `res/xml/live_sky_wallpaper.xml`, the `LiveSkyWallpaperService` entry in `AndroidManifest.xml`, and `XeApplication`'s `watchScreenOn` call
- Keep: `wallpaper/Sky.kt` and `SunTimes.kt`. Termi and `RimTint` use them.
- Delete tests: `AsciiWallpaperScreenTest`, `AsciiScenesTest`, `AsciiLayerTest`, `AsciiRendererTest`, `AsciiFieldTest`, `BokehWallpaperTest`, `LiveSkyLayerTest`, `LiveSkyWallpaperTest`, `WallpaperArtTest`. Rewrite: `WallpaperPresetTest`, `WallpaperControllerTest`.

**Interfaces:**
- Consumes: Task 1 `SeaScene`, `SeaPainter.still`, `AsciiTint`.
- Produces:
  - `sealed interface WallpaperPreset { val id: String; val name: String; data class Sea(override val id: String, override val name: String, val scene: SeaScene) : WallpaperPreset }`
  - `const val SEA_DUSK_ID = "sea_dusk"; const val SEA_NIGHT_ID = "sea_night"; const val SEA_STORM_ID = "sea_storm"`
  - `fun allWallpapers(): List<WallpaperPreset.Sea>`, in the order dusk, night, storm, with names "Dusk Sea", "Night Sea", "Storm"
  - `fun resolveWallpaperId(id: String): String`. Unknown ids → `SEA_DUSK_ID`.
  - `fun sceneFor(s: XeSettings): SeaScene`
  - `fun glassCopyFor(s: XeSettings): GlassCopy`. `GlassCopy` becomes `{ WALLPAPER, NONE }`.
  - `WallpaperController.apply(preset: WallpaperPreset.Sea, target: WallpaperTarget)`, which renders a still and sets the system wallpaper for the target
  - `WallpaperController.deleteLegacyFiles()` deletes `imported_*` files.

- [ ] **Step 1: Write failing tests.**

```kotlin
@Test fun onlyTheThreeSeas() = assertEquals(listOf("sea_dusk", "sea_night", "sea_storm"), allWallpapers().map { it.id })
@Test fun unknownIdsFallBackToDusk() = listOf("aurora", "ascii_lake", "live_sky", "image:imported_1.png", "").forEach { assertEquals("sea_dusk", resolveWallpaperId(it)) }
@Test fun knownIdsStay() = assertEquals("sea_storm", resolveWallpaperId("sea_storm"))
@Test fun legacyImportsAreDeleted() { /* write imported_a.png + current.png into the controller dir; deleteLegacyFiles(); only current.png remains */ }
```

- [ ] **Step 2: Run them.** `./gradlew :app:testDebugUnitTest --tests '*WallpaperPresetTest*' --tests '*WallpaperControllerTest*'` → FAIL (compile).
- [ ] **Step 3: Implement.** Delete the listed files. Fix every compile error in `XeApp.kt`: drop the live-sky scheduling `LaunchedEffect`s (around lines 400–410), the `asciiNeedsRedraw` call and `homeAscii`.
- [ ] **Step 4: Run the tests.** The same command → PASS. Then `./gradlew :app:compileDebugKotlin` → BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** with `refactor(wallpaper): only the three sea wallpapers`.

### Task 3: Settings — motion switch and the one-time migration

**Files:**
- Modify: `settings/XeSettings.kt`. Change the `wallpaperId` default to `"sea_dusk"` and the `accent` default to `0xFF9DB4C8`. Add `wallpaperMotion: Boolean = true` and `schema: Int = 0`. Remove `liveSkyLock`. Document `novaUnlocked` as "the About easter egg was found".
- Create: `settings/Migration.kt`
- Modify: `settings/SettingsStore.kt`. `decode()` returns `parsed.migrated()`.
- Test: `app/src/test/java/com/xenoorigin/xelauncher/settings/MigrationTest.kt`

**Interfaces:**
- Produces: `const val SETTINGS_SCHEMA = 3`, `fun XeSettings.migrated(): XeSettings`.

Migration rules for `schema < 3`:
- Set `wallpaperId = resolveWallpaperId(wallpaperId)`.
- If `accent == 0xFFFFFFFF` (the old default), set it to sea.
- Set `schema = 3`.

A settings object already at schema 3 is returned unchanged, so a user can still pick white later.

- [ ] **Step 1: Write failing tests.**

```kotlin
@Test fun oldFileMovesToTheSea() {
    val s = SettingsStore.decode("""{"wallpaperId":"ascii_lake","accent":4294967295,"novaUnlocked":true,"liveSkyLock":true,"asciiColor":"ACCENT"}""")
    assertEquals("sea_dusk", s.wallpaperId); assertEquals(0xFF9DB4C8, s.accent); assertTrue(s.novaUnlocked); assertEquals(3, s.schema)
    assertEquals(AsciiColor.ACCENT, s.asciiColor)
}
@Test fun importedPhotoIdMovesToTheSea() = assertEquals("sea_dusk", SettingsStore.decode("""{"wallpaperId":"image:imported_9.png"}""").wallpaperId)
@Test fun chosenColourKept() = assertEquals(0xFFE2C98F, SettingsStore.decode("""{"accent":4293052815}""").accent)
@Test fun whiteChosenAfterMigrationStays() = assertEquals(0xFFFFFFFF, SettingsStore.decode("""{"schema":3,"accent":4294967295}""").accent)
@Test fun freshInstallIsDuskWithMotion() = SettingsStore.decode(null).let { assertEquals("sea_dusk", it.wallpaperId); assertTrue(it.wallpaperMotion) }
@Test fun restoredBackupIsMigrated() = runTest { store.importJson("""{"wallpaperId":"supernova"}"""); assertEquals("sea_dusk", store.current().wallpaperId) }
```

- [ ] **Step 2: Run them.** `./gradlew :app:testDebugUnitTest --tests '*MigrationTest*'` → FAIL.
- [ ] **Step 3: Implement.** Then call `graph.wallpaper.deleteLegacyFiles()` once at startup in `XeApp.kt`. If the system wallpaper is ours and the saved id changed, also re-apply the resolved wallpaper in the same effect.
- [ ] **Step 4: Run the tests** → PASS.
- [ ] **Step 5: Commit** with `feat(settings): move 2.2 settings onto the sea`.

### Task 4: SeaLayer on Home

**Files:**
- Create: `wallpaper/sea/SeaLayer.kt`
- Modify: `wallpaper/WallpaperLayer.kt`. Drop the `liveSky` and `ascii` params and draw `SeaLayer` when Home shows our wallpaper.
- Modify: `XeApp.kt`. Pass `sceneFor(settings)`, `settings.wallpaperMotion` and `AsciiTint(settings.asciiColor, settings.accent.toInt())`.
- Test: `app/src/test/java/com/xenoorigin/xelauncher/wallpaper/sea/SeaLayerTest.kt`

**Interfaces:**
- Consumes: Task 1 `SeaPainter.layers`/`drawFrame`, Task 2 `sceneFor`, Task 3 `wallpaperMotion`.
- Produces:
  - `@Composable fun SeaLayer(scene: SeaScene, parallaxPx: () -> Offset, moving: Boolean, tint: AsciiTint, modifier: Modifier = Modifier)`
  - `fun seaLoopRuns(moving: Boolean, visible: Boolean, powerSave: Boolean): Boolean`, which is true only when all three allow it.

How it works:
- Layers are built off the main thread at the drawn size (`WALL_SCALE`), keyed on scene and size.
- One frame is drawn into a reusable bitmap every 66 ms, off the main thread, while `seaLoopRuns` is true.
- When it's false, it shows the `t = 0` frame.
- Parallax is applied in `graphicsLayer`, as `WallpaperLayer` does today.
- Use the app's existing power-save signal (`design/PowerSave.kt`) and lifecycle `STARTED` for visibility.

- [ ] **Step 1: Write failing tests.**

```kotlin
@Test fun loopOnlyWhenAllowed() {
    assertTrue(seaLoopRuns(true, true, false))
    assertFalse(seaLoopRuns(false, true, false)); assertFalse(seaLoopRuns(true, false, false)); assertFalse(seaLoopRuns(true, true, true))
}
@Test fun stillWhenMotionOff() { /* compose SeaLayer(moving=false) in Robolectric, advance 2 s of mainClock: no new frame drawn (frame counter stays 1) */ }
```

- [ ] **Step 2: Run them.** `./gradlew :app:testDebugUnitTest --tests '*SeaLayerTest*'` → FAIL.
- [ ] **Step 3: Implement** and wire into `WallpaperLayer` and `XeApp`.
- [ ] **Step 4: Run them** → PASS. Then run the whole suite. Expected: green, except the tests that Tasks 5–7 rewrite.
- [ ] **Step 5: Commit** with `feat(sea): moving sea on Home`.

### Task 5: Wallpaper screen

**Files:**
- Modify: `settings/ui/WallpaperScreen.kt` (rewrite)
- Strings: `res/values/strings.xml` and `res/values-th/strings.xml`. Add `wallpaper_motion` ("Moving wallpaper" / "วอลเปเปอร์ขยับ") and `wallpaper_motion_desc` ("Waves, ship and rain move while you're on Home" / "คลื่น เรือ และฝนจะขยับตอนอยู่หน้าโฮม"). Remove strings left unused by the deleted screens.
- Rewrite tests: `WallpaperSheetTest`, `FunScreensTest` (only the parts touching wallpapers).

The screen has:
- Three large cards, each a `SeaPainter.still` thumbnail at card size, built off the main thread, with the name below and the chosen card ringed in the accent.
- The motion switch.
- The ASCII colour chips (mono / real / accent), shown when Night Sea or Storm is chosen.
- The existing apply sheet with Home / Lock / Both.

No import button, no live-sky offer and no per-type sliders.

- [ ] **Step 1: Write failing tests** (Robolectric compose):
  - `showsThreeCards` asserts nodes with text "Dusk Sea", "Night Sea" and "Storm".
  - `motionSwitchWritesSetting` taps the switch, then asserts `wallpaperMotion == false`.
  - `noImportButton` asserts there's no node with the old import string.
- [ ] **Step 2: Run them** → FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run them** → PASS.
- [ ] **Step 5: Commit** with `feat(settings): wallpaper screen for the sea`.

### Task 6: Colours, fonts and the ASCII wave

**Files:**
- Modify: `design/Color.kt`. `XeColors` gains `Night`, `Ink` (now `#1B1820`), `Parch`, `Sea`, `Gold`, `DuskTop`, `DuskLow`.
  - `Accents` = sea `0xFF9DB4C8`, parch `0xFFECE4D3`, gold `0xFFE2C98F`, rose `0xFFF2CDC6`, slate `0xFF8592AC`, deep `0xFF5E7286`.
  - `xeScheme`: dark = parch text, parch at 72% secondary, night background. Light = ink text, ink at 68% secondary, parch background.
- Modify: `design/Theme.kt`. The m3 background and surface use night/parch.
- Modify: `design/Type.kt`. `XeFont` = Anuphan 400/500/600 (Bold maps to 600). New `XeSerif` = Trirong 500/600. `LargeTitle` and `Title` use `XeSerif`.
- Create: `app/src/main/res/font/anuphan_regular.ttf`, `anuphan_medium.ttf`, `anuphan_semibold.ttf`, `trirong_medium.ttf`, `trirong_semibold.ttf`, plus `app/src/main/assets/licenses/OFL-Anuphan.txt` and `OFL-Trirong.txt`. Fetch the OFL sources from `github.com/google/fonts` (`ofl/anuphan`, `ofl/trirong`). Make static instances of the variable Anuphan with `fonttools varLib.instancer`, using `tools/fonts.sh`.
- Delete: `res/font/xe_*.ttf`, once nothing references them.
- Create: `design/Paper.kt`, with `fun Modifier.paper(): Modifier`. It's parch plus faint grain from one cached 128 px noise tile at 5% alpha, used as the page background in light mode.
- Modify: `design/Components.kt`.
  - Add `@Composable fun AsciiWave(color: Color = LocalXeScheme.current.accent)`. It draws `.-~^~-._.-~^~-.` in monospace, 18 sp.
  - Show it under the large title in `SettingsPage`.
  - Wherever a settings row folds open, use `[+]`/`[-]` text in place of the chevron.
- Test: `app/src/test/java/com/xenoorigin/xelauncher/design/SeaColorsTest.kt`

- [ ] **Step 1: Write failing tests.**

```kotlin
@Test fun darkIsNightAndParchment() = xeScheme(true, XeColors.Sea).let { assertEquals(Color(0xFF15131A), it.background); assertEquals(Color(0xFFECE4D3), it.text) }
@Test fun lightIsPaperAndInk() = xeScheme(false, XeColors.Sea).let { assertEquals(Color(0xFFECE4D3), it.background); assertEquals(Color(0xFF1B1820), it.text) }
@Test fun secondaryTextReadsOnBoth() = listOf(true, false).forEach { d -> val s = xeScheme(d, XeColors.Sea)
    assertTrue(contrast(s.textSecondary.compositeOver(s.background), s.background) >= 4.5) }
@Test fun defaultAccentIsSea() = assertEquals(0xFF9DB4C8, XeSettings().accent)
```

- [ ] **Step 2: Run them.** `./gradlew :app:testDebugUnitTest --tests '*SeaColorsTest*'` → FAIL.
- [ ] **Step 3: Fetch the fonts** with `bash tools/fonts.sh`. Then check that the five `.ttf` files exist and that each has the Thai glyph `ก`: `fc-query <file> | grep -c 0e01` gives 1.
- [ ] **Step 4: Implement.**
- [ ] **Step 5: Run the tests** → PASS. Re-record the existing screenshot tests (`-Proborazzi.test.record=true`) and look at three of them: settings, drawer, About.
- [ ] **Step 6: Commit** with `feat(design): sea palette, Trirong + Anuphan, ASCII wave`.

### Task 7: Three themes, the captain's hat, and the website text

**Files:**
- Modify: `theme/ThemePresets.kt`. `ThemePreset` gains `accent: Long`. Remove `Supernova` and `secret`.
  - `XeThemes` contains:
    - `("sea_dusk","Dusk Sea", SEA_DUSK_ID, GLASS_CLEAR, SQUIRCLE, 0xFF9DB4C8)`
    - `("sea_night","Night Sea", SEA_NIGHT_ID, MONO, CIRCLE, 0xFFECE4D3)`
    - `("sea_storm","Storm", SEA_STORM_ID, GLASS_DARK, ROUNDED, 0xFFE2C98F)`
  - `themesFor(s) = XeThemes`. `applyTo` also sets `accent`. `currentTheme` also compares accent.
- Modify: `termi/TermiState.kt`.
  - `Item.CAPTAIN(Slot.HEAD, level = 0, secret = true)`. All other items get `secret = false`.
  - `TermiRules.unlocked(xp: Int, eggFound: Boolean)` and `isUnlocked(s: TermiState, item: Item, eggFound: Boolean)`. A secret item is unlocked when `eggFound || s.unlockAll`.
- Modify: `termi/TermiSprite.kt`. Draw `CAPTAIN` as a navy `#2A3350` peaked cap with a gold `#E2C98F` band and a white badge pixel, in the same block style as `CAP`.
- Modify: `termi/TermiScreen.kt`, `termi/TermiStore.kt:136` and their callers. Pass `eggFound = settings.novaUnlocked`. When `unlockAll` is turned off, keep `CAPTAIN` equipped if `eggFound`.
- Modify: `settings/ui/SettingsScreens.kt` (About egg, around line 535). On the first find, show `egg_captain` ("Termi found a captain's hat!" / "Termi ได้หมวกกัปตันแล้ว!") in place of the Supernova message.
- Modify: `website/index.html` and `website/app.js`. Change "ธีมสำเร็จรูป 16 แบบ" to "ธีมสำเร็จรูป 3 แบบ", and the EN text to match. Change the ASCII line to describe the night-sea ASCII wallpaper. **Do not push.**
- Rewrite tests: `ThemePresetsTest`, `Themes2Test`. Add `TermiCaptainTest`.

- [ ] **Step 1: Write failing tests.**

```kotlin
@Test fun threeThemesOnTheThreeSeas() { assertEquals(3, XeThemes.size); XeThemes.forEach { assertTrue(allWallpapers().any { w -> w.id == it.wallpaperId }) } }
@Test fun applyingSetsAccent() = assertEquals(0xFFE2C98F, XeThemes[2].applyTo(XeSettings()).accent)
@Test fun websiteCountsThree() = assertTrue(File("../website/index.html").readText().contains("ธีมสำเร็จรูป ${XeThemes.size} แบบ"))
@Test fun captainNeedsTheEgg() { assertFalse(Item.CAPTAIN in TermiRules.unlocked(0, eggFound = false)); assertTrue(Item.CAPTAIN in TermiRules.unlocked(0, eggFound = true)) }
@Test fun captainNotLostWhenDevModeOff() { /* store with unlockAll=true, equip CAPTAIN, setUnlockAll(false, eggFound=true) → still equipped; eggFound=false → removed */ }
```

- [ ] **Step 2: Run them** → FAIL.
- [ ] **Step 3: Implement.** Also run `python3 website/check.py`. Expected: all PASS.
- [ ] **Step 4: Run the tests** → PASS.
- [ ] **Step 5: Commit** with `feat: three sea themes, Termi captain's hat from the egg`.

### Task 8: Whole suite, build and hand-off

- [ ] **Step 1:** `./gradlew :app:testDebugUnitTest`. Expected: BUILD SUCCESSFUL with 0 failures. Read the count from `app/build/test-results`.
- [ ] **Step 2:** Revert any screenshot that a record run rewrote but this stage didn't intend to change (`git status` on `src/test/screenshots`).
- [ ] **Step 3: Build the signed APK.**

```bash
XE_KEYSTORE_PATH=/home/claude/keys/xe-release.jks XE_KEY_ALIAS=xe XE_KEYSTORE_PASSWORD=$(cat /home/claude/keys/password.txt) \
XE_KEY_PASSWORD=$(cat /home/claude/keys/password.txt) GITHUB_RUN_NUMBER=31 XE_VERSION=2.3.0-a ./gradlew :app:assembleRelease
```

  Then copy it to `/home/claude/send/Xenion-2.3.0-a.apk`. `aapt2 dump badging` must show versionCode 31 and versionName 2.3.0-a. `apksigner` must show the same certificate digest as 2.2.4 (`ea0e6430…9c68`).
- [ ] **Step 4:** Send the APK and the `sea_wallpapers.png` screenshot to Kantaphon. No push.
