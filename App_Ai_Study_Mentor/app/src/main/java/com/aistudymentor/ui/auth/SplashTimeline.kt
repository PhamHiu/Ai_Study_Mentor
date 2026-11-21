package com.aistudymentor.ui.auth

/**
 * Các mốc thời gian của splash động (prototype v4.3 — `AU_SPLASH`). Hàm thuần, test được trên JVM.
 * 0–1 s chạy từ từ tới 20% · 1–2,5 s tăng tốc dần tới 95% (3 nấc) · 2,5–3,3 s đi chậm tới 100%
 * · 2,9–3,3 s cửa mở · 3,3–3,9 s bò chạy vào cửa lớp · 3,9–4,5 s cửa đóng chậm · 4,7 s rời splash (nghỉ 1 nhịp sau khi cửa đóng).
 */
object SplashTimeline {

    enum class Phase { RUN, FAST, WALK, DOOR }

    const val FAST_MS = 1000L
    const val SPEED_2_MS = 1500L
    const val SPEED_3_MS = 2000L
    const val WALK_MS = 2500L
    /** Cánh cửa bắt đầu mở (mở hẳn lúc [DOOR_MS]). */
    const val DOOR_OPEN_MS = 2900L
    const val DOOR_MS = 3300L
    /** Bò đã vào hẳn cửa lớp — cửa bắt đầu đóng. */
    const val DOOR_END_MS = 3900L
    /** Cửa đã đóng hẳn — dừng hiệu ứng. */
    const val DOOR_CLOSED_MS = 4500L
    /** Rời splash (sang Đăng nhập / ProfileSetup / Home). */
    const val LEAVE_MS = 4700L

    fun phase(elapsedMs: Long): Phase = when {
        elapsedMs < FAST_MS -> Phase.RUN
        elapsedMs < WALK_MS -> Phase.FAST
        elapsedMs < DOOR_MS -> Phase.WALK
        else -> Phase.DOOR
    }

    /** Nấc tốc độ 1..3 (chỉ có ý nghĩa ở pha [Phase.FAST]). */
    fun speed(elapsedMs: Long): Int = when {
        elapsedMs < SPEED_2_MS -> 1
        elapsedMs < SPEED_3_MS -> 2
        else -> 3
    }
}
