package com.example.finguard.data.local.dao

import androidx.room.*
import com.example.finguard.data.local.entities.SafeBrowsingCacheEntity
import com.example.finguard.data.local.entities.UrlEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface UrlDao {

    // ── UrlEntity ────────────────────────────────────────────────────

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUrls(urls: List<UrlEntity>)

    @Update
    suspend fun updateUrl(url: UrlEntity)

    /** Returns all PENDING URLs in batches so the worker can process them. */
    @Query("SELECT * FROM extracted_urls WHERE scanStatus = 'PENDING' LIMIT 10")
    suspend fun getPendingUrlsBatch(): List<UrlEntity>

    /** Returns all URLs linked to a given message. */
    @Query("SELECT * FROM extracted_urls WHERE messageId = :messageId")
    suspend fun getUrlsForMessage(messageId: String): List<UrlEntity>

    /** Returns the first (primary) URL entity for a message, if any. */
    @Query("SELECT * FROM extracted_urls WHERE messageId = :messageId LIMIT 1")
    suspend fun getFirstUrlForMessage(messageId: String): UrlEntity?

    // ── SafeBrowsingCacheEntity ──────────────────────────────────────

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSafeBrowsingCache(cache: SafeBrowsingCacheEntity)

    @Query("SELECT * FROM safe_browsing_cache WHERE url = :url LIMIT 1")
    suspend fun getSafeBrowsingCache(url: String): SafeBrowsingCacheEntity?
}
