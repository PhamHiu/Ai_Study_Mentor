package com.aistudymentor.sync

/**
 * Loại 1 lượt đồng bộ (truyền qua inputData của `SyncWorker`).
 * - [FULL]: lượt thường (11 Mục 2.5) — hỏi AI câu chờ ⇒ push ⇒ pull.
 * - [PUSH]: nút "Đồng bộ" ở màn Đồng bộ — chỉ tải lên các thay đổi trên máy.
 * - [RESTORE]: nút "Khôi phục" — tải lại toàn bộ từ server (như 11 Mục 3.7), giữ thay đổi chưa tải lên.
 */
enum class SyncMode { FULL, PUSH, RESTORE }
