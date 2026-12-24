package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.MtvoxDatabase
import com.example.core.database.entity.*
import com.example.domain.model.FirewallAction
import com.example.domain.model.FirewallMode
import com.example.domain.model.NetworkType
import com.example.domain.usecase.EvaluateSmartAlertsUseCase
import com.example.service.firewall.FirewallPolicyResolver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class MtvoxDatabaseRobolectricTest {

    private lateinit var db: MtvoxDatabase

    @Before
    fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, MtvoxDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun dataPlans_remainIndependentOnEditAndDelete() = runBlocking {
        val mobileId = db.dataPlanDao().insert(
            DataPlanEntity(
                name = "Mobile 10GB",
                networkType = "MOBILE",
                cycle = "MONTHLY",
                quotaBytes = 10L * 1024 * 1024 * 1024,
                startDateMs = 1000L,
                endDateMs = 2000L
            )
        )
        val wifiId = db.dataPlanDao().insert(
            DataPlanEntity(
                name = "Wi-Fi 50GB",
                networkType = "WIFI",
                cycle = "MONTHLY",
                quotaBytes = 50L * 1024 * 1024 * 1024,
                startDateMs = 1000L,
                endDateMs = 2000L
            )
        )

        db.dataPlanDao().deleteById(mobileId)
        val remaining = db.dataPlanDao().getAll()
        assertEquals(1, remaining.size)
        assertEquals(wifiId, remaining.first().id)
        assertEquals("Wi-Fi 50GB", remaining.first().name)
    }

    @Test
    fun planAlerts_deduplicatesWithinSameCycle() = runBlocking {
        val first = db.planAlertDao().insertIgnore(
            PlanAlertEntity(
                planId = 1L,
                cycleKey = "2026-12-01",
                alertType = "QUOTA_80",
                title = "80% reached",
                message = "8 GB of 10 GB"
            )
        )
        val second = db.planAlertDao().insertIgnore(
            PlanAlertEntity(
                planId = 1L,
                cycleKey = "2026-12-01",
                alertType = "QUOTA_80",
                title = "80% reached duplicate",
                message = "Should be ignored"
            )
        )
        assertTrue(first > 0L)
        assertEquals(-1L, second)
        assertEquals(1, db.planAlertDao().observeAll().first().size)
    }

    @Test
    fun firewallRules_scheduleAndBlockBackgroundLogic() = runBlocking {
        val rule = FirewallRuleEntity(
            packageName = "app.video",
            uid = 10500,
            action = FirewallAction.BLOCK_BACKGROUND.key,
            scheduleEnabled = true,
            scheduleStartMinutes = 22 * 60,
            scheduleEndMinutes = 7 * 60
        )
        db.firewallRuleDao().upsert(rule)
        val saved = db.firewallRuleDao().observeByPackage("app.video").first()
        assertNotNull(saved)
        assertTrue(saved!!.scheduleEnabled)

        // During scheduled window (23:00): blocked in background, allowed in foreground
        assertTrue(
            FirewallPolicyResolver.shouldBlockApp(
                rule = saved,
                mode = FirewallMode.BLOCKLIST,
                activeNetwork = NetworkType.MOBILE,
                nowMinutesOfDay = 23 * 60,
                isAppInForeground = false
            )
        )
        assertFalse(
            FirewallPolicyResolver.shouldBlockApp(
                rule = saved,
                mode = FirewallMode.BLOCKLIST,
                activeNetwork = NetworkType.MOBILE,
                nowMinutesOfDay = 23 * 60,
                isAppInForeground = true
            )
        )
        // Outside scheduled window (12:00): allowed even in background
        assertFalse(
            FirewallPolicyResolver.shouldBlockApp(
                rule = saved,
                mode = FirewallMode.BLOCKLIST,
                activeNetwork = NetworkType.MOBILE,
                nowMinutesOfDay = 12 * 60,
                isAppInForeground = false
            )
        )
    }

    @Test
    fun networkSessions_openAndCloseProperly() = runBlocking {
        val sessionId = db.networkEventDao().insertSession(
            NetworkSessionEntity(
                networkType = "WIFI",
                isMetered = false,
                startedAtMs = 1_000L
            )
        )
        db.networkEventDao().closeSession(sessionId, 5_000L)
        val sessions = db.networkEventDao().observeRecentSessions().first()
        assertEquals(1, sessions.size)
        assertEquals(5_000L, sessions.first().endedAtMs)
    }

    @Test
    fun customThresholdsParser_sanitizesInvalidAndDuplicates() {
        val parsed = EvaluateSmartAlertsUseCase.parseCustomThresholds("75, 60; abc, 75, 0, 250, 95")
        assertEquals(listOf(60, 75, 95), parsed)
    }
}
