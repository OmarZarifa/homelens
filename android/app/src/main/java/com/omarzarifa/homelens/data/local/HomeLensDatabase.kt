package com.omarzarifa.homelens.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [PendingUploadEntity::class, CategoryEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class HomeLensDatabase : RoomDatabase() {
    abstract fun pendingUploadDao(): PendingUploadDao
    abstract fun categoryDao(): CategoryDao

    companion object {
        @Volatile
        private var instance: HomeLensDatabase? = null

        fun getInstance(context: Context): HomeLensDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    HomeLensDatabase::class.java,
                    "homelens.db",
                ).build().also { instance = it }
            }
        }
    }
}
