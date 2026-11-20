package com.aistudymentor.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.aistudymentor.data.local.entity.AnswerReviewIntervalEntity
import com.aistudymentor.data.local.entity.MessageEntity

@Dao
interface AnswerReviewDao {
    /** UID bất biến; gửi lại cùng checkpoint không cộng hai lần. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(interval: AnswerReviewIntervalEntity): Long

    @Query("SELECT * FROM messages WHERE conversation_local_id = :conversationId AND sender = 'ai' AND created_at < :openedAt ORDER BY created_at, local_id")
    suspend fun savedAnswers(conversationId: Long, openedAt: Long): List<MessageEntity>

    /** Cắt phần giao với kỳ, không gán toàn khoảng cho ngày hoàn tất. */
    @Query("""SELECT local_id, uid, user_uid, message_uid,
        MAX(started_at, COALESCE(:fromMillis, started_at)) AS started_at,
        MIN(ended_at, COALESCE(:untilMillis, ended_at)) AS ended_at
        FROM answer_review_intervals
        WHERE user_uid = :owner AND (:fromMillis IS NULL OR ended_at > :fromMillis)
          AND (:untilMillis IS NULL OR started_at < :untilMillis)
        ORDER BY started_at, ended_at""")
    suspend fun intervals(owner: String, fromMillis: Long?, untilMillis: Long?): List<AnswerReviewIntervalEntity>
}
