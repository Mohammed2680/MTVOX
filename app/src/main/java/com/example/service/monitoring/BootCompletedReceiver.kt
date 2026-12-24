package com.example.service.monitoring

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import com.example.R
import com.example.core.database.MtvoxDatabase
import com.example.core.database.entity.NetworkEventEntity
import com.example.core.preferences.MtvoxPreferences
import com.example.service.firewall.FirewallScheduleWorker
import com.example.service.firewall.MtvoxVpnService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val pending = goAsync()
            val appCtx = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val prefs = MtvoxPreferences(appCtx).preferencesFlow.first()
                    val intervalMinutes = prefs.monitoringIntervalMinutes.coerceAtLeast(15)
                    UsageSyncWorker.schedule(appCtx, intervalMinutes)

                    var firewallNote = "sync=${intervalMinutes}m"
                    if (prefs.firewallEnabled) {
                        val prepared = try {
                            VpnService.prepare(appCtx) == null
                        } catch (_: Throwable) {
                            false
                        }
                        if (prepared) {
                            try {
                                MtvoxVpnService.start(appCtx)
                                FirewallScheduleWorker.scheduleNext(appCtx)
                                firewallNote += ", firewall=restarted"
                            } catch (_: Throwable) {
                                AlertNotifier.showAlert(
                                    context = appCtx,
                                    title = appCtx.getString(R.string.alert_firewall_reboot_title),
                                    message = appCtx.getString(R.string.alert_firewall_reboot_body),
                                    channelId = AlertNotifier.CHANNEL_ALERTS
                                )
                                firewallNote += ", firewall=awaiting_user"
                            }
                        } else {
                            AlertNotifier.showAlert(
                                context = appCtx,
                                title = appCtx.getString(R.string.alert_firewall_reboot_title),
                                message = appCtx.getString(R.string.alert_firewall_reboot_body),
                                channelId = AlertNotifier.CHANNEL_ALERTS
                            )
                            firewallNote += ", firewall=needs_consent"
                        }
                    }

                    MtvoxDatabase.getInstance(appCtx).networkEventDao().insertEvent(
                        NetworkEventEntity(
                            eventType = if (action == Intent.ACTION_BOOT_COMPLETED) "DEVICE_REBOOT" else "APP_UPDATED",
                            details = "Rescheduled NetShield cleanly ($firewallNote) without losing historical records."
                        )
                    )
                } catch (_: Throwable) {
                    // Prevent broadcast receiver crashes on locked/direct-boot or restricted OEM ROMs.
                } finally {
                    pending.finish()
                }
            }
        }
    }
}
