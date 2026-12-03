package com.xenoorigin.xelauncher.apps

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import org.junit.Test

private class FakePlatform : AppPlatform {
    val profiles = mutableListOf(Profile(0, isMain = true))
    val activities = mutableMapOf<Long, MutableList<RawActivity>>(0L to mutableListOf())
    var pkgListener: ((String, Long) -> Unit)? = null
    var profileListener: (() -> Unit)? = null
    override fun profiles() = profiles.toList()
    override fun activities(profile: Profile, packageName: String?) =
        activities[profile.serial].orEmpty().filter { packageName == null || it.packageName == packageName }
    override fun listen(onPackageChanged: (String, Long) -> Unit, onProfilesChanged: () -> Unit): () -> Unit {
        pkgListener = onPackageChanged; profileListener = onProfilesChanged
        return { pkgListener = null; profileListener = null }
    }
}

private fun raw(pkg: String, label: String) = RawActivity(pkg, "$pkg.Main", label, -1, 0L)

@OptIn(ExperimentalCoroutinesApi::class)
class AppCatalogTest {
    @Test fun sameAppInTwoProfiles_givesTwoEntries_secondIsClone() = runTest(UnconfinedTestDispatcher()) {
        val p = FakePlatform()
        p.profiles += Profile(95, isMain = false)
        p.activities[0]!! += raw("com.samsung.android.messaging", "Messages")
        p.activities[95] = mutableListOf(raw("com.samsung.android.messaging", "Messages"))
        val c = AppCatalog(p, backgroundScope, UnconfinedTestDispatcher(testScheduler))
        c.start()
        val apps = c.apps.value
        assertThat(apps).hasSize(2)
        assertThat(apps.single { it.key.userSerial == 95L }.isClone).isTrue()
        assertThat(apps.single { it.key.userSerial == 0L }.isClone).isFalse()
    }

    @Test fun packageRemoved_disappears() = runTest(UnconfinedTestDispatcher()) {
        val p = FakePlatform()
        p.activities[0]!! += listOf(raw("a.b", "Alpha"), raw("c.d", "Charlie"))
        val c = AppCatalog(p, backgroundScope, UnconfinedTestDispatcher(testScheduler))
        c.start()
        p.activities[0]!!.removeAll { it.packageName == "a.b" }
        p.pkgListener!!.invoke("a.b", 0)
        assertThat(c.apps.value.map { it.label }).containsExactly("Charlie")
    }

    @Test fun packageAdded_appears() = runTest(UnconfinedTestDispatcher()) {
        val p = FakePlatform()
        val c = AppCatalog(p, backgroundScope, UnconfinedTestDispatcher(testScheduler))
        c.start()
        p.activities[0]!! += raw("new.app", "New")
        p.pkgListener!!.invoke("new.app", 0)
        assertThat(c.apps.value.map { it.label }).containsExactly("New")
    }

    @Test fun ownPackage_isExcluded() = runTest(UnconfinedTestDispatcher()) {
        val p = FakePlatform()
        p.activities[0]!! += listOf(raw("com.xenoorigin.xelauncher", "Xe Launcher"), raw("x.y", "Other"))
        val c = AppCatalog(p, backgroundScope, UnconfinedTestDispatcher(testScheduler), ownPackage = "com.xenoorigin.xelauncher")
        c.start()
        assertThat(c.apps.value.map { it.label }).containsExactly("Other")
    }

    @Test fun packageChange_isAnnounced() = runTest(UnconfinedTestDispatcher()) {
        val p = FakePlatform()
        val c = AppCatalog(p, backgroundScope, UnconfinedTestDispatcher(testScheduler))
        val seen = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { c.packageChanges.collect { seen += it } }
        c.start()
        p.pkgListener!!.invoke("x.y", 0)
        assertThat(seen).containsExactly("x.y")
    }
}

/**
 * After Android stopped Xenion (memory, battery saver), Home came back with only the wallpaper until every app's
 * name had been read again from the system (a second or more on a full phone). The last list is kept on disk and
 * shown at once; the fresh one replaces it when it is ready.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AppCatalogSnapshotTest {
    private val dir = java.nio.file.Files.createTempDirectory("catalog").toFile()

    @Test fun lastKnownApps_showAtOnce_whileTheSystemIsStillListingThem() = runTest(UnconfinedTestDispatcher()) {
        val file = java.io.File(dir, "apps.txt")
        // the list from the last run
        val first = FakePlatform().apply { activities[0]!! += listOf(raw("a.b", "Alpha"), raw("c.d", "Charlie")) }
        AppCatalog(first, backgroundScope, UnconfinedTestDispatcher(testScheduler), snapshot = FileAppSnapshot(file)).start()
        // a fresh start where the system takes its time
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val slow = object : AppPlatform by first {
            override fun activities(profile: Profile, packageName: String?): List<RawActivity> {
                kotlinx.coroutines.runBlocking { gate.await() }
                return first.activities(profile, packageName) + raw("e.f", "Echo")
            }
        }
        val io = kotlinx.coroutines.Dispatchers.IO
        val c = AppCatalog(slow, backgroundScope, io, snapshot = FileAppSnapshot(file))
        c.start()
        val shown = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { kotlinx.coroutines.withTimeout(5_000) { c.apps.first { it.isNotEmpty() } } }
        assertThat(shown.map { it.label }).containsExactly("Alpha", "Charlie")
        gate.complete(Unit)
        val fresh = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { kotlinx.coroutines.withTimeout(5_000) { c.apps.first { it.size == 3 } } }
        assertThat(fresh.map { it.label }).containsExactly("Alpha", "Charlie", "Echo")
    }

    @Test fun anUnreadableSnapshot_isIgnored() = runTest(UnconfinedTestDispatcher()) {
        val file = java.io.File(dir, "bad.txt").apply { writeText("garbage\n\t\t\nmore") }
        val p = FakePlatform().apply { activities[0]!! += raw("a.b", "Alpha") }
        val c = AppCatalog(p, backgroundScope, UnconfinedTestDispatcher(testScheduler), snapshot = FileAppSnapshot(file))
        c.start()
        assertThat(c.apps.value.map { it.label }).containsExactly("Alpha")
    }
}
