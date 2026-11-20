package com.aistudymentor.data.local.dao

import androidx.room.*
import com.aistudymentor.data.local.entity.ProgressInsightEntity

@Dao
interface ProgressInsightDao {
    @Query("SELECT * FROM progress_insight_cache WHERE user_uid = :owner AND period = :period LIMIT 1")
    suspend fun get(owner: String, period: String): ProgressInsightEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(report: ProgressInsightEntity)
}
