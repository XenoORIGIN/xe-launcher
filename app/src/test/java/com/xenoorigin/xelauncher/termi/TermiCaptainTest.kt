package com.xenoorigin.xelauncher.termi

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The About easter egg gives Termi a captain's hat. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TermiCaptainTest {
    @Test fun captainNeedsTheEgg() {
        assertThat(TermiRules.unlocked(0, eggFound = false)).doesNotContain(Item.CAPTAIN)
        assertThat(TermiRules.unlocked(0, eggFound = true)).contains(Item.CAPTAIN)
        assertThat(TermiRules.isUnlocked(TermiState(), Item.CAPTAIN, eggFound = false)).isFalse()
        assertThat(TermiRules.isUnlocked(TermiState(), Item.CAPTAIN, eggFound = true)).isTrue()
        assertThat(Item.CAPTAIN.slot).isEqualTo(Slot.HEAD)
    }

    @Test fun levelItemsDontNeedTheEgg() {
        assertThat(TermiRules.unlocked(TermiRules.XP_PER_LEVEL, eggFound = false)).contains(Item.CAP)
    }

    @Test fun captainNotLostWhenDevModeOff() {
        val store = TermiStore(java.io.File.createTempFile("captain", ".json").apply { delete() })
        store.setUnlockAll(true)
        store.equip(Item.CAPTAIN, Slot.HEAD)
        store.setUnlockAll(false, eggFound = true)
        assertThat(store.current().equipped[Slot.HEAD]).isEqualTo(Item.CAPTAIN)
        store.setUnlockAll(true); store.setUnlockAll(false, eggFound = false)
        assertThat(store.current().equipped[Slot.HEAD]).isNull()
    }

    @Test fun captainIsDrawn() {
        val plain = TermiSprite.build(TermiPose(), Stage.JUNIOR, emptyMap(), 0xFF9DB4C8.toInt())
        val hat = TermiSprite.build(TermiPose(), Stage.JUNIOR, mapOf(Slot.HEAD to Item.CAPTAIN), 0xFF9DB4C8.toInt())
        assertThat(hat.size).isGreaterThan(plain.size)
        assertThat(hat.filterNot { it in plain }.map { it.argb }).containsAtLeast(0xFF2A3350.toInt(), 0xFFE2C98F.toInt())
    }
}
