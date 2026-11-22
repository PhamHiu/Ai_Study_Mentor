package com.aistudymentor.data.local.dao

import com.aistudymentor.utils.AppConstants.SyncEntity
import org.junit.Assert.assertEquals
import org.junit.Test

/** A2-M1 — chuỗi `CASE` sắp lô Outbox trong `@Query` phải khớp đúng `SyncEntity.ORDER` (cha trước con). */
class SyncOrderSqlTest {
    @Test fun caseSql_KhopSyncEntityOrder() {
        val pairs = Regex("""WHEN '(\w+)' THEN (\d+)""").findAll(OutboxDao.ORDER_BY_ENTITY)
            .map { it.groupValues[1] to it.groupValues[2].toInt() }.toList()

        assertEquals(SyncEntity.ORDER.mapIndexed { i, e -> e to i }, pairs)
    }
}
