package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.example.model.ChangeDirection

@Entity(tableName = "monitor_snapshots")
data class MonitorSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestampMs: Long,
    val previousCount: Int?,
    val currentCount: Int?,
    val delta: Int,
    val direction: ChangeDirection,
    val rawCounterText: String,
    val extractionSource: String,
    val errorMessage: String? = null,
)

class DirectionConverter {
    @TypeConverter
    fun fromDirection(direction: ChangeDirection): String = direction.name

    @TypeConverter
    fun toDirection(value: String): ChangeDirection =
        runCatching { ChangeDirection.valueOf(value) }.getOrDefault(ChangeDirection.UNCHANGED)
}
