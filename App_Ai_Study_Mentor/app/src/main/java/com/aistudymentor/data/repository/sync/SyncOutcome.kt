package com.aistudymentor.data.repository.sync

/** Kết quả 1 bước / 1 lượt đồng bộ — `SyncWorker` (A3b) đổi thành `Result` + hành động (11 Mục 2.5, 3.4). */
enum class SyncOutcome {
    /** Xong. */
    OK,
    /** Mất mạng / 429 / 5xx / còn mục RETRY ⇒ `Result.retry()` (backoff). */
    RETRY,
    /** 401 hết phiên ⇒ về đăng nhập, giữ Room + Outbox. */
    UNAUTHORIZED,
    /** 403 bị khóa ⇒ về đăng nhập, giữ Room + Outbox. */
    LOCKED
}
