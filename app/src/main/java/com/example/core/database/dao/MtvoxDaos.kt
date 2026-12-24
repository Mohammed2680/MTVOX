package com.example.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.core.database.entity.*
import kotlinx.coroutines.flow.Flow

@Dao
interface InstalledAppDao {
    @Query("SELECT * FROM installed_apps ORDER BY app_name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<InstalledAppEntity>>

    @Query("SELECT * FROM installed_apps")
    suspend fun getAll(): List<InstalledAppEntity>

    @Query("SELECT * FROM installed_apps WHERE package_name = :packageName LIMIT 1")
    suspend fun getByPackage(packageName: String): InstalledAppEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(apps: List<InstalledAppEntity>)

    @Query("UPDATE installed_apps SET is_uninstalled = 1 WHERE package_name NOT IN (:activePackages)")
    suspend fun markRemovedNotIn(activePackages: List<String>)
}

@Dao
interface UsageDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecords(records: List<UsageRecordEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDaily(items: List<UsageDailyEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMonthly(items: List<UsageMonthlyEntity>)

    @Query("SELECT * FROM usage_daily WHERE day_start_ms >= :sinceMs ORDER BY day_start_ms ASC")
    fun observeDailySince(sinceMs: Long): Flow<List<UsageDailyEntity>>

    @Query("SELECT * FROM usage_daily WHERE day_start_ms >= :sinceMs ORDER BY day_start_ms ASC")
    suspend fun getDailySince(sinceMs: Long): List<UsageDailyEntity>

    @Query("SELECT * FROM usage_daily WHERE package_name = :packageName AND day_start_ms >= :sinceMs ORDER BY day_start_ms ASC")
    fun observeAppDaily(packageName: String, sinceMs: Long): Flow<List<UsageDailyEntity>>

    @Query("SELECT * FROM usage_monthly ORDER BY month_key ASC")
    fun observeMonthly(): Flow<List<UsageMonthlyEntity>>

    @Query("SELECT * FROM usage_records WHERE end_time >= :sinceMs ORDER BY start_time ASC")
    fun observeRecordsSince(sinceMs: Long): Flow<List<UsageRecordEntity>>

    @Query("SELECT * FROM usage_records WHERE start_time >= :startMs AND start_time <= :endMs")
    suspend fun getRecordsBetween(startMs: Long, endMs: Long): List<UsageRecordEntity>

    @Query(
        """
        SELECT COALESCE(SUM(rx_bytes + tx_bytes), 0)
        FROM usage_daily
        WHERE day_start_ms >= :startMs AND day_start_ms <= :endMs
          AND (:networkType = 'ALL' OR network_type = :networkType)
        """
    )
    suspend fun sumDailyBytes(startMs: Long, endMs: Long, networkType: String): Long

    @Query("DELETE FROM usage_records WHERE end_time < :olderThanMs")
    suspend fun pruneOldRecords(olderThanMs: Long)

    @Query("DELETE FROM usage_daily")
    suspend fun clearDaily()

    @Query("DELETE FROM usage_monthly")
    suspend fun clearMonthly()

    @Query("DELETE FROM usage_records")
    suspend fun clearRecords()
}

@Dao
interface DataPlanDao {
    @Query("SELECT * FROM data_plans ORDER BY created_at_ms DESC")
    fun observeAll(): Flow<List<DataPlanEntity>>

    @Query("SELECT * FROM data_plans")
    suspend fun getAll(): List<DataPlanEntity>

    @Query("SELECT * FROM data_plans WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DataPlanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(plan: DataPlanEntity): Long

    @Update
    suspend fun update(plan: DataPlanEntity)

    @Query("DELETE FROM data_plans WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface PlanAlertDao {
    @Query("SELECT * FROM plan_alerts ORDER BY triggered_at_ms DESC LIMIT 200")
    fun observeAll(): Flow<List<PlanAlertEntity>>

    @Query("SELECT COUNT(*) FROM plan_alerts WHERE is_read = 0")
    fun observeUnreadCount(): Flow<Int>

    @Query(
        """
        SELECT COUNT(*) FROM plan_alerts
        WHERE ((plan_id = :planId) OR (plan_id IS NULL AND :planId IS NULL))
          AND cycle_key = :cycleKey
          AND alert_type = :alertType
        """
    )
    suspend fun countExisting(planId: Long?, cycleKey: String, alertType: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(alert: PlanAlertEntity): Long

    @Query("UPDATE plan_alerts SET is_read = 1 WHERE id = :id")
    suspend fun markRead(id: Long)

    @Query("UPDATE plan_alerts SET is_read = 1")
    suspend fun markAllRead()

    @Query("DELETE FROM plan_alerts")
    suspend fun clearAll()
}

@Dao
interface FirewallRuleDao {
    @Query("SELECT * FROM firewall_rules ORDER BY updated_at_ms DESC")
    fun observeAll(): Flow<List<FirewallRuleEntity>>

    @Query("SELECT * FROM firewall_rules")
    suspend fun getAll(): List<FirewallRuleEntity>

    @Query("SELECT * FROM firewall_rules WHERE package_name = :packageName LIMIT 1")
    fun observeByPackage(packageName: String): Flow<FirewallRuleEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: FirewallRuleEntity)

    @Query("DELETE FROM firewall_rules WHERE package_name = :packageName")
    suspend fun deleteByPackage(packageName: String)

    @Query("DELETE FROM firewall_rules")
    suspend fun clearAll()
}

@Dao
interface NetworkEventDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: NetworkSessionEntity): Long

    @Query("UPDATE network_sessions SET ended_at_ms = :endedAtMs WHERE id = :id")
    suspend fun closeSession(id: Long, endedAtMs: Long)

    @Query("SELECT * FROM network_sessions ORDER BY started_at_ms DESC LIMIT 50")
    fun observeRecentSessions(): Flow<List<NetworkSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: NetworkEventEntity): Long

    @Query("SELECT * FROM network_events ORDER BY timestamp_ms DESC LIMIT 200")
    fun observeRecentEvents(): Flow<List<NetworkEventEntity>>

    @Query("SELECT * FROM network_events WHERE event_type = 'FIREWALL_BLOCKED' ORDER BY timestamp_ms DESC LIMIT 150")
    fun observeFirewallEvents(): Flow<List<NetworkEventEntity>>

    @Query("DELETE FROM network_events WHERE timestamp_ms < :olderThanMs")
    suspend fun pruneOldEvents(olderThanMs: Long)

    @Query("DELETE FROM network_events")
    suspend fun clearEvents()
}

@Dao
interface SpeedTestDao {
    @Query("SELECT * FROM speed_tests ORDER BY tested_at_ms DESC LIMIT 50")
    fun observeAll(): Flow<List<SpeedTestEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(test: SpeedTestEntity): Long

    @Query("DELETE FROM speed_tests")
    suspend fun clearAll()
}

@Dao
interface AppSettingDao {
    @Query("SELECT * FROM app_settings")
    fun observeAll(): Flow<List<AppSettingEntity>>

    @Query("SELECT value FROM app_settings WHERE key = :key LIMIT 1")
    suspend fun getValue(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(setting: AppSettingEntity)
}
