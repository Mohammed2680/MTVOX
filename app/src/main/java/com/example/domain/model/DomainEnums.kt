package com.example.domain.model

enum class NetworkType(val key: String) {
    ALL("ALL"),
    WIFI("WIFI"),
    MOBILE("MOBILE"),
    ETHERNET("ETHERNET"),
    NONE("NONE");

    companion object {
        fun fromKey(key: String?): NetworkType =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: NONE
    }
}

enum class DataSource(val key: String) {
    NETWORK_STATS_MANAGER("NETWORK_STATS_MANAGER"),
    TRAFFIC_STATS_DELTA("TRAFFIC_STATS_DELTA"),
    VPN_FIREWALL("VPN_FIREWALL"),
    SYSTEM_UNAVAILABLE("SYSTEM_UNAVAILABLE");

    companion object {
        fun fromKey(key: String?): DataSource =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: SYSTEM_UNAVAILABLE
    }
}

enum class FirewallAction(val key: String) {
    ALLOW("ALLOW"),
    BLOCK("BLOCK"),
    WIFI_ONLY("WIFI_ONLY"),
    MOBILE_ONLY("MOBILE_ONLY"),
    BLOCK_BACKGROUND("BLOCK_BACKGROUND");

    companion object {
        fun fromKey(key: String?): FirewallAction =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: ALLOW
    }
}

enum class FirewallMode(val key: String) {
    BLOCKLIST("BLOCKLIST"),
    ALLOWLIST("ALLOWLIST");

    companion object {
        fun fromKey(key: String?): FirewallMode =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: BLOCKLIST
    }
}

enum class PlanCycle(val key: String) {
    DAILY("DAILY"),
    WEEKLY("WEEKLY"),
    MONTHLY("MONTHLY"),
    CUSTOM("CUSTOM");

    companion object {
        fun fromKey(key: String?): PlanCycle =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: MONTHLY
    }
}

enum class AlertType(val key: String) {
    QUOTA_50("QUOTA_50"),
    QUOTA_80("QUOTA_80"),
    QUOTA_90("QUOTA_90"),
    QUOTA_100("QUOTA_100"),
    DAILY_LIMIT_EXCEEDED("DAILY_LIMIT_EXCEEDED"),
    ANOMALY_SPIKE("ANOMALY_SPIKE"),
    HIGH_USAGE_APP("HIGH_USAGE_APP"),
    WIFI_DISCONNECTED("WIFI_DISCONNECTED"),
    INTERNET_RESTORED("INTERNET_RESTORED"),
    MONITORING_STOPPED("MONITORING_STOPPED"),
    FIREWALL_CONFLICT("FIREWALL_CONFLICT");

    companion object {
        fun fromKey(key: String?): AlertType =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: QUOTA_80
    }
}

enum class TimeRange(val key: String, val days: Int) {
    LAST_24H("24H", 1),
    LAST_7D("7D", 7),
    LAST_30D("30D", 30),
    LAST_12M("12M", 365)
}

enum class AppSortOption(val key: String) {
    TOTAL_DESC("TOTAL_DESC"),
    DOWNLOAD_DESC("DOWNLOAD_DESC"),
    UPLOAD_DESC("UPLOAD_DESC"),
    WIFI_DESC("WIFI_DESC"),
    MOBILE_DESC("MOBILE_DESC"),
    NAME_ASC("NAME_ASC")
}

enum class AppLanguage(val code: String, val isRtl: Boolean) {
    ENGLISH("en", false),
    ARABIC("ar", true);

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ARABIC
    }
}

enum class ThemeMode(val key: String) {
    SYSTEM("SYSTEM"),
    LIGHT("LIGHT"),
    DARK("DARK");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: SYSTEM
    }
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String, val recoverable: Boolean = true) : UiState<Nothing>
}
