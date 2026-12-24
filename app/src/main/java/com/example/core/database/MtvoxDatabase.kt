package com.example.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.core.database.dao.*
import com.example.core.database.entity.*

@Database(
    entities = [
        InstalledAppEntity::class,
        UsageRecordEntity::class,
        UsageDailyEntity::class,
        UsageMonthlyEntity::class,
        DataPlanEntity::class,
        PlanAlertEntity::class,
        FirewallRuleEntity::class,
        NetworkSessionEntity::class,
        NetworkEventEntity::class,
        SpeedTestEntity::class,
        AppSettingEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MtvoxDatabase : RoomDatabase() {
    abstract fun installedAppDao(): InstalledAppDao
    abstract fun usageDao(): UsageDao
    abstract fun dataPlanDao(): DataPlanDao
    abstract fun planAlertDao(): PlanAlertDao
    abstract fun firewallRuleDao(): FirewallRuleDao
    abstract fun networkEventDao(): NetworkEventDao
    abstract fun speedTestDao(): SpeedTestDao
    abstract fun appSettingDao(): AppSettingDao

    companion object {
        private const val DB_NAME = "mtvox_local.db"

        // Explicit migration registry ensuring historical usage data is never wiped on upgrades
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Reserved for future schema extensions without destructive fallback
            }
        }

        @Volatile
        private var instance: MtvoxDatabase? = null

        fun getInstance(context: Context): MtvoxDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MtvoxDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
