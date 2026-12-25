package com.realsens1.apptime.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "daily_usage", primaryKeys = ["dayStart", "packageName"])
data class DailyUsage(val dayStart: Long, val packageName: String, val usageMillis: Long)

@Entity(
    tableName = "hourly_usage",
    primaryKeys = ["hourStart", "packageName"],
    indices = [Index("hourStart")]
)
data class HourlyUsage(
    val hourStart: Long,
    val packageName: String,
    val usageMillis: Long,
    val openCount: Int
)

@Dao
interface UsageDao {
    @Query("SELECT * FROM daily_usage WHERE dayStart = :day ORDER BY usageMillis DESC")
    suspend fun forDay(day: Long): List<DailyUsage>

    @Query("SELECT * FROM daily_usage WHERE dayStart >= :start AND dayStart < :end ORDER BY usageMillis DESC")
    suspend fun between(start: Long, end: Long): List<DailyUsage>

    @Query("SELECT * FROM daily_usage ORDER BY dayStart DESC")
    suspend fun all(): List<DailyUsage>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<DailyUsage>)

    @Query("SELECT * FROM hourly_usage WHERE hourStart >= :start AND hourStart < :end ORDER BY hourStart ASC, usageMillis DESC")
    suspend fun hourlyBetween(start: Long, end: Long): List<HourlyUsage>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHourly(rows: List<HourlyUsage>)

    @Query("DELETE FROM hourly_usage WHERE hourStart < :cutoff")
    suspend fun pruneHourlyBefore(cutoff: Long)

    @Query("SELECT COUNT(*) FROM daily_usage")
    suspend fun count(): Int
}

@Database(entities = [DailyUsage::class, HourlyUsage::class], version = 2, exportSchema = false)
abstract class UsageDatabase : RoomDatabase() {
    abstract fun usageDao(): UsageDao

    companion object {
        @Volatile private var INSTANCE: UsageDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS hourly_usage (
                        hourStart INTEGER NOT NULL,
                        packageName TEXT NOT NULL,
                        usageMillis INTEGER NOT NULL,
                        openCount INTEGER NOT NULL,
                        PRIMARY KEY(hourStart, packageName)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_hourly_usage_hourStart ON hourly_usage(hourStart)")
            }
        }

        fun get(context: Context): UsageDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                UsageDatabase::class.java,
                "apptime.db"
            ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
        }
    }
}
