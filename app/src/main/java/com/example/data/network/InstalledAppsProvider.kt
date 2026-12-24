package com.example.data.network

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import com.example.core.database.entity.InstalledAppEntity
import java.util.concurrent.ConcurrentHashMap

class InstalledAppsProvider(private val context: Context) {

    private val iconCache = ConcurrentHashMap<String, Drawable>()

    fun queryInstalledApps(): List<InstalledAppEntity> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val uniquePackages = linkedMapOf<String, ApplicationInfo>()
        resolveInfos.forEach { ri ->
            val ai = ri.activityInfo?.applicationInfo ?: return@forEach
            uniquePackages[ai.packageName] = ai
        }

        // Ensure NetShield itself is visible for reference
        try {
            uniquePackages.putIfAbsent(context.packageName, context.applicationInfo)
        } catch (_: Throwable) {
        }

        // Count UID sharing so we accurately disclose shared-UID apps
        val uidCounts = mutableMapOf<Int, Int>()
        uniquePackages.values.forEach { ai ->
            uidCounts[ai.uid] = (uidCounts[ai.uid] ?: 0) + 1
        }

        val now = System.currentTimeMillis()
        return uniquePackages.values.map { ai ->
            val label = try {
                pm.getApplicationLabel(ai).toString().ifBlank { ai.packageName }
            } catch (_: Throwable) {
                ai.packageName
            }
            val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val hasInternet = pm.checkPermission(
                android.Manifest.permission.INTERNET,
                ai.packageName
            ) == PackageManager.PERMISSION_GRANTED
            InstalledAppEntity(
                packageName = ai.packageName,
                appName = label,
                uid = ai.uid,
                sharedUidCount = uidCounts[ai.uid] ?: 1,
                isSystemApp = isSystem,
                isUninstalled = false,
                hasInternetPermission = hasInternet,
                statsAvailable = true,
                lastSeenMs = now
            )
        }.sortedBy { it.appName.lowercase() }
    }

    fun getAppIcon(packageName: String): Drawable? {
        iconCache[packageName]?.let { return it }
        return try {
            val icon = context.packageManager.getApplicationIcon(packageName)
            iconCache[packageName] = icon
            icon
        } catch (_: Throwable) {
            null
        }
    }
}
