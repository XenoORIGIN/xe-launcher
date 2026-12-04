package com.xenoorigin.xelauncher.categories

import android.content.pm.ApplicationInfo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.apps.AppEntry
import com.xenoorigin.xelauncher.apps.AppKey
import com.xenoorigin.xelauncher.data.AppCategoryOverride
import com.xenoorigin.xelauncher.data.XeDatabase
import com.xenoorigin.xelauncher.settings.XeSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

private fun cat(pkg: String, androidCategory: Int = ApplicationInfo.CATEGORY_UNDEFINED) = Categorizer.categorize(pkg, androidCategory)

/** The automatic sorting knows the apps people in Thailand use, by package name checked against Google Play. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BuiltInCategoryTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(ctx, XeDatabase::class.java).allowMainThreadQueries().build()
    @After fun close() = db.close()

    @Test fun thaiBanks_areFinance() {
        listOf(
            "com.kasikorn.retail.mbanking.wap", // K PLUS
            "com.scb.phone", // SCB EASY
            "com.krungthai.next", "com.bbl.mobilebanking", "com.krungsri.kma", "com.gsb.mymo",
            "th.co.truemoney.wallet", "com.ktb.paotang",
        ).forEach { assertThat(cat(it)).isEqualTo(BuiltInCategory.FINANCE) }
    }

    @Test fun thaiShopping_isShopping() {
        listOf("com.shopee.th", "com.lazada.android").forEach { assertThat(cat(it)).isEqualTo(BuiltInCategory.SHOPPING) }
    }

    /** Food, rides and delivery share one category ("Travel & food"). */
    @Test fun foodDeliveryAndRides_areTravelAndFood() {
        listOf("com.grabtaxi.passenger", "com.linecorp.linemanth", "com.robinhood.app", "com.foodpanda.android", "com.wongnai.android")
            .forEach { assertThat(cat(it)).isEqualTo(BuiltInCategory.TRAVEL) }
    }

    @Test fun thaiMessengersAndSocial() {
        assertThat(cat("jp.naver.line.android")).isEqualTo(BuiltInCategory.COMMUNICATION)
        assertThat(cat("com.zhiliaoapp.musically")).isEqualTo(BuiltInCategory.SOCIAL)
    }

    @Test fun thaiGovernmentAndPhoneCompanyApps_areTools() {
        listOf(
            "th.go.dopa.bora.dims.ddopa", // ThaID
            "com.mor.promplus", // หมอพร้อม
            "com.ais.mimo.eservice", // myAIS
        ).forEach { assertThat(cat(it)).isEqualTo(BuiltInCategory.TOOLS) }
    }

    @Test fun thaiReadingApps_areMedia() {
        assertThat(cat("com.ookbee.ookbeeapp")).isEqualTo(BuiltInCategory.MEDIA)
        assertThat(cat("com.joox.mobile")).isEqualTo(BuiltInCategory.MEDIA)
    }

    @Test fun keywordRules_catchUnknownApps() {
        assertThat(cat("com.someone.ebookreader")).isEqualTo(BuiltInCategory.MEDIA)
        assertThat(cat("com.someone.comicsapp")).isEqualTo(BuiltInCategory.MEDIA)
        assertThat(cat("com.someone.forum")).isEqualTo(BuiltInCategory.SOCIAL)
        assertThat(cat("com.someone.weather")).isEqualTo(BuiltInCategory.TOOLS)
        assertThat(cat("com.someone.wifi.analyzer")).isEqualTo(BuiltInCategory.TOOLS)
        assertThat(cat("com.someone.unknownthing")).isEqualTo(BuiltInCategory.OTHER)
    }

    @Test fun androidCategory_stillWinsOverKeywords() {
        assertThat(cat("com.someone.weather", ApplicationInfo.CATEGORY_GAME)).isEqualTo(BuiltInCategory.GAMES)
    }

    /**
     * Re-sorting drops the moves that only repeat what automatic sorting does (they would hold an app in place when
     * the rules get better) and moves into categories that no longer exist, and keeps every real move.
     */
    @Test fun resort_keepsManualMoves() = runBlocking<Unit> {
        fun app(pkg: String) = AppEntry(AppKey(pkg, "$pkg.Main", 0), pkg, ApplicationInfo.CATEGORY_UNDEFINED, 0, false)
        val shopee = app("com.shopee.th"); val bank = app("com.scb.phone"); val gone = app("com.example.gone"); val moved = app("com.lazada.android")
        val apps = MutableStateFlow(listOf(shopee, bank, gone, moved))
        val repo = CategoryRepository(db, apps, MutableStateFlow(XeSettings())) { it.name }
        repo.ensureDefaults()
        val byBuiltIn = db.categories().all().associate { it.builtIn to it.id }
        val finance = byBuiltIn[BuiltInCategory.FINANCE.name]!!; val shopping = byBuiltIn[BuiltInCategory.SHOPPING.name]!!
        repo.moveApp(shopee.key, shopping)            // same as automatic: redundant
        repo.moveApp(moved.key, finance)              // a real move
        db.overrides().upsert(AppCategoryOverride(gone.key.encode(), 9999)) // category deleted long ago
        assertThat(repo.resortAutomatically()).isEqualTo(2)
        assertThat(db.overrides().all().map { it.appKey to it.categoryId }).containsExactly(moved.key.encode() to finance)
    }

    @Test fun resort_doesNothingBeforeTheAppListIsKnown() = runBlocking<Unit> {
        val repo = CategoryRepository(db, MutableStateFlow(emptyList()), MutableStateFlow(XeSettings())) { it.name }
        repo.ensureDefaults()
        db.overrides().upsert(AppCategoryOverride("p/p.Main/0", db.categories().all().first().id))
        assertThat(repo.resortAutomatically()).isEqualTo(0)
        assertThat(db.overrides().all()).hasSize(1)
    }
}
