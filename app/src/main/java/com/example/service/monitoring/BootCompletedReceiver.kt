package com.example.service.monitoring

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.core.database.MtvoxDatabase
import com.example.core.database.entity.NetworkEventEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            UsageSyncWorker.schedule(context, 15)
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    MtvoxDatabase.getInstance(context).networkEventDao().insertEvent(
                        NetworkEventEntity(
                            eventType = if (action == Intent.ACTION_BOOT_COMPLETED) "DEVICE_REBOOT" else "APP_UPDATED",
                            details = "Rescheduled MTVOX usage sync cleanly without losing historical records."
                        )
                    )
                } finally {
                    pending.finish()
                }
            }
        }
    }
}
