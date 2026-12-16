package com.smartscanning.efi.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DiagnosticDao {

    @Query("SELECT * FROM diagnostic_sessions ORDER BY createdAtMs DESC")
    fun observeAllSessions(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM diagnostic_sessions ORDER BY createdAtMs DESC")
    suspend fun getAllSessionsOnce(): List<SessionEntity>

    @Query("SELECT * FROM diagnostic_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: Long): SessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(entity: SessionEntity): Long

    @Update
    suspend fun updateSession(entity: SessionEntity)

    @Query("DELETE FROM diagnostic_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: Long)
}
