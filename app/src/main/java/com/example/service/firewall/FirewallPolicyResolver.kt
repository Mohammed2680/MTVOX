package com.example.service.firewall

import com.example.core.common.CycleCalculator
import com.example.core.database.entity.FirewallRuleEntity
import com.example.domain.model.FirewallAction
import com.example.domain.model.FirewallMode
import com.example.domain.model.NetworkType
import java.util.Calendar

/**
 * Pure, testable rule evaluation engine separated cleanly from UI and VpnService.
 */
object FirewallPolicyResolver {

    /**
     * Essential Android OS / connectivity validation / DNS packages that must NEVER be routed
     * into the local black-hole sinkhole, otherwise Wi-Fi shows "Connected, no internet".
     */
    val PROTECTED_CORE_PACKAGES: Set<String> = setOf(
        "android",
        "com.android.captiveportallogin",
        "com.google.android.captiveportallogin",
        "com.android.networkstack",
        "com.google.android.networkstack",
        "com.android.networkstack.tethering",
        "com.google.android.networkstack.tethering",
        "com.android.networkstack.permissionconfig",
        "com.android.connectivity.resources",
        "com.google.android.connectivity.resources",
        "com.android.wifi.resources",
        "com.google.android.wifi.resources",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.systemui",
        "com.android.settings",
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.android.dns"
    )

    fun isProtectedPackage(packageName: String, selfPackage: String): Boolean {
        return packageName == selfPackage ||
            packageName.isBlank() ||
            packageName.startsWith("android.") ||
            packageName.startsWith("uid:") ||
            packageName in PROTECTED_CORE_PACKAGES
    }

    /**
     * Returns true if the given app should be blocked (routed to local sinkhole) on the active network.
     */
    fun shouldBlockApp(
        rule: FirewallRuleEntity?,
        mode: FirewallMode,
        activeNetwork: NetworkType,
        nowMinutesOfDay: Int = currentMinutesOfDay(),
        isAppInForeground: Boolean = false
    ): Boolean {
        val action = FirewallAction.fromKey(rule?.action)

        // Check schedule window if configured
        val ruleAppliesNow = if (rule?.scheduleEnabled == true) {
            CycleCalculator.isWithinSchedule(
                nowMinutesOfDay = nowMinutesOfDay,
                startMinutes = rule.scheduleStartMinutes,
                endMinutes = rule.scheduleEndMinutes
            )
        } else {
            true
        }

        if (!ruleAppliesNow) {
            // Outside scheduled window, allow in blocklist mode or defer to mode default
            return mode == FirewallMode.ALLOWLIST && action != FirewallAction.ALLOW
        }

        return when (mode) {
            FirewallMode.BLOCKLIST -> when (action) {
                FirewallAction.ALLOW -> false
                FirewallAction.BLOCK -> true
                FirewallAction.WIFI_ONLY -> activeNetwork != NetworkType.WIFI
                FirewallAction.MOBILE_ONLY -> activeNetwork != NetworkType.MOBILE
                FirewallAction.BLOCK_BACKGROUND -> !isAppInForeground
            }

            FirewallMode.ALLOWLIST -> when (action) {
                FirewallAction.ALLOW -> false
                FirewallAction.WIFI_ONLY -> activeNetwork != NetworkType.WIFI
                FirewallAction.MOBILE_ONLY -> activeNetwork != NetworkType.MOBILE
                FirewallAction.BLOCK -> true
                FirewallAction.BLOCK_BACKGROUND -> !isAppInForeground
            }
        }
    }

    /**
     * Computes packages to route into the local sinkhole TUN (addAllowedApplication) for BLOCKLIST mode,
     * OR packages to exempt from the TUN (addDisallowedApplication) for ALLOWLIST mode.
     *
     * Protected OS networking packages and synthetic usage buckets are NEVER blocked so Wi-Fi
     * validation, captive-portal checks, and DNS stay healthy across the whole device.
     */
    fun resolveTunnelSelection(
        allPackages: List<String>,
        rules: List<FirewallRuleEntity>,
        mode: FirewallMode,
        activeNetwork: NetworkType,
        selfPackage: String,
        nowMinutesOfDay: Int = currentMinutesOfDay()
    ): TunnelSelection {
        val rulesByPkg = rules.associateBy { it.packageName }
        return if (mode == FirewallMode.BLOCKLIST) {
            val blocked = allPackages
                .distinct()
                .filter { pkg ->
                    !isProtectedPackage(pkg, selfPackage) && shouldBlockApp(
                        rule = rulesByPkg[pkg],
                        mode = FirewallMode.BLOCKLIST,
                        activeNetwork = activeNetwork,
                        nowMinutesOfDay = nowMinutesOfDay
                    )
                }
            TunnelSelection(useAllowListMode = false, packages = blocked)
        } else {
            val explicitlyAllowed = (allPackages + PROTECTED_CORE_PACKAGES + selfPackage)
                .distinct()
                .filter { pkg ->
                    isProtectedPackage(pkg, selfPackage) || !shouldBlockApp(
                        rule = rulesByPkg[pkg],
                        mode = FirewallMode.ALLOWLIST,
                        activeNetwork = activeNetwork,
                        nowMinutesOfDay = nowMinutesOfDay
                    )
                }
            TunnelSelection(useAllowListMode = true, packages = explicitlyAllowed)
        }
    }

    /**
     * Computes the exact list of non-protected packages to route into the local sinkhole TUN
     * via addAllowedApplication() in BOTH Blocklist and Allowlist modes.
     *
     * This guarantees Android system/OEM networking, captive-portal, DNS, and Wi-Fi validation
     * packages are NEVER captured into the VPN tunnel even without QUERY_ALL_PACKAGES.
     */
    fun resolveBlockedPackages(
        allPackages: List<String>,
        rules: List<FirewallRuleEntity>,
        mode: FirewallMode,
        activeNetwork: NetworkType,
        selfPackage: String,
        nowMinutesOfDay: Int = currentMinutesOfDay()
    ): List<String> {
        val rulesByPkg = rules.associateBy { it.packageName }
        return allPackages
            .distinct()
            .filter { pkg ->
                !isProtectedPackage(pkg, selfPackage) && shouldBlockApp(
                    rule = rulesByPkg[pkg],
                    mode = mode,
                    activeNetwork = activeNetwork,
                    nowMinutesOfDay = nowMinutesOfDay
                )
            }
    }

    fun currentMinutesOfDay(): Int {
        val cal = Calendar.getInstance()
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }

    data class TunnelSelection(
        val useAllowListMode: Boolean,
        val packages: List<String>
    )
}
