package com.aistudymentor.data

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A0-M4 — chặn tái phạm D2 (11, Mục 3.2): mọi chỗ SỬA bản ghi đồng bộ phải tính version bằng
 * `outboxDao.nextVersion(...)`, không tự `+1`. Ngoại lệ DUY NHẤT: dấu xóa D5 (11, Mục 3.7) — dòng phải ghi chú `D5`.
 *
 * Quét mã nguồn `src/main/.../data/` (Repository, Dao). Thêm chỗ sửa mới mà tự `+1` ⇒ test đỏ, chỉ rõ file:dòng.
 */
class SyncVersionGuardTest {

    private val dataDir = File("src/main/java/com/aistudymentor/data")

    /** Cách tự tăng version đã từng có trong app. */
    private val forbidden = listOf(
        Regex("""rowVersion\s*\+\s*1\b"""),
        Regex("""row_version\s*=\s*row_version\s*\+\s*1"""),
        Regex("""addExact\([^)]*rowVersion\s*,\s*1\s*\)"""),
    )

    @Test fun khongTuTangVersion_NgoaiDauXoaD5() {
        assertTrue("Không tìm thấy thư mục ${dataDir.absolutePath} (chạy test từ module app)", dataDir.isDirectory)

        val violations = dataDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { i, line ->
                    val code = line.substringBefore("//").let { if (line.trimStart().startsWith("*")) "" else it }
                    val hit = forbidden.any { it.containsMatchIn(code) }
                    if (hit && !line.contains("D5")) "${file.relativeTo(dataDir)}:${i + 1}: ${line.trim()}" else null
                }
            }
            .toList()

        assertTrue(
            "Tự tăng version thay vì outboxDao.nextVersion (D2). Dấu xóa D5 thì ghi chú `// D5` trên dòng:\n" +
                violations.joinToString("\n"),
            violations.isEmpty()
        )
    }
}
