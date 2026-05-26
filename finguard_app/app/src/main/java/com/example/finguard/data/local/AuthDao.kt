package com.example.finguard.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface AuthDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuth(auth: AuthEntity)

    @Query("SELECT * FROM auth_data LIMIT 1")
    suspend fun getAuth(): AuthEntity?

    @Query("DELETE FROM auth_data")
    suspend fun clearAuth()
}

