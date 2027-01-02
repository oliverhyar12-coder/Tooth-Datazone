package com.datazone.tooth.data.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

// Device-specific receipts stay in SQLCipher and do not travel with a portable backup.
// No provider URI, original filename, credentials or patient identifiers are retained.
@Entity(tableName = "backup_events", indices = [Index("digest")])
data class BackupEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val operation: String,
    val digest: String,
    val recordedAt: Long = System.currentTimeMillis(),
)

@Dao
interface BackupDao {
    @Query("SELECT MAX(recordedAt) FROM backup_events WHERE operation IN ('CREATED','ROTATED','COPIED','PRE_UPDATE')")
    fun lastCreated(): Flow<Long?>

    @Insert suspend fun record(event: BackupEvent)
    @Query("SELECT * FROM backup_events ORDER BY id DESC LIMIT :limit")
    fun history(limit: Int): Flow<List<BackupEvent>>
}
