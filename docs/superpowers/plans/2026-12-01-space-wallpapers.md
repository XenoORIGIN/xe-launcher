# Space Wallpapers and Livelier Seas Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Three real-time space wallpapers (Earth from orbit, Moon over Earth's limb, Sun–Moon orbit map), smoother and richer seas, and wallpaper time-zone and smoothness settings.

**Architecture:** Pure-Kotlin sky maths (sun/moon from an `Instant`) feed painters that paint still layers (painting + ASCII) off the main thread, exactly like `SeaPainter`. A composable layer animates them: AGSL shaders on API 33+ for the moving parts (waves, cloud drift, twinkle, glints), the existing CPU drawing below 33. The still copy is the system wallpaper and is refreshed from the sky every 15 minutes (on screen, and by a non-waking `JobScheduler` job).

**Tech Stack:** Kotlin, Jetpack Compose, android.graphics Canvas, AGSL `RuntimeShader` (API 33+), JobScheduler, Robolectric + Roborazzi, Natural Earth 1:110m (public domain).

**Spec:** `docs/superpowers/specs/2026-12-01-space-wallpapers-settings-design.md`

## Global Constraints

- minSdk 29; `RuntimeShader` only behind `Build.VERSION.SDK_INT >= 33`, in a class older phones never load (pattern: `design/LiquidGlass.kt` `GlassShaderApi33`).
- No network and no location permission for the sky. Place = city centre of the zone.
- Wallpaper ids are persisted: add `space_earth`, `space_moon`, `space_orbit`; never rename `sea_dusk`, `sea_night`, `sea_storm`.
- Seas keep their fixed mood (no real sun/moon on the seas).
- Motion runs only when `seaLoopRuns(...)` says so today (motion on, Xenion visible, no battery saver, system animations on — see commit 90669b3).
- New settings: `wallpaperZone: String? = null` (null = follow phone), `wallpaperFps: Int = 60` (30 or 60).
- Painted-layer memory per wallpaper at most ~1.5× what a sea uses today.
- Earth asset under 300 KB total.
- Every task test-first; `./gradlew -q --stop` before full runs; full suite `./gradlew -q :app:testDebugUnitTest` green at the end of every task. Screenshots record with `-Proborazzi.test.record=true`.
- Strings in both `values/strings.xml` (EN) and `values-th/strings.xml` (TH).
- Work in your own git worktree on branch `wallpapers-2.4` off `sea-a`. Do not push, do not build a release.

## Review Focus

1. Zone with daylight saving (Europe/London in July): sun must be from the `Instant`, not local clock maths → test in Task 2.
2. Zone not in the city table (`Etc/GMT+5`, `Pacific/Chatham`): wallpaper still draws, place from offset → test in Task 2.
3. Phone time zone changes while "Follow phone" is on: the still copy redraws (no 15-minute wait) → test in Task 9.
4. API < 33: no `RuntimeShader` class loaded, CPU motion still runs → test in Task 7.
5. Chosen wallpaper is space but Xenion's wallpaper was replaced in another app: the job must not overwrite it → test in Task 9.

---

### Task 1: Settings fields and zone choice

**Files:**
- Modify: `app/src/main/java/com/xenoorigin/xelauncher/settings/XeSettings.kt`
- Create: `app/src/main/java/com/xenoorigin/xelauncher/wallpaper/space/WallpaperZone.kt`
- Modify: `app/src/main/java/com/xenoorigin/xelauncher/wallpaper/SunTimes.kt` (make `ZoneCentres` reachable, extend it)
- Test: `app/src/test/java/com/xenoorigin/xelauncher/wallpaper/space/WallpaperZoneTest.kt`

**Interfaces:**
- Produces: `XeSettings.wallpaperZone: String?`, `XeSettings.wallpaperFps: Int`;
  `data class GeoPoint(val lat: Double, val lon: Double)`;
  `fun wallpaperZone(s: XeSettings, phone: ZoneId = ZoneId.systemDefault()): ZoneId`;
  `fun placeFor(zone: ZoneId, at: java.time.Instant): GeoPoint`;
  `val WALLPAPER_ZONE_CHOICES: List<String>` (zone ids, sorted by UTC offset).

- [ ] **Step 1: Failing tests**
```kotlin
@Test fun followPhone_whenUnset() = assertThat(wallpaperZone(XeSettings(), ZoneId.of("Asia/Bangkok")).id).isEqualTo("Asia/Bangkok")
@Test fun chosenZoneWins() = assertThat(wallpaperZone(XeSettings(wallpaperZone = "Europe/London"), ZoneId.of("Asia/Bangkok")).id).isEqualTo("Europe/London")
@Test fun badZoneId_fallsBackToPhone() = assertThat(wallpaperZone(XeSettings(wallpaperZone = "Nowhere/Land"), ZoneId.of("Asia/Tokyo")).id).isEqualTo("Asia/Tokyo")
@Test fun knownCity() { val p = placeFor(ZoneId.of("Asia/Bangkok"), Instant.parse("2026-12-01T00:00:00Z")); assertThat(p.lat).isWithin(.1).of(13.75); assertThat(p.lon).isWithin(.1).of(100.5) }
@Test fun unknownZone_usesOffsetLongitude() { val p = placeFor(ZoneId.of("Etc/GMT+5"), Instant.parse("2026-12-01T00:00:00Z")); assertThat(p.lon).isWithin(.1).of(-75.0); assertThat(p.lat).isWithin(.1).of(15.0) }
@Test fun choices_includeSoutheastAsia_andAreValid() { assertThat(WALLPAPER_ZONE_CHOICES).containsAtLeast("Asia/Bangkok", "Asia/Jakarta", "Asia/Manila", "Asia/Yangon"); WALLPAPER_ZONE_CHOICES.forEach { ZoneId.of(it) }; assertThat(WALLPAPER_ZONE_CHOICES.size).isAtLeast(40) }
@Test fun defaults() { assertThat(XeSettings().wallpaperZone).isNull(); assertThat(XeSettings().wallpaperFps).isEqualTo(60) }
```
- [ ] **Step 2:** Run `./gradlew -q :app:testDebugUnitTest --tests '*WallpaperZoneTest'` → FAIL (unresolved references).
- [ ] **Step 3:** Implement. Extend the city table to ≥ 40 zones (all of SE Asia, the existing ones, plus major world cities). Unknown zone → lat 15, lon = offset hours × 15.
- [ ] **Step 4:** Run the test → PASS. Run full suite → green.
- [ ] **Step 5:** Commit `feat(wallpaper): wallpaper time zone and smoothness settings`.

### Task 2: Sun and moon maths

**Files:**
- Create: `app/src/main/java/com/xenoorigin/xelauncher/wallpaper/space/Astro.kt`
- Test: `app/src/test/java/com/xenoorigin/xelauncher/wallpaper/space/AstroTest.kt`

**Interfaces:**
- Consumes: `GeoPoint` (Task 1).
- Produces: `object Astro {`
  `fun subsolar(t: Instant): GeoPoint` (where the sun is overhead),
  `fun sublunar(t: Instant): GeoPoint`,
  `fun moonPhase(t: Instant): MoonPhase`,
  `fun moonElongationDeg(t: Instant): Double` (0 = new, 180 = full, 0..360 increasing),
  `fun localSunAngleDeg(t: Instant, place: GeoPoint): Double` (hour angle of the sun at the place, 0 = local solar noon, 180 = midnight) `}`;
  `data class MoonPhase(val illumination: Double, val waxing: Boolean)`.

- [ ] **Step 1: Failing tests** (low-precision formulas; tolerances below are the contract)
```kotlin
@Test fun juneSolstice_sunOverTropicOfCancer() = assertThat(Astro.subsolar(Instant.parse("2026-06-21T08:24:00Z")).lat).isWithin(.3).of(23.44)
@Test fun marchEquinoxNoonUtc_sunNearGreenwich() { val p = Astro.subsolar(Instant.parse("2026-03-20T12:00:00Z")); assertThat(p.lat).isWithin(.5).of(0.0); assertThat(p.lon).isWithin(1.5).of(1.9) }
@Test fun fullMoon_jan2026() { val m = Astro.moonPhase(Instant.parse("2026-01-03T10:03:00Z")); assertThat(m.illumination).isGreaterThan(.98) }
@Test fun newMoon_jan2026() = assertThat(Astro.moonPhase(Instant.parse("2026-01-18T19:52:00Z")).illumination).isLessThan(.02)
@Test fun waxingCrescentAfterNewMoon() { val m = Astro.moonPhase(Instant.parse("2026-01-22T12:00:00Z")); assertThat(m.waxing).isTrue(); assertThat(m.illumination).isIn(Range.closed(.05, .45)) }
@Test fun elongation_fullIsOpposite() = assertThat(Astro.moonElongationDeg(Instant.parse("2026-01-03T10:03:00Z"))).isWithin(4.0).of(180.0)
@Test fun bangkokLocalNoon() = assertThat(Astro.localSunAngleDeg(Instant.parse("2026-12-01T05:10:00Z"), GeoPoint(13.75, 100.5))).isWithin(3.0).of(0.0)
@Test fun londonSummer_usesInstantNotLocalClock() = assertThat(Astro.localSunAngleDeg(Instant.parse("2026-07-01T12:04:00Z"), GeoPoint(51.5, -0.13))).isWithin(3.0).of(0.0)
@Test fun sublunar_latWithinMoonRange() = repeat(30) { d -> assertThat(abs(Astro.sublunar(Instant.parse("2026-01-01T00:00:00Z").plus(Duration.ofDays(d.toLong()))).lat)).isAtMost(29.0) }
```
- [ ] **Step 2:** Run `--tests '*AstroTest'` → FAIL.
- [ ] **Step 3:** Implement with the Astronomical Almanac low-precision sun (mean anomaly, ecliptic longitude, obliquity, GMST) and Meeus' simplified moon (main periodic terms of longitude/latitude, ≥ 6 longitude terms). Phase from elongation: `illumination = (1 - cos(elongation)) / 2`, waxing when elongation < 180.
- [ ] **Step 4:** PASS; full suite green.
- [ ] **Step 5:** Commit `feat(wallpaper): sun and moon positions and moon phase`.

### Task 3: Earth asset

**Files:**
- Create: `tools/earth_asset.py` (build-time only, not in the APK)
- Create: `app/src/main/assets/earth/land.png` (equirectangular land mask, 1024×512, 1-bit look, PNG), `app/src/main/assets/earth/cities.csv` (`lat,lon,rank` ≤ 1500 rows), `app/src/main/assets/earth/LICENSE.txt` (Natural Earth public-domain note)
- Create: `app/src/main/java/com/xenoorigin/xelauncher/wallpaper/space/EarthMap.kt`
- Test: `app/src/test/java/com/xenoorigin/xelauncher/wallpaper/space/EarthMapTest.kt`

**Interfaces:**
- Produces: `class EarthMap(val land: Bitmap, val cities: List<City>)`; `data class City(val lat: Float, val lon: Float, val rank: Int)` (rank 1 = biggest); `fun EarthMap.isLand(lat: Double, lon: Double): Boolean`; `object EarthMaps { fun load(ctx: Context): EarthMap }` (cached per process).

- [ ] **Step 1: Failing tests**
```kotlin
@Test fun bangkokIsLand_gulfIsSea() { val m = EarthMaps.load(ctx); assertThat(m.isLand(13.75, 100.5)).isTrue(); assertThat(m.isLand(10.0, 101.5)).isFalse() }
@Test fun pacificIsSea() = assertThat(EarthMaps.load(ctx).isLand(0.0, -150.0)).isFalse()
@Test fun citiesIncludeBigOnes() = assertThat(EarthMaps.load(ctx).cities.count { it.rank <= 2 }).isAtLeast(50)
@Test fun assetIsSmall() = assertThat(File("src/main/assets/earth").walk().filter { it.isFile }.sumOf { it.length() }).isLessThan(300_000L)
```
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Fetch Natural Earth from GitHub (`git clone --depth 1 --filter=blob:none --sparse https://github.com/nvkelso/natural-earth-vector` then sparse-checkout `geojson/ne_110m_land.geojson` and `geojson/ne_110m_populated_places_simple.geojson`; the shell can reach GitHub). `tools/earth_asset.py` rasterises land with Pillow and writes cities with a 1–4 rank from population. Commit the generated assets, not the clone.
- [ ] **Step 4:** PASS; full suite green.
- [ ] **Step 5:** Commit `feat(wallpaper): Earth land and city-lights asset (Natural Earth)`.

### Task 4: Space painter — still pictures

**Files:**
- Create: `app/src/main/java/com/xenoorigin/xelauncher/wallpaper/space/SpaceScene.kt` (`enum class SpaceScene { EARTH, MOON, ORBIT }`)
- Create: `app/src/main/java/com/xenoorigin/xelauncher/wallpaper/space/SpacePainter.kt`
- Test: `app/src/test/java/com/xenoorigin/xelauncher/wallpaper/space/SpacePainterTest.kt`

**Interfaces:**
- Consumes: `Astro`, `EarthMaps`, `placeFor`, `AsciiTint`.
- Produces: `class SpaceLayers(...)` with `fun recycle()` and `val guard: SeaGuard` (reuse `SeaGuard` from `sea/SeaPainter.kt`); `object SpacePainter {`
  `fun layers(ctx: Context, scene: SpaceScene, w: Int, h: Int, at: Instant, zone: ZoneId): SpaceLayers` (slow, off main thread),
  `fun drawFrame(c: Canvas, l: SpaceLayers, t: Float, ascii: AsciiTint)` (t = seconds of motion),
  `fun still(ctx: Context, scene: SpaceScene, w: Int, h: Int, ascii: AsciiTint, at: Instant, zone: ZoneId): Bitmap` `}`.
- Look (from the spec): A — Earth disc centred under the zone's place, day side painted (oceans, land, ice), night side dark with city lights as ASCII glyphs (`.:*+#` by rank), cloud layer, thin blue atmosphere rim, moon small at real phase in a corner, star field. B — big moon disc, lit part = real phase lit from the real sun direction, craters painted, Earth's curved limb below with atmosphere line, stars. C — chart look: small Earth in the middle, two dashed orbit rings, sun marker on the outer ring at `localSunAngleDeg` (noon at top), moon marker on the inner ring at `moonElongationDeg` from the sun, ASCII labels, star field.

- [ ] **Step 1: Failing tests** (luminance helpers in the test file)
```kotlin
// Bangkok noon vs midnight: the middle of Earth is lit at noon, dark at midnight.
@Test fun earth_noonLit_midnightDark() { val noon = still(EARTH, "2026-12-01T05:10:00Z"); val night = still(EARTH, "2026-12-01T17:10:00Z"); assertThat(luma(noon, .5f, earthCentreY)).isGreaterThan(luma(night, .5f, earthCentreY) + 40) }
@Test fun earth_nightSideHasCityLights() = assertThat(warmPixels(still(EARTH, "2026-12-01T17:10:00Z"))).isGreaterThan(30)
@Test fun moon_fullBrighterThanNew() = assertThat(meanLuma(still(MOON, "2026-01-03T10:03:00Z"), moonRect)).isGreaterThan(meanLuma(still(MOON, "2026-01-18T19:52:00Z"), moonRect) + 50)
@Test fun orbit_fullMoonOppositeTheSun() { val b = still(ORBIT, "2026-01-03T10:03:00Z"); val (sun, moon) = markers(b); assertThat(angleBetween(sun, moon, centre(b))).isWithin(15.0).of(180.0) }
@Test fun everySceneDrawsAtPhoneSize() = SpaceScene.entries.forEach { s -> assertThat(still(s, "2026-12-01T00:00:00Z", 1080, 2400).width).isEqualTo(1080) }
@Test fun screenshots() // Roborazzi: each scene at Bangkok 07:00, 12:00, 19:00, 00:00 → app/src/test/screenshots/space_<scene>_<hh>.png
```
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement. Paint the layers (backgrounds, discs, textures, ASCII) once; `drawFrame` only moves things (cloud drift, twinkle, orbit marker ease). Markers for test lookup: make the sun marker pure `#FFD27A`-family and the moon marker `#E8E2CF`-family on the orbit map, or expose `internal fun markerPositions(l: SpaceLayers): Pair<PointF, PointF>` and test that instead (preferred).
- [ ] **Step 4:** PASS; record screenshots; look at them; full suite green.
- [ ] **Step 5:** Commit `feat(wallpaper): Earth, Moon and Orbit space wallpapers (still pictures)`.

### Task 5: Presets, renderer and controller

**Files:**
- Modify: `wallpaper/WallpaperPreset.kt`, `wallpaper/WallpaperRenderer.kt`, `wallpaper/WallpaperController.kt`
- Test: `app/src/test/java/com/xenoorigin/xelauncher/wallpaper/WallpaperPresetTest.kt`, `WallpaperControllerTest.kt`

**Interfaces:**
- Consumes: `SpacePainter.still`, `wallpaperZone`.
- Produces: `WallpaperPreset.Space(id, name, scene: SpaceScene)`; consts `SPACE_EARTH_ID = "space_earth"`, `SPACE_MOON_ID = "space_moon"`, `SPACE_ORBIT_ID = "space_orbit"`; `fun allWallpapers(): List<WallpaperPreset>` (seas then space); `fun seaWallpapers()`, `fun spaceWallpapers()`; `sealed interface MovingScene { data class Sea(val scene: SeaScene); data class Space(val scene: SpaceScene, val zone: ZoneId) }`; `fun movingSceneFor(s: XeSettings, phone: ZoneId = ZoneId.systemDefault()): MovingScene?` (replaces `sceneFor`; keep `sceneFor` delegating for the sea until callers move); `WallpaperRenderer.render(ctx, p, w, h, ascii, at: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault())`; `suspend fun WallpaperController.refreshSky(now: Instant = Instant.now(), force: Boolean = false): Boolean` (true when it redrew).

- [ ] **Step 1: Failing tests**
```kotlin
@Test fun spaceIdsResolve() = listOf("space_earth", "space_moon", "space_orbit").forEach { assertThat(resolveWallpaperId(it)).isEqualTo(it) }
@Test fun seasStillResolve() = assertThat(resolveWallpaperId("sea_storm")).isEqualTo("sea_storm")
@Test fun movingSceneForSpace_carriesZone() = assertThat(movingSceneFor(XeSettings(wallpaperId = "space_moon", wallpaperZone = "Asia/Tokyo"))).isEqualTo(MovingScene.Space(SpaceScene.MOON, ZoneId.of("Asia/Tokyo")))
@Test fun refreshSky_redrawsOncePerQuarterHour() // controller with fake screen size and systemWallpaperIsOurs = { true }: first call at 10:00 → true, 10:05 → false, 10:16 → true; systemWallpaperSetCount increments accordingly
@Test fun refreshSky_seaWallpaper_doesNothing()
@Test fun refreshSky_notOurs_keepsOtherAppsWallpaper() // systemWallpaperIsOurs = { false } → systemWallpaperSetCount unchanged, Home copy (current) still updated
@Test fun backupWithSpaceWallpaper_restoresIt() // BackupManagerTest style: export with wallpaperId space_orbit → import → settings.wallpaperId == "space_orbit"
```
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement; bucket = `skyBucket(minute of day in the wallpaper zone)` plus the date, stored in memory.
- [ ] **Step 4:** PASS; full suite green.
- [ ] **Step 5:** Commit `feat(wallpaper): space wallpapers as presets; sky refresh`.

### Task 6: Smoothness and the moving space layer (CPU path)

**Files:**
- Create: `wallpaper/space/SpaceLayer.kt`
- Modify: `wallpaper/sea/SeaLayer.kt` (`FRAME_MS` → parameter), `wallpaper/WallpaperLayer.kt` (take `MovingScene?`), `XeApp.kt` (pass `movingSceneFor(settings)` and `settings.wallpaperFps`)
- Test: `app/src/test/java/com/xenoorigin/xelauncher/wallpaper/space/SpaceLayerTest.kt`, `wallpaper/sea/*` existing tests

**Interfaces:**
- Consumes: `SpacePainter.layers/drawFrame`, `MovingScene`.
- Produces: `fun frameMsFor(fps: Int): Long` (30 → 33, 60 → 16, anything else → 16); `@Composable fun SpaceLayer(scene: SpaceScene, zone: ZoneId, parallaxPx: () -> Offset, moving: Boolean, tint: AsciiTint, fps: Int, modifier: Modifier = Modifier, onFrame: () -> Unit = {}, onGlassFrame: (ImageBitmap?) -> Unit = {})` — same contract as `SeaLayer` (paint with `paintWithRetry`, recycle on dispose, glass copies while moving, repaint layers when the 15-minute sky bucket changes); `WallpaperLayer(..., moving: MovingScene?, fps: Int, ...)`.

- [ ] **Step 1: Failing tests**
```kotlin
@Test fun frameMs() { assertThat(frameMsFor(30)).isEqualTo(33); assertThat(frameMsFor(60)).isEqualTo(16) }
@Test fun spaceLayer_framesWhileMoving_stopsWhenNot() // like the existing SeaLayer frame test: onFrame count grows over 1 s of mainClock when moving, stays when moving = false
@Test fun spaceLayer_sixtyFps_drawsAboutTwiceAsOftenAsThirty()
@Test fun spaceLayer_repaintsWhenTheSkyBucketChanges() // fake clock injected via a CompositionLocal or parameter `now: () -> Instant`
```
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement. Add `now: () -> Instant = Instant::now` to `SpaceLayer` for tests.
- [ ] **Step 4:** PASS; full suite green (existing `SeaLayerTest` updated only for the fps parameter).
- [ ] **Step 5:** Commit `feat(wallpaper): moving space wallpapers; 30/60 fps smoothness`.

### Task 7: GPU motion (AGSL) for seas and space

**Files:**
- Create: `wallpaper/gpu/MotionAgsl.kt` (shader sources as `const val` strings + uniforms list), `wallpaper/gpu/MotionShader.kt` (`object MotionShaders { fun available(): Boolean; fun create(kind: MotionKind): Any? }` — all `RuntimeShader` use inside a nested `@RequiresApi(33) private object Api33`)
- Modify: `SeaLayer.kt`, `SpaceLayer.kt` (draw through the shader when `create` returns non-null; else today's CPU `drawFrame`)
- Test: `app/src/test/java/com/xenoorigin/xelauncher/wallpaper/gpu/MotionAgslTest.kt` (follow `design/GlassAgslTest.kt`)

**Interfaces:**
- Produces: `enum class MotionKind { SEA_WAVES, CLOUD_DRIFT, STAR_TWINKLE, EARTH_CLOUDS }`; uniforms per kind (`iTime`, `iResolution`, `layer` shader input = the painted bitmap, `iWave` / `iDrift` amplitudes).

- [ ] **Step 1: Failing tests**
```kotlin
@Test fun everyKindHasSourceWithItsUniforms() = MotionKind.entries.forEach { k -> MotionAgsl.uniforms(k).forEach { u -> assertThat(MotionAgsl.source(k)).contains(u) } }
@Test fun sourcesUseOnlyAgslSafeConstructs() // no `#version`, no `texture(`, `half4 main(float2` present (copy GlassAgslTest checks)
@Test @Config(sdk = [29]) fun belowApi33_noShader_andNoApi33ClassLoaded() { assertThat(MotionShaders.create(MotionKind.SEA_WAVES)).isNull() }
@Test @Config(sdk = [29]) fun seaStillMovesOnCpuBelowApi33() // SeaLayer onFrame count grows over 1 s
```
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement: waves = vertical displacement of each painted row by summed sines (as `SeaPainter.drawSea` does today, moved into the shader), clouds = horizontal scroll per bank with soft edge, twinkle = per-star sine on alpha, glints = small bright specks riding the wave crests, Earth clouds = slow longitude scroll of the cloud texture.
- [ ] **Step 4:** PASS; full suite green.
- [ ] **Step 5:** Commit `feat(wallpaper): GPU motion on Android 13+, CPU below`.

### Task 8: Richer seas

**Files:**
- Modify: `wallpaper/sea/SeaPainter.kt` (3 cloud banks at different depths/speeds and light falling across them; finer ASCII atlas, ASCII density follows light; brush texture on sky and rows)
- Test: `app/src/test/java/com/xenoorigin/xelauncher/wallpaper/sea/SeaPainterTest.kt` + screenshots

**Interfaces:**
- Produces: `SeaLayers.banks: List<SeaBank>` (`data class SeaBank(val bitmap: Bitmap, val top: Float, val speed: Float)`, 3 for DUSK and STORM, 0 for NIGHT); the single `bank` field is removed.

- [ ] **Step 1: Failing tests**
```kotlin
@Test fun duskAndStormHaveThreeCloudBanks_atDifferentSpeeds() = listOf(SeaScene.DUSK, SeaScene.STORM).forEach { s -> val l = SeaPainter.layers(ctx, s, 1080, 2400); assertThat(l.banks).hasSize(3); assertThat(l.banks.map { it.speed }.distinct()).hasSize(3); l.recycle() }
@Test fun memoryStaysWithinBudget() // sum of layer bitmap bytes for DUSK at 1210×2690 (1080×2400 × WALL_SCALE) ≤ 1.5 × the value measured on sea-a before this task (measure first, write the number into the test)
@Test fun screenshots() // re-record dusk/night/storm; look at them next to the old ones
```
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement; keep each scene's mood and palette.
- [ ] **Step 4:** PASS; full suite green; existing sea screenshot tests re-recorded and inspected.
- [ ] **Step 5:** Commit `feat(wallpaper): richer seas — three cloud banks, finer ASCII`.

### Task 9: Keeping the phone's copy current

**Files:**
- Create: `wallpaper/SkyMirrorJob.kt` (the class the manifest already declares: `JobService`)
- Modify: `di/AppGraph.kt` (schedule/cancel on wallpaper id change; refresh on `ACTION_TIMEZONE_CHANGED`/`ACTION_TIME_CHANGED`), `XeApp.kt` (on ON_RESUME and every 15 min while on screen: `graph.wallpaper.refreshSky()`)
- Test: `app/src/test/java/com/xenoorigin/xelauncher/wallpaper/SkyMirrorJobTest.kt`

**Interfaces:**
- Consumes: `WallpaperController.refreshSky`.
- Produces: `object SkyMirror { const val JOB_ID = 0x5B17; fun schedule(ctx: Context, spaceWallpaper: Boolean) }` — periodic 15 min, `setPersisted(true)`, no `setRequiresDeviceIdle`, cancelled when `false`.

- [ ] **Step 1: Failing tests**
```kotlin
@Test fun spaceWallpaper_schedulesPeriodicJob() { SkyMirror.schedule(ctx, true); val j = shadowOf(jobScheduler).allPendingJobs.single { it.id == SkyMirror.JOB_ID }; assertThat(j.isPeriodic).isTrue(); assertThat(j.intervalMillis).isEqualTo(15 * 60_000L) }
@Test fun seaWallpaper_cancelsJob()
@Test fun timeZoneChanged_followPhone_redrawsAtOnce() // broadcast ACTION_TIMEZONE_CHANGED → refreshSky(force = true) called (inject a fake via AppGraph seam or test the receiver lambda directly)
@Test fun jobRun_notOurs_doesNotSetSystemWallpaper() // covered by Task 5 controller test; here assert the job calls refreshSky and finishes
```
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** PASS; full suite green.
- [ ] **Step 5:** Commit `feat(wallpaper): keep the phone's sky wallpaper current without waking it`.

### Task 10: Wallpaper page — space cards, time zone, smoothness

**Files:**
- Modify: `settings/ui/WallpaperScreen.kt` (`SeaCards` → `WallpaperCards(title, presets)` used twice: "Seas", "Space"; new rows), `res/values*/strings.xml`
- Test: `app/src/test/java/com/xenoorigin/xelauncher/settings/ui/WallpaperPageTest.kt`

**Interfaces:**
- Consumes: `seaWallpapers()`, `spaceWallpapers()`, `WALLPAPER_ZONE_CHOICES`, settings fields (Task 1).
- Produces: test tags `thumb_space_earth|space_moon|space_orbit`, `wallpaper_zone` (row), `zone_search` (field in the sheet), `zone_<id>` (choice), `zone_follow_phone`, `fps_30`, `fps_60`. The Settings session restyles this page later; keep these tags.

- [ ] **Step 1: Failing tests**
```kotlin
@Test fun spaceCardsShown_andPickingOneAsksWhereItGoes() // click thumb_space_moon → target sheet → target_HOME → onApply(Space(space_moon), HOME)
@Test fun zoneRow_showsFollowPhoneByDefault_andPickingBangkokSavesIt() // type "Bang" in zone_search → click zone_Asia/Bangkok → settings.wallpaperZone == "Asia/Bangkok"
@Test fun zoneRow_followPhone_clearsIt()
@Test fun smoothness_choosing30_saves30()
@Test fun zoneAndSmoothnessRowsOnlyMatter_zoneRowHiddenForSeas() // with a sea selected, the zone row shows the hint "Used by the space wallpapers" (still reachable)
```
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement. EN strings: "Seas", "Space", "Wallpaper time zone", "Follow phone", "Search cities", "Smoothness", "Battery saver · 30 fps", "Smooth · 60 fps", "Used by the space wallpapers", names "Earth from orbit", "Moon over Earth", "Sun & Moon orbits". TH: "ทะเล", "อวกาศ", "เขตเวลาของวอลเปเปอร์", "ตามเครื่อง", "ค้นหาเมือง", "ความลื่น", "ประหยัดแบต · 30 ภาพ/วิ", "ลื่น · 60 ภาพ/วิ", "ใช้กับวอลเปเปอร์อวกาศ", "โลกจากวงโคจร", "ดวงจันทร์เหนือโลก", "วงโคจรดวงอาทิตย์–ดวงจันทร์".
- [ ] **Step 4:** PASS; full suite green; record and look at the page screenshot.
- [ ] **Step 5:** Commit `feat(wallpaper): space cards, wallpaper time zone and smoothness in Settings`.
