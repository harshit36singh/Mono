package com.mono.launcher.data

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [AppEntry::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)], // adds isClone
)
abstract class MonoDatabase : RoomDatabase() {
    abstract fun appDao(): AppDao
}
