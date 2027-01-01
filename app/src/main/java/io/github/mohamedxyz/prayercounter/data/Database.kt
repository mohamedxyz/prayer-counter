package io.github.mohamedxyz.prayercounter.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import io.github.mohamedxyz.prayercounter.domain.LogEntry
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.QadaEntry
import io.github.mohamedxyz.prayercounter.domain.Reason
import io.github.mohamedxyz.prayercounter.domain.Status
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "prayer_log", primaryKeys = ["day", "prayer"])
data class LogRow(
    val day: Long,
    val prayer: Prayer,
    val status: Status,
    val automatic: Boolean,
    val shortened: Boolean,
    @ColumnInfo(name = "logged_at") val loggedAt: Long,
) {
    fun toEntry() = LogEntry(day, prayer, status, automatic, shortened, loggedAt)
}

fun LogEntry.toRow() = LogRow(day, prayer, status, automatic, shortened, loggedAt)

@Entity(tableName = "qada_entry")
data class QadaRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val prayer: Prayer,
    val change: Int,
    val reason: Reason,
    @ColumnInfo(name = "source_day") val sourceDay: Long?,
    val shortened: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
) {
    fun toEntry() = QadaEntry(id, prayer, change, reason, sourceDay, shortened, createdAt)
}

fun QadaEntry.toRow() = QadaRow(id, prayer, change, reason, sourceDay, shortened, createdAt)

@Dao
interface PrayerDao {
    @Query("SELECT * FROM prayer_log")
    fun observeLog(): Flow<List<LogRow>>

    @Query("SELECT * FROM qada_entry ORDER BY id")
    fun observeQada(): Flow<List<QadaRow>>

    @Query("SELECT * FROM prayer_log")
    suspend fun allLog(): List<LogRow>

    @Query("SELECT * FROM prayer_log WHERE day >= :fromDay")
    suspend fun logSince(fromDay: Long): List<LogRow>

    @Query("SELECT * FROM prayer_log WHERE day = :day AND prayer = :prayer")
    suspend fun log(day: Long, prayer: Prayer): LogRow?

    @Query("SELECT * FROM qada_entry ORDER BY id")
    suspend fun allQada(): List<QadaRow>

    @Query("SELECT * FROM qada_entry WHERE reason = 'MISSED' AND source_day = :day AND prayer = :prayer")
    suspend fun missedEntries(day: Long, prayer: Prayer): List<QadaRow>

    @Query("SELECT COALESCE(SUM(change), 0) FROM qada_entry WHERE prayer = :prayer AND shortened = :shortened")
    suspend fun owed(prayer: Prayer, shortened: Boolean): Int

    @Upsert
    suspend fun putLog(row: LogRow)

    @Query("DELETE FROM prayer_log WHERE day = :day AND prayer = :prayer")
    suspend fun deleteLog(day: Long, prayer: Prayer)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addQada(row: QadaRow): Long

    @Query("DELETE FROM qada_entry WHERE id IN (:ids)")
    suspend fun deleteQada(ids: List<Long>)

    @Query("DELETE FROM prayer_log")
    suspend fun clearLog()

    @Query("DELETE FROM qada_entry")
    suspend fun clearQada()
}

@Database(entities = [LogRow::class, QadaRow::class], version = 1)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): PrayerDao

    companion object {
        fun open(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "prayers.db").build()
    }
}
