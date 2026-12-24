package com.example.core.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppLanguage
import com.example.domain.model.FirewallMode
import com.example.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.mtvoxDataStore: DataStore<Preferences> by preferencesDataStore(name = "mtvox_prefs")

data class UserPreferences(
    val language: AppLanguage = AppLanguage.ARABIC,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val onboardingCompleted: Boolean = false,
    val permissionSetupCompleted: Boolean = false,
    val firewallEnabled: Boolean = false,
    val firewallMode: FirewallMode = FirewallMode.BLOCKLIST,
    val dailyAlertLimitBytes: Long = 0L,
    val anomalyAlertsEnabled: Boolean = true,
    val networkAlertsEnabled: Boolean = true,
    val monitoringIntervalMinutes: Int = 720,
    val lastSyncTimestampMs: Long = 0L,
    val lastTrafficRxTotal: Long = -1L,
    val lastTrafficTxTotal: Long = -1L,
    val lastTrafficMobileRx: Long = -1L,
    val lastTrafficMobileTx: Long = -1L
)

class MtvoxPreferences(private val context: Context) {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val PERMISSION_SETUP_DONE = booleanPreferencesKey("permission_setup_done")
        val FIREWALL_ENABLED = booleanPreferencesKey("firewall_enabled")
        val FIREWALL_MODE = stringPreferencesKey("firewall_mode")
        val DAILY_LIMIT_BYTES = longPreferencesKey("daily_limit_bytes")
        val ANOMALY_ALERTS = booleanPreferencesKey("anomaly_alerts")
        val NETWORK_ALERTS = booleanPreferencesKey("network_alerts")
        val SYNC_INTERVAL_MIN = intPreferencesKey("sync_interval_min")
        val LAST_SYNC_MS = longPreferencesKey("last_sync_ms")
        val LAST_RX = longPreferencesKey("last_traffic_rx")
        val LAST_TX = longPreferencesKey("last_traffic_tx")
        val LAST_MOBILE_RX = longPreferencesKey("last_traffic_mobile_rx")
        val LAST_MOBILE_TX = longPreferencesKey("last_traffic_mobile_tx")
    }

    val preferencesFlow: Flow<UserPreferences> = context.mtvoxDataStore.data.map { p ->
        UserPreferences(
            language = AppLanguage.fromCode(p[Keys.LANGUAGE]),
            themeMode = ThemeMode.fromKey(p[Keys.THEME_MODE]),
            onboardingCompleted = p[Keys.ONBOARDING_DONE] ?: false,
            permissionSetupCompleted = p[Keys.PERMISSION_SETUP_DONE] ?: false,
            firewallEnabled = p[Keys.FIREWALL_ENABLED] ?: false,
            firewallMode = FirewallMode.fromKey(p[Keys.FIREWALL_MODE]),
            dailyAlertLimitBytes = p[Keys.DAILY_LIMIT_BYTES] ?: 0L,
            anomalyAlertsEnabled = p[Keys.ANOMALY_ALERTS] ?: true,
            networkAlertsEnabled = p[Keys.NETWORK_ALERTS] ?: true,
            monitoringIntervalMinutes = (p[Keys.SYNC_INTERVAL_MIN] ?: 720).let { if (it < 360) 720 else it },
            lastSyncTimestampMs = p[Keys.LAST_SYNC_MS] ?: 0L,
            lastTrafficRxTotal = p[Keys.LAST_RX] ?: -1L,
            lastTrafficTxTotal = p[Keys.LAST_TX] ?: -1L,
            lastTrafficMobileRx = p[Keys.LAST_MOBILE_RX] ?: -1L,
            lastTrafficMobileTx = p[Keys.LAST_MOBILE_TX] ?: -1L
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.mtvoxDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.mtvoxDataStore.edit { it[Keys.THEME_MODE] = mode.key }
    }

    suspend fun setOnboardingCompleted(done: Boolean) {
        context.mtvoxDataStore.edit { it[Keys.ONBOARDING_DONE] = done }
    }

    suspend fun setPermissionSetupCompleted(done: Boolean) {
        context.mtvoxDataStore.edit { it[Keys.PERMISSION_SETUP_DONE] = done }
    }

    suspend fun setFirewallEnabled(enabled: Boolean) {
        context.mtvoxDataStore.edit { it[Keys.FIREWALL_ENABLED] = enabled }
    }

    suspend fun setFirewallMode(mode: FirewallMode) {
        context.mtvoxDataStore.edit { it[Keys.FIREWALL_MODE] = mode.key }
    }

    suspend fun setDailyAlertLimitBytes(bytes: Long) {
        context.mtvoxDataStore.edit { it[Keys.DAILY_LIMIT_BYTES] = bytes.coerceAtLeast(0L) }
    }

    suspend fun setAnomalyAlertsEnabled(enabled: Boolean) {
        context.mtvoxDataStore.edit { it[Keys.ANOMALY_ALERTS] = enabled }
    }

    suspend fun setNetworkAlertsEnabled(enabled: Boolean) {
        context.mtvoxDataStore.edit { it[Keys.NETWORK_ALERTS] = enabled }
    }

    suspend fun setSyncIntervalMinutes(minutes: Int) {
        context.mtvoxDataStore.edit { it[Keys.SYNC_INTERVAL_MIN] = minutes.coerceAtLeast(15) }
    }

    suspend fun recordLastSync(timestampMs: Long) {
        context.mtvoxDataStore.edit { it[Keys.LAST_SYNC_MS] = timestampMs }
    }

    suspend fun recordTrafficSnapshot(rx: Long, tx: Long, mobileRx: Long, mobileTx: Long) {
        context.mtvoxDataStore.edit {
            it[Keys.LAST_RX] = rx
            it[Keys.LAST_TX] = tx
            it[Keys.LAST_MOBILE_RX] = mobileRx
            it[Keys.LAST_MOBILE_TX] = mobileTx
        }
    }
}
