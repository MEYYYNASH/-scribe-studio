package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [SessionEntity::class, SegmentEntity::class],
    version = 1,
    exportSchema = false
)
abstract class ScribeDatabase : RoomDatabase() {
    abstract fun scribeDao(): ScribeDao

    companion object {
        @Volatile
        private var INSTANCE: ScribeDatabase? = null

        fun getInstance(context: Context): ScribeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ScribeDatabase::class.java,
                    "scribe_studio.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
