package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MonitorSnapshotDao {

    @Query("SELECT * FROM monitor_snapshots ORDER BY timestampMs DESC LIMIT 200")
    fun observeRecentSnapshots(): Flow<List<MonitorSnapshotEntity>>

    @Query(
        "SELECT * FROM monitor_snapshots WHERE currentCount IS NOT NULL ORDER BY timestampMs ASC LIMIT 40"
    )
    fun observeChartSeries(): Flow<List<MonitorSnapshotEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSnapshot(snapshot: MonitorSnapshotEntity): Long

    @Query("DELETE FROM monitor_snapshots")
    suspend fun clearAll()
}
