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

    @Test
    fun cycleCalculator_minutesUntilNextScheduleTransition() {
        assertNull(CycleCalculator.minutesUntilNextScheduleTransition(12 * 60, emptyList()))
        assertNull(CycleCalculator.minutesUntilNextScheduleTransition(12 * 60, listOf(8 * 60 to 8 * 60)))

        // Daytime window 09:00 -> 17:00
        val dayWindow = listOf(9 * 60 to 17 * 60)
        assertEquals(30, CycleCalculator.minutesUntilNextScheduleTransition(8 * 60 + 30, dayWindow))
        assertEquals(300, CycleCalculator.minutesUntilNextScheduleTransition(12 * 60, dayWindow))
        assertEquals(900, CycleCalculator.minutesUntilNextScheduleTransition(18 * 60, dayWindow))

        // Overnight window 22:00 -> 07:00
        val nightWindow = listOf(22 * 60 to 7 * 60)
        assertEquals(60, CycleCalculator.minutesUntilNextScheduleTransition(21 * 60, nightWindow))
        assertEquals(450, CycleCalculator.minutesUntilNextScheduleTransition(23 * 60 + 30, nightWindow))
        assertEquals(45, CycleCalculator.minutesUntilNextScheduleTransition(6 * 60 + 15, nightWindow))

        // Multiple windows picks the earliest upcoming boundary
        assertEquals(
            45,
            CycleCalculator.minutesUntilNextScheduleTransition(
                nowMinutesOfDay = 21 * 60 + 15,
                windows = listOf(9 * 60 to 17 * 60, 22 * 60 to 7 * 60)
            )
        )
    }

    @Test
    fun firewallPolicyResolver_protectsCoreSystemAndWifiValidationPackages() {
        val rules = listOf(
            FirewallRuleEntity("com.google.android.gms", 1001, FirewallAction.BLOCK.key),
            FirewallRuleEntity("com.android.captiveportallogin", 1002, FirewallAction.BLOCK.key),
            FirewallRuleEntity("android.system_other", 1000, FirewallAction.BLOCK.key),
            FirewallRuleEntity("uid:1000", 1000, FirewallAction.BLOCK.key),
            FirewallRuleEntity("com.user.social", 10150, FirewallAction.BLOCK.key)
        )
        val all = listOf(
            "com.mtvox",
            "com.google.android.gms",
            "com.android.captiveportallogin",
            "android.system_other",
            "uid:1000",
            "com.user.social"
        )

        val blocklist = FirewallPolicyResolver.resolveTunnelSelection(
            allPackages = all,
            rules = rules,
            mode = FirewallMode.BLOCKLIST,
            activeNetwork = NetworkType.WIFI,
            selfPackage = "com.mtvox"
        )
        assertFalse(blocklist.useAllowListMode)
        assertEquals(listOf("com.user.social"), blocklist.packages)

        val allowlist = FirewallPolicyResolver.resolveTunnelSelection(
            allPackages = all,
            rules = rules,
            mode = FirewallMode.ALLOWLIST,
            activeNetwork = NetworkType.WIFI,
            selfPackage = "com.mtvox"
        )
        assertTrue(allowlist.useAllowListMode)
        assertTrue(allowlist.packages.contains("com.mtvox"))
        assertTrue(allowlist.packages.contains("com.google.android.gms"))
        assertTrue(allowlist.packages.contains("com.android.captiveportallogin"))
        assertTrue(allowlist.packages.contains("com.android.networkstack"))
        assertFalse(allowlist.packages.contains("com.user.social"))

        val blockedInBlocklist = FirewallPolicyResolver.resolveBlockedPackages(
            allPackages = all,
            rules = rules,
            mode = FirewallMode.BLOCKLIST,
            activeNetwork = NetworkType.WIFI,
            selfPackage = "com.mtvox"
        )
        assertEquals(listOf("com.user.social"), blockedInBlocklist)

        val allWithAllowedUser = all + "com.user.allowed"
        val rulesWithAllowedUser = rules + FirewallRuleEntity(
            "com.user.allowed",
            10151,
            FirewallAction.ALLOW.key
        )
        val blockedInAllowlist = FirewallPolicyResolver.resolveBlockedPackages(
            allPackages = allWithAllowedUser,
            rules = rulesWithAllowedUser,
            mode = FirewallMode.ALLOWLIST,
            activeNetwork = NetworkType.WIFI,
            selfPackage = "com.mtvox"
        )
        assertEquals(listOf("com.user.social"), blockedInAllowlist)
    }

    @Test
    fun networkDiagnostics_sanitizesHostAndPrefersIpv4() {
        assertEquals(
            "speed.cloudflare.com",
            com.example.data.network.NetworkDiagnosticsClient.sanitizeHost("  https://speed.cloudflare.com/__down?bytes=10  ")
        )
        assertEquals(
            "1.1.1.1",
            com.example.data.network.NetworkDiagnosticsClient.sanitizeHost("http://1.1.1.1:443/test")
        )

        val v6 = java.net.InetAddress.getByName("2606:4700:4700::1111")
        val v4 = java.net.InetAddress.getByName("1.1.1.1")
        val ordered = com.example.data.network.NetworkDiagnosticsClient.orderIpv4First(listOf(v6, v4))
        assertEquals(v4, ordered.first())
        assertEquals(v6, ordered.last())
    }

    @Test
    fun timeFormatter_uses12HourArabicWithoutSecondsOrLeadingZero() {
        val tf = com.example.core.common.TimeFormatter
        val cal = java.util.Calendar.getInstance()

        cal.set(2026, java.util.Calendar.DECEMBER, 24, 17, 26, 33)
        assertEquals("5:26 م", tf.formatTime(cal.timeInMillis))

        cal.set(2026, java.util.Calendar.DECEMBER, 24, 8, 30, 0)
        assertEquals("8:30 ص", tf.formatTime(cal.timeInMillis))

        cal.set(2026, java.util.Calendar.DECEMBER, 24, 0, 5, 12)
        assertEquals("12:05 ص", tf.formatTime(cal.timeInMillis))

        cal.set(2026, java.util.Calendar.DECEMBER, 24, 12, 0, 0)
        assertEquals("12:00 م", tf.formatTime(cal.timeInMillis))

        cal.set(2026, java.util.Calendar.DECEMBER, 24, 23, 59, 59)
        assertEquals("11:59 م", tf.formatTime(cal.timeInMillis))

        assertEquals("10:00 م – 7:00 ص", tf.formatRange(22 * 60, 7 * 60))
        assertEquals("5 م", tf.formatHourShort(17))
        assertEquals("8 ص", tf.formatHourShort(8))
    }
}
