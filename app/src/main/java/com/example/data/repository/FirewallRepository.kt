package com.example.data.repository

import android.content.Context
import com.example.core.database.MtvoxDatabase
import com.example.core.database.entity.FirewallRuleEntity
import com.example.core.database.entity.NetworkEventEntity
import com.example.core.preferences.MtvoxPreferences
import com.example.domain.model.FirewallAction
import com.example.domain.model.FirewallMode
import com.example.service.firewall.FirewallScheduleWorker
import com.example.service.firewall.MtvoxVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class FirewallRepository(
    private val context: Context,
    private val db: MtvoxDatabase,
    private val prefs: MtvoxPreferences
) {
    fun observeRules(): Flow<List<FirewallRuleEntity>> = db.firewallRuleDao().observeAll()

    fun observeBlockedLogs(): Flow<List<NetworkEventEntity>> = db.networkEventDao().observeFirewallEvents()

    suspend fun setRule(
        packageName: String,
        uid: Int,
        action: FirewallAction,
        scheduleEnabled: Boolean = false,
        scheduleStartMinutes: Int = 22 * 60,
        scheduleEndMinutes: Int = 7 * 60
    ) = withContext(Dispatchers.IO) {
        db.firewallRuleDao().upsert(
            FirewallRuleEntity(
                packageName = packageName,
                uid = uid,
                action = action.key,
                scheduleEnabled = scheduleEnabled,
                scheduleStartMinutes = scheduleStartMinutes,
                scheduleEndMinutes = scheduleEndMinutes,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        FirewallScheduleWorker.scheduleNext(context)
        MtvoxVpnService.reload(context)
    }

    suspend fun setMode(mode: FirewallMode) {
        prefs.setFirewallMode(mode)
        MtvoxVpnService.reload(context)
    }

    suspend fun enableFirewall() {
        prefs.setFirewallEnabled(true)
        FirewallScheduleWorker.scheduleNext(context)
        MtvoxVpnService.start(context)
    }

    suspend fun disableFirewall() {
        prefs.setFirewallEnabled(false)
        FirewallScheduleWorker.cancel(context)
        MtvoxVpnService.stop(context)
    }

    suspend fun resetAllRules() = withContext(Dispatchers.IO) {
        db.firewallRuleDao().clearAll()
        FirewallScheduleWorker.cancel(context)
        MtvoxVpnService.reload(context)
    }
}
