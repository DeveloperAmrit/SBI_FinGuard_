package com.example.finguard.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.finguard.data.local.dao.MessageDao
import com.example.finguard.data.local.dao.SenderReputationDao
import com.example.finguard.data.local.entity.SenderReputation
import com.example.finguard.data.local.entity.SuspiciousMessage
import com.example.finguard.data.local.AuthDao
import com.example.finguard.data.local.AuthEntity

@Database(entities = [AuthEntity::class, SuspiciousMessage::class, SenderReputation::class], version = 4, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun authDao(): AuthDao
    abstract fun messageDao(): MessageDao
    abstract fun senderReputationDao(): SenderReputationDao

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
