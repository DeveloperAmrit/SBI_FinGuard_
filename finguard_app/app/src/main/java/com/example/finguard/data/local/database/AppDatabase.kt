package com.example.finguard.data.local.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.finguard.data.local.dao.CommunicationDao
import com.example.finguard.data.local.dao.PatternDao
import com.example.finguard.data.local.dao.PipelineLogDao
import com.example.finguard.data.local.dao.UheLogDao
import com.example.finguard.data.local.dao.UrlDao
import com.example.finguard.data.local.entities.CommunicationEntity
import com.example.finguard.data.local.entities.PatternEntity
import com.example.finguard.data.local.entities.PipelineLogEntity
import com.example.finguard.data.local.entities.SafeBrowsingCacheEntity
import com.example.finguard.data.local.entities.SenderProfileEntity
import com.example.finguard.data.local.entities.UheLogEntity
import com.example.finguard.data.local.entities.UrlEntity

@Database(
    entities = [
        CommunicationEntity::class,
        UrlEntity::class,
        SafeBrowsingCacheEntity::class,
        PipelineLogEntity::class,
        PatternEntity::class,
        SenderProfileEntity::class,
        UheLogEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun communicationDao(): CommunicationDao
    abstract fun urlDao(): UrlDao
    abstract fun pipelineLogDao(): PipelineLogDao
    abstract fun patternDao(): PatternDao
    abstract fun uheLogDao(): UheLogDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "finguard_database"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
