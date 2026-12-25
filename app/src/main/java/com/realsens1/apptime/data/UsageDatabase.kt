package com.realsens1.apptime.data
import android.content.Context
import androidx.room.*
@Entity(tableName = "daily_usage", primaryKeys = ["dayStart", "packageName"])
data class DailyUsage(val dayStart: Long, val packageName: String, val usageMillis: Long)
@Dao
interface UsageDao {
    @Query("SELECT * FROM daily_usage WHERE dayStart = :day ORDER BY usageMillis DESC") suspend fun forDay(day: Long): List<DailyUsage>
    @Query("SELECT * FROM daily_usage WHERE dayStart >= :start AND dayStart < :end ORDER BY usageMillis DESC") suspend fun between(start: Long, end: Long): List<DailyUsage>
    @Query("SELECT * FROM daily_usage ORDER BY dayStart DESC") suspend fun all(): List<DailyUsage>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(rows: List<DailyUsage>)
    @Query("DELETE FROM daily_usage WHERE dayStart = :day") suspend fun deleteDay(day: Long)
    @Transaction suspend fun replaceDay(day: Long, rows: List<DailyUsage>) {
        deleteDay(day)
        insertAll(rows)
    }
    @Query("SELECT COUNT(*) FROM daily_usage") suspend fun count(): Int
}
@Database(entities = [DailyUsage::class], version = 1, exportSchema = false)
abstract class UsageDatabase : RoomDatabase() {
    abstract fun usageDao(): UsageDao
    companion object {
        @Volatile private var INSTANCE: UsageDatabase? = null
        fun get(context: Context): UsageDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context.applicationContext, UsageDatabase::class.java, "apptime.db").build().also { INSTANCE = it }
        }
    }
}
