package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [MonitorSnapshotEntity::class],
    version = 1,
    exportSchema = false,
)
@TypeConverters(DirectionConverter::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun monitorSnapshotDao(): MonitorSnapshotDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "red_counter_monitor.db",
            ).build()
    }
}
