package com.dotroo.delete.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "decision")
data class DecisionEntity(
    @PrimaryKey val mediaKey: Long,
    val kind: Int,
    val decidedAt: Long,
    val sessionId: Long,
    val size: Long,
)

@Entity(tableName = "session")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val queueId: String,
    val queueTitle: String,
    val startedAt: Long,
    val endedAt: Long = 0,
    val keeps: Int = 0,
    val deletes: Int = 0,
    val maybes: Int = 0,
    val bytesStaged: Long = 0,
)

@Entity(tableName = "trash_entry")
data class TrashEntryEntity(
    @PrimaryKey val mediaKey: Long,
    val batchId: Long,
    val trashedAt: Long,
    val bytes: Long,
    val status: Int,
    val name: String,
    val dateMillis: Long,
    /** When the entry left the trash (restored or freed); 0 while still in trash. */
    val resolvedAt: Long = 0,
)

@Entity(tableName = "media_hash")
data class MediaHashEntity(
    @PrimaryKey val mediaKey: Long,
    val dhash: Long,
    val sharpness: Float,
)

@Dao
interface DecisionDao {
    @Query("SELECT * FROM decision")
    fun observeAll(): Flow<List<DecisionEntity>>

    @Query("SELECT * FROM decision")
    suspend fun getAll(): List<DecisionEntity>

    @Query("SELECT * FROM decision WHERE mediaKey = :key")
    suspend fun get(key: Long): DecisionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DecisionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(rows: List<DecisionEntity>)

    @Query("DELETE FROM decision WHERE mediaKey = :key")
    suspend fun delete(key: Long)

    @Query("DELETE FROM decision WHERE mediaKey IN (:keys)")
    suspend fun deleteMany(keys: List<Long>)

    @Query("DELETE FROM decision")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM decision WHERE kind = 1")
    fun observeStagedCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(size), 0) FROM decision WHERE kind = 1")
    fun observeStagedBytes(): Flow<Long>
}

@Dao
interface SessionDao {
    @Insert
    suspend fun insert(session: SessionEntity): Long

    @Update
    suspend fun update(session: SessionEntity)

    @Query("SELECT * FROM session ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM session WHERE id = :id")
    suspend fun get(id: Long): SessionEntity?

    @Query("DELETE FROM session")
    suspend fun clear()
}

@Dao
interface TrashDao {
    @Query("SELECT * FROM trash_entry ORDER BY trashedAt DESC")
    fun observeAll(): Flow<List<TrashEntryEntity>>

    @Query("SELECT * FROM trash_entry")
    suspend fun getAll(): List<TrashEntryEntity>

    @Query("SELECT * FROM trash_entry WHERE status = 0")
    suspend fun getInTrash(): List<TrashEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<TrashEntryEntity>)

    @Query("DELETE FROM trash_entry WHERE mediaKey IN (:keys)")
    suspend fun deleteMany(keys: List<Long>)

    @Query("DELETE FROM trash_entry")
    suspend fun clear()
}

@Dao
interface HashDao {
    @Query("SELECT * FROM media_hash")
    suspend fun getAll(): List<MediaHashEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rows: List<MediaHashEntity>)

    @Query("DELETE FROM media_hash")
    suspend fun clear()
}

@Database(
    entities = [DecisionEntity::class, SessionEntity::class, TrashEntryEntity::class, MediaHashEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun decisions(): DecisionDao
    abstract fun sessions(): SessionDao
    abstract fun trash(): TrashDao
    abstract fun hashes(): HashDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "dotroo.db").build()
    }
}
