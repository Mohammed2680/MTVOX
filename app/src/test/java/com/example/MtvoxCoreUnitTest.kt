package com.example

import com.example.core.common.ByteFormatter
import com.example.core.common.CycleCalculator
import com.example.core.database.entity.FirewallRuleEntity
import com.example.domain.model.FirewallAction
import com.example.domain.model.FirewallMode
import com.example.domain.model.NetworkType
import com.example.domain.model.PlanCycle
import com.example.service.firewall.FirewallPolicyResolver
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class MtvoxCoreUnitTest {

    @Test
    fun byteFormatter_formatsUnitsConsistently() {
        assertEquals("512 B", ByteFormatter.format(512L))
        assertEquals("1.0 KB", ByteFormatter.format(1024L))
        assertEquals("1.00 MB", ByteFormatter.format(1024L * 1024L))
        assertEquals("1.50 GB", ByteFormatter.format((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun cycleCalculator_handlesFebruaryMonthLengthClamp() {
        val tz = TimeZone.getTimeZone("UTC")
        val feb10 = Calendar.getInstance(tz).apply {
            set(2026, Calendar.FEBRUARY, 10, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val window = CycleCalculator.currentWindow(
            cycle = PlanCycle.MONTHLY,
            planStartMs = feb10,
            planEndMs = feb10,
            resetDayOfMonth = 31,
            nowMs = feb10,
            timeZone = tz
        )
        val endCal = Calendar.getInstance(tz).apply { timeInMillis = window.endMs }
        assertEquals(Calendar.FEBRUARY, endCal.get(Calendar.MONTH))
        assertEquals(28, endCal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun cycleCalculator_overnightScheduleWindow() {
        assertTrue(CycleCalculator.isWithinSchedule(nowMinutesOfDay = 23 * 60, startMinutes = 22 * 60, endMinutes = 7 * 60))
        assertTrue(CycleCalculator.isWithinSchedule(nowMinutesOfDay = 6 * 60, startMinutes = 22 * 60, endMinutes = 7 * 60))
        assertFalse(CycleCalculator.isWithinSchedule(nowMinutesOfDay = 12 * 60, startMinutes = 22 * 60, endMinutes = 7 * 60))
    }

    @Test
    fun firewallPolicyResolver_enforcesBlockWifiMobileAndAllowlist() {
        val rules = listOf(
            FirewallRuleEntity("app.blocked", 101, FirewallAction.BLOCK.key),
            FirewallRuleEntity("app.wifionly", 102, FirewallAction.WIFI_ONLY.key),
            FirewallRuleEntity("app.mobileonly", 103, FirewallAction.MOBILE_ONLY.key),
            FirewallRuleEntity("app.allowed", 104, FirewallAction.ALLOW.key)
        )
        val all = listOf("com.mtvox", "app.blocked", "app.wifionly", "app.mobileonly", "app.allowed", "app.other")

        val blocklistOnMobile = FirewallPolicyResolver.resolveTunnelSelection(
            allPackages = all,
            rules = rules,
            mode = FirewallMode.BLOCKLIST,
            activeNetwork = NetworkType.MOBILE,
            selfPackage = "com.mtvox"
        )
        assertFalse(blocklistOnMobile.useAllowListMode)
        assertTrue(blocklistOnMobile.packages.contains("app.blocked"))
        assertTrue(blocklistOnMobile.packages.contains("app.wifionly"))
        assertFalse(blocklistOnMobile.packages.contains("app.mobileonly"))
        assertFalse(blocklistOnMobile.packages.contains("app.allowed"))
        assertFalse(blocklistOnMobile.packages.contains("com.mtvox"))

        val allowlistOnWifi = FirewallPolicyResolver.resolveTunnelSelection(
            allPackages = all,
            rules = rules,
            mode = FirewallMode.ALLOWLIST,
            activeNetwork = NetworkType.WIFI,
            selfPackage = "com.mtvox"
        )
        assertTrue(allowlistOnWifi.useAllowListMode)
        assertTrue(allowlistOnWifi.packages.contains("com.mtvox"))
        assertTrue(allowlistOnWifi.packages.contains("app.allowed"))
        assertTrue(allowlistOnWifi.packages.contains("app.wifionly"))
        assertFalse(allowlistOnWifi.packages.contains("app.blocked"))
        assertFalse(allowlistOnWifi.packages.contains("app.mobileonly"))
    }
}
