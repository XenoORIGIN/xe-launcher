package com.xenoorigin.xelauncher.settings

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Settings saved by 2.2 (or restored from its backups) land on the sea. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MigrationTest {
    @Test fun oldFileMovesToTheSea() {
        val s = SettingsStore.decode("""{"wallpaperId":"ascii_lake","accent":4294967295,"novaUnlocked":true,"liveSkyLock":true,"asciiColor":"ACCENT"}""")
        assertThat(s.wallpaperId).isEqualTo("sea_dusk")
        assertThat(s.accent).isEqualTo(0xFF9DB4C8)
        assertThat(s.novaUnlocked).isTrue()
        assertThat(s.schema).isEqualTo(SETTINGS_SCHEMA)
        assertThat(s.asciiColor).isEqualTo(AsciiColor.ACCENT)
    }

    @Test fun importedPhotoIdMovesToTheSea() {
        assertThat(SettingsStore.decode("""{"wallpaperId":"image:imported_9.png"}""").wallpaperId).isEqualTo("sea_dusk")
    }

    @Test fun keptSeaWallpaperStays() {
        assertThat(SettingsStore.decode("""{"wallpaperId":"sea_storm"}""").wallpaperId).isEqualTo("sea_storm")
    }

    @Test fun chosenColourKept() {
        assertThat(SettingsStore.decode("""{"accent":4293052815}""").accent).isEqualTo(0xFFE2C98F)
    }

    @Test fun whiteChosenAfterMigrationStays() {
        assertThat(SettingsStore.decode("""{"schema":3,"accent":4294967295}""").accent).isEqualTo(0xFFFFFFFF)
    }

    @Test fun freshInstallIsDuskWithMotion() {
        val s = SettingsStore.decode(null)
        assertThat(s.wallpaperId).isEqualTo("sea_dusk")
        assertThat(s.wallpaperMotion).isTrue()
        assertThat(s.accent).isEqualTo(0xFF9DB4C8)
    }

    @Test fun restoredBackupIsMigrated() = runBlocking<Unit> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = SettingsStore(ApplicationProvider.getApplicationContext(), sc, "mig-${System.nanoTime()}")
        store.importJson("""{"wallpaperId":"supernova","accent":4294967295}""")
        assertThat(store.current().wallpaperId).isEqualTo("sea_dusk")
        assertThat(store.current().accent).isEqualTo(0xFF9DB4C8)
        sc.cancel()
    }
}
