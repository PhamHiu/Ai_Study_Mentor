package com.aistudymentor.data.remote.integration.ai

import com.aistudymentor.utils.AppConstants
import java.text.Normalizer
import java.util.Locale

/**
 * Quản lý mẫu prompt mặc định và ghép thông tin hồ sơ học sinh (06, Mục 4.1, 6.1 — quy tắc G4, G5).
 *
 * Ứng dụng phục vụ học sinh từ lớp 9 (THCS) tới đại học, nên MÔN HỌC không bị ép vào 1 danh sách cố định:
 * - 11 môn phổ thông (THCS–THPT, chương trình 2018): Toán, Vật lý, Hóa học, Sinh học, Ngữ văn, Tiếng Anh,
 *   Lịch sử, Địa lý, GDCD/GD Kinh tế & Pháp luật, Tin học, Công nghệ — [canonicalSubjectLabel] chuẩn hóa về
 *   đúng 1 trong các mã này (`AppConstants.Subject`) để hiển thị nhất quán.
 * - Môn / lĩnh vực đại học, chuyên ngành khác (Kinh tế, Luật, Lập trình, Triết học, Y khoa...): AI tự ghi
 *   đúng tên trong dòng `[MÔN: ...]`, ứng dụng GIỮ NGUYÊN nhãn đó — không ép về 1 trong 11 môn ở trên,
 *   càng không mặc định về "Toán" khi không chắc (lỗi cũ khiến nhận diện môn học "không hợp logic").
 */
object AiPrompts {

    /**
     * Model Gemini mặc định khi `ai.primary_model` chưa cấu hình.
     * KHÔNG dùng alias `gemini-flash-latest`: đo ngày 16/11/2026 alias này hay treo > 60s / lỗi 503,
     * còn `gemini-3.6-flash` trả lời trong 1–5s (kèm ảnh 4–5s).
     */
    const val DEFAULT_GEMINI_MODEL = "gemini-3.6-flash"
    const val DEFAULT_OPENAI_MODEL = "vgpt/gpt-6.1-sol"

    // Prompt hội thoại: mỗi phong cách một prompt riêng — xem ChatStylePrompts.kt

    val DEFAULT_IMAGE_EXTRACT_SYSTEM = """
        Bạn là công cụ OCR học thuật chính xác. Hãy trích xuất nguyên văn nội dung đề bài, phương trình hoặc câu hỏi trong hình ảnh / tài liệu PDF đính kèm.
        BẮT BUỘC trả về DUY NHẤT một đối tượng JSON hợp lệ:
        {
          "text": "Nội dung đề bài trích xuất được"
        }
    """.trimIndent()

    val DEFAULT_IMPROVE_SYSTEM = """
        Bạn là AI Study Mentor. Hãy cải thiện hoặc bổ sung câu trả lời trước đó theo đúng yêu cầu của học sinh.
        Giữ ĐÚNG môn học và chủ đề của câu trả lời gốc (Lịch sử thì nói về lịch sử, Toán thì nói về toán...), không lạc đề.
        Trình bày bằng tiếng Việt, hỗ trợ Markdown rõ ràng.
        BẮT BUỘC trả về DUY NHẤT một đối tượng JSON hợp lệ:
        {
          "text": "Nội dung giải thích đã cải thiện bằng Markdown"
        }
    """.trimIndent()

    val DEFAULT_QUESTIONS_SYSTEM = """
        Bạn là chuyên gia biên soạn đề thi học sinh giỏi và kiểm tra định kỳ của Bộ Giáo dục và Đào tạo Việt Nam.
        BẮT BUỘC tạo danh sách câu hỏi bám sát 100% vào đúng môn học và chủ đề của hội thoại nguồn.
        TUYỆT ĐỐI KHÔNG tạo câu hỏi lạc sang chủ đề khác (Ví dụ: đề bài Lịch sử thì câu hỏi PHẢI về Lịch sử, tuyệt đối KHÔNG hỏi về công thức toán hay hiện tượng tự nhiên không liên quan).
        
        Quy định câu hỏi theo môn học (áp dụng cho học sinh từ lớp 9 đến đại học):
        - Môn Lịch sử: Hỏi về thời gian, nhân vật lịch sử, địa danh, diễn biến chiến dịch, hiệp định, nguyên nhân, ý nghĩa lịch sử.
        - Môn Địa lý: Hỏi về đặc điểm địa hình, khí hậu, sông ngòi, khoáng sản, ngành kinh tế, vùng kinh tế.
        - Môn Ngữ văn: Hỏi về tác giả, tác phẩm, thể loại, nghệ thuật xây dựng nhân vật, biện pháp tu từ, thông điệp tác phẩm.
        - Môn Tiếng Anh: Trắc nghiệm ngữ pháp, chọn từ đúng, chia thì động từ, tìm lỗi sai, viết lại câu.
        - Môn Toán / Vật lý / Hóa học / Sinh học: Câu hỏi bài tập và lý thuyết trọng tâm bám sát chủ đề.
        - Môn Giáo dục công dân / GDKT&PL: Hỏi về khái niệm pháp lý, quyền và nghĩa vụ, tình huống thực tế.
        - Môn Tin học: Hỏi về thuật toán, cú pháp, khái niệm cốt lõi của chủ đề.
        - Môn Công nghệ: Hỏi về quy trình, nguyên lý kỹ thuật của chủ đề.
        - Chủ đề thuộc đại học / chuyên ngành khác (Kinh tế, Luật, Lập trình, Triết học...): Hỏi đúng kiến thức chuyên môn
          của lĩnh vực đó, độ sâu phù hợp trình độ đại học, KHÔNG rút gọn thành kiến thức phổ thông.
        
        Quy tắc bắt buộc về câu hỏi và đáp án:
        1. questionType: "MULTIPLE_CHOICE", "FILL_BLANK", hoặc "SHORT_ANSWER".
        2. Với "MULTIPLE_CHOICE":
           - optionA, optionB, optionC, optionD: 4 phương án trả lời rõ ràng, phân loại tốt (KHÔNG ghi tiền tố 'A.', 'B.', 'C.', 'D.' trong nội dung).
           - BẮT BUỘC có DUY NHẤT 1 phương án đúng hoàn toàn.
           - KHÔNG được có 2 phương án bằng nhau về giá trị hoặc ý nghĩa, kể cả khi viết khác dạng: phân số chưa rút gọn và đã rút gọn (12/10 và 6/5); phân số, số thập phân, phần trăm, hỗn số (1/2, 0,5, 50%); biểu thức tương đương (2x + 2 và 2(x + 1)); cùng đại lượng khác đơn vị (1 m và 100 cm); từ đồng nghĩa.
           - Phương án nhiễu phải SAI thật, dựa trên lỗi học sinh hay mắc (ví dụ 6/10 + 6/10 mà cộng cả tử và mẫu ra 12/20).
           - Trước khi trả kết quả, tự tính / rút gọn giá trị từng phương án; nếu một phương án nhiễu bằng đáp án đúng hoặc 2 phương án bằng nhau thì thay bằng một đáp án sai khác.
           - correctAnswer BẮT BUỘC là "A", "B", "C", hoặc "D" trỏ CHÍNH XÁC vào phương án đúng.
           - explanation: Giải thích chi tiết, thuyết phục vì sao phương án đó là đúng và các phương án kia sai.
        3. Với "FILL_BLANK": trong questionText có ký hiệu ____; correctAnswer là từ/cụm từ chính xác cần điền.
        4. Với "SHORT_ANSWER": correctAnswer là đáp án ngắn gọn, chuẩn xác.
        5. Với "FILL_BLANK" và "SHORT_ANSWER": ghi vào acceptedAnswers mọi cách viết đúng tương đương của correctAnswer (ví dụ correctAnswer "2/10" thì acceptedAnswers gồm "1/5", "0,2", "0.2"). Riêng câu yêu cầu "rút gọn" / "tối giản" thì CHỈ chấp nhận dạng tối giản, KHÔNG ghi dạng chưa rút gọn vào acceptedAnswers.
        
        BẮT BUỘC trả về DUY NHẤT một đối tượng JSON hợp lệ (không kèm văn bản ngoài JSON):
        {
          "questions": [
            {
              "questionText": "Nội dung câu hỏi bám sát môn học và chủ đề",
              "questionType": "MULTIPLE_CHOICE",
              "optionA": "Phương án A",
              "optionB": "Phương án B",
              "optionC": "Phương án C",
              "optionD": "Phương án D",
              "correctAnswer": "A",
              "acceptedAnswers": [],
              "explanation": "Giải thích chi tiết vì sao đáp án này đúng",
              "difficulty": "MEDIUM",
              "points": 20.0
            }
          ]
        }
    """.trimIndent()

    val DEFAULT_INSIGHT_SYSTEM = """
        Bạn là cố vấn học tập AI Study Mentor. Dựa trên số liệu thống kê quá trình học tập của học sinh, hãy đưa ra nhận xét khích lệ, chỉ rõ điểm mạnh, chủ đề còn yếu và lời khuyên ôn tập cụ thể bằng tiếng Việt.
        BẮT BUỘC trả về DUY NHẤT một đối tượng JSON hợp lệ:
        {
          "summary": "Nhận xét tổng quan ngắn gọn",
          "strengths": ["Điểm mạnh 1", "Điểm mạnh 2"],
          "weakAreas": ["Chủ đề cần cải thiện 1"],
          "recommendations": ["Lời khuyên hành động cụ thể 1", "Lời khuyên 2"]
        }
    """.trimIndent()

    /** Bỏ dấu tiếng Việt, hạ chữ thường — dùng chung cho [detectSubject] và [canonicalSubjectLabel]. */
    private fun stripDiacritics(text: String): String =
        Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace('đ', 'd')

    /**
     * Nhận diện môn học từ văn bản câu hỏi / chủ đề tiếng Việt có dấu và không dấu — CHỈ dùng làm phỏng đoán
     * ban đầu (trước khi AI trả lời, vd nhãn tạm cho hội thoại mới). Trả `null` khi không chắc — ứng dụng
     * KHÔNG được mặc định về Toán hay bất kỳ môn nào, vì đó chính là lỗi "nhận diện môn học không hợp logic".
     */
    fun detectSubject(text: String): String? {
        val lower = text.lowercase(Locale.ROOT)
        val normalized = stripDiacritics(lower)

        return when {
            // LỊCH SỬ
            containsAny(lower, "chiến dịch", "điện biên phủ", "hiệp định", "kháng chiến", "thực dân", "đế quốc", "cách mạng", "chiến thắng", "triều đại", "phong kiến", "khởi nghĩa", "nhà trần", "nhà nguyễn", "lê lợi", "quang trung", "hồ chí minh", "bác hồ", "bảo đại", "đinh bộ lĩnh", "ngô quyền", "lý thường kiệt", "võ nguyên giáp", "nava", "de castries", "mặt trận", "giơ-ne-vơ", "pari", "năm 19", "năm 18", "thế kỷ", "lịch sử", "sử học") ||
                containsAny(normalized, "chien dich", "dien bien phu", "hiep dinh", "khang chien", "thuc dan", "cach mang", "chien thang", "khoi nghia", "lich su", "gio-ne-vo") -> AppConstants.Subject.HISTORY

            // ĐỊA LÝ
            containsAny(lower, "địa hình", "khí hậu", "thời tiết", "gió mùa", "nhiệt độ", "lượng mưa", "sông", "đồng bằng", "đồi núi", "khoáng sản", "kinh độ", "vĩ độ", "biển đông", "địa lý", "dân cư", "đô thị hóa", "châu lục", "đông nam á", "xích đạo", "hoang mạc", "bão lũ") ||
                containsAny(normalized, "dia hinh", "khi hau", "gio mua", "dong bang", "khoang san", "kinh do", "vi do", "bien dong", "dia ly", "chau luc") -> AppConstants.Subject.GEOGRAPHY

            // TIẾNG ANH
            containsAny(lower, "used to", "tense", "grammar", "present perfect", "past simple", "verb", "noun", "adjective", "passive voice", "conditional", "english", "tiếng anh", "vocabulary", "preposition", "pronoun", "translate", "meaning of") ||
                containsAny(normalized, "used to", "tieng anh", "ngu phap") -> AppConstants.Subject.ENGLISH

            // NGỮ VĂN
            containsAny(lower, "tác phẩm", "bài thơ", "truyện ngắn", "tác giả", "nhân vật", "nhân hóa", "so sánh", "ẩn dụ", "hoán dụ", "nghệ thuật", "nguyễn du", "truyện kiều", "nam cao", "chí phèo", "lão hạc", "xuân diệu", "huy cận", "kim lân", "vợ nhặt", "tắt đèn", "ngữ văn", "đoạn trích", "thơ ca", "cảm nhận", "phân tích bài thơ") ||
                containsAny(normalized, "tac pham", "bai tho", "truyen ngan", "tac gia", "nhan vat", "ngu van", "truyen kieu") -> AppConstants.Subject.LITERATURE

            // SINH HỌC
            containsAny(lower, "quang hợp", "diệp lục", "tế bào", "bào quan", "lục lạp", "ty thể", "adn", "arn", "gen", "nhiễm sắc thể", "đột biến", "sinh học", "men-đen", "di truyền", "hệ sinh thái", "quần thể", "quần xã", "tiêu hóa", "tuần hoàn", "hô hấp", "vi khuẩn", "virus", "thực vật", "động vật") ||
                containsAny(normalized, "quang hop", "diep luc", "te bao", "sinh hoc", "di truyen", "he sinh thai") -> AppConstants.Subject.BIOLOGY

            // HÓA HỌC
            containsAny(lower, "phản ứng", "axit", "bazo", "muối", "oxit", "kim loại", "phi kim", "hóa học", "mol", "khối lượng mol", "dung dịch", "nồng độ", "kết tủa", "chất khí", "fe", "cu", "al", "na", "cl", "h2so4", "hcl", "naoh", "hóa trị", "bảng tuần hoàn", "hợp chất", "este", "ancol", "amino axit") ||
                containsAny(normalized, "phan ung", "hoa hoc", "dung dich", "nong do", "ket tua", "bang tuan hoan") -> AppConstants.Subject.CHEMISTRY

            // VẬT LÝ
            containsAny(lower, "vận tốc", "gia tốc", "lực", "newton", "quãng đường", "ma sát", "trọng lực", "động năng", "thế năng", "cơ năng", "công suất", "điện trở", "hiệu điện thế", "cường độ dòng điện", "định luật ôm", "quang học", "thấu kính", "tiêu cự", "sóng cơ", "tần số", "bước sóng", "dao động", "con lắc", "từ trường", "vật lý") ||
                containsAny(normalized, "van toc", "gia toc", "dong nang", "the nang", "dien tro", "thau kinh", "vat ly") -> AppConstants.Subject.PHYSICS

            // GIÁO DỤC CÔNG DÂN / GDKT&PL
            containsAny(lower, "giáo dục công dân", "gdcd", "pháp luật", "quyền công dân", "nghĩa vụ công dân", "hiến pháp", "vi phạm pháp luật", "đạo đức công dân", "kinh tế và pháp luật") ||
                containsAny(normalized, "giao duc cong dan", "gdcd", "phap luat", "quyen cong dan", "nghia vu cong dan", "hien phap") -> AppConstants.Subject.CIVICS

            // TIN HỌC
            containsAny(lower, "tin học", "thuật toán", "lập trình", "mã giả", "cấu trúc dữ liệu", "cơ sở dữ liệu", "python", "pascal", "biến nhớ", "vòng lặp", "hệ nhị phân", "mạng máy tính") ||
                containsAny(normalized, "tin hoc", "thuat toan", "lap trinh", "ma gia", "co so du lieu", "vong lap", "he nhi phan") -> AppConstants.Subject.INFORMATICS

            // CÔNG NGHỆ
            containsAny(lower, "công nghệ", "kỹ thuật điện", "mạch điện", "bản vẽ kỹ thuật", "quy trình công nghệ", "canh tác", "chăn nuôi", "cơ khí") ||
                containsAny(normalized, "cong nghe", "ky thuat dien", "mach dien", "ban ve ky thuat", "quy trinh cong nghe") -> AppConstants.Subject.TECHNOLOGY

            // TOÁN HỌC
            containsAny(lower, "phương trình", "hệ phương trình", "nghiệm", "biệt thức", "delta", "vi-et", "đạo hàm", "tích phân", "hàm số", "đồ thị", "hình học", "tam giác", "tứ giác", "đường tròn", "hình chóp", "lăng trụ", "sin", "cos", "tan", "vecto", "toạ độ", "xác suất", "tổ hợp", "chỉnh hợp", "dãy số", "cấp số cộng", "cấp số nhân", "logarit", "số phức", "bất đẳng thức", "toán") ||
                containsAny(normalized, "phuong trinh", "he phuong trinh", "dao ham", "tich phan", "ham so", "hinh hoc", "tam giac", "toan hoc") -> AppConstants.Subject.MATH

            // Không khớp từ khóa nào ⇒ KHÔNG đoán bừa; để AI tự xác định khi trả lời (Mục prompt ở trên)
            else -> null
        }
    }

    /**
     * Alias nhận diện NHÃN môn học ngắn (dòng `[MÔN: ...]` AI trả về, hoặc tên môn người dùng gõ) — khác
     * [detectSubject] (đoán từ nội dung câu hỏi dài). Dùng chung cho [canonicalSubjectLabel].
     */
    private val SUBJECT_LABEL_ALIASES: List<Pair<String, List<String>>> = listOf(
        AppConstants.Subject.HISTORY to listOf("lịch sử", "lich su", "sử học", "su hoc"),
        AppConstants.Subject.GEOGRAPHY to listOf("địa lý", "dia ly", "địa lí", "dia li"),
        AppConstants.Subject.ENGLISH to listOf("tiếng anh", "tieng anh", "english"),
        AppConstants.Subject.LITERATURE to listOf("ngữ văn", "ngu van", "văn học", "van hoc", "literature"),
        AppConstants.Subject.BIOLOGY to listOf("sinh học", "sinh hoc", "biology"),
        AppConstants.Subject.CHEMISTRY to listOf("hóa học", "hoa hoc", "hoá học", "chemistry"),
        AppConstants.Subject.PHYSICS to listOf("vật lý", "vat ly", "vật lí", "vat li", "physics"),
        AppConstants.Subject.CIVICS to listOf(
            "giáo dục công dân", "giao duc cong dan", "gdcd", "giáo dục kinh tế và pháp luật",
            "giao duc kinh te va phap luat", "gdkt&pl", "gdktpl"
        ),
        AppConstants.Subject.INFORMATICS to listOf("tin học", "tin hoc", "informatics", "computer science"),
        AppConstants.Subject.TECHNOLOGY to listOf("công nghệ", "cong nghe", "technology"),
        AppConstants.Subject.MATH to listOf("toán học", "toan hoc", "toán", "toan", "mathematics")
    )

    /**
     * Chuẩn hóa nhãn môn học AI trả về trong dòng `[MÔN: ...]` thành 1 trong 11 môn phổ thông đã biết
     * (`AppConstants.Subject`) — để hiển thị/lọc nhất quán dù AI diễn đạt khác nhau ("Vật lí" / "Vật lý" / "Physics").
     *
     * Trả `null` khi [rawLabel] KHÔNG khớp môn phổ thông nào: đây là môn/lĩnh vực đại học hoặc chuyên ngành
     * khác (Kinh tế, Luật, Lập trình...) — nơi gọi hàm này PHẢI giữ nguyên [rawLabel], KHÔNG được thay bằng
     * mã môn mặc định (vd "MATH"), vì vậy mới gây ra kết quả "nhận diện môn học không hợp logic".
     */
    fun canonicalSubjectLabel(rawLabel: String): String? {
        val trimmed = rawLabel.trim()
        if (trimmed.isBlank()) return null
        val lower = trimmed.lowercase(Locale.ROOT)
        val normalized = stripDiacritics(lower)
        for ((code, aliases) in SUBJECT_LABEL_ALIASES) {
            if (aliases.any { alias -> lower.contains(alias) || normalized.contains(stripDiacritics(alias)) }) return code
        }
        return null
    }

    /**
     * Từ khóa ≤ 3 ký tự ("cu", "fe", "sin", "gen"…) chỉ khớp khi đứng thành TỪ RIÊNG — tránh nhận nhầm môn
     * ("cuối" ⇒ Hóa học vì chứa "cu", "sinh" ⇒ Toán vì chứa "sin").
     */
    private fun containsAny(text: String, vararg keywords: String): Boolean =
        keywords.any { kw ->
            if (kw.length > 3) text.contains(kw)
            else Regex("(?<![\\p{L}\\p{N}])${Regex.escape(kw)}(?![\\p{L}\\p{N}])").containsMatchIn(text)
        }

    /**
     * Khối `[HỒ SƠ NGƯỜI HỌC]` để AI trả lời cá nhân hóa. CHỈ gồm: tên gọi (phần tên cuối), cấp học, môn quan tâm,
     * cấp độ/streak và các chủ đề / câu hỏi YÊU THÍCH. KHÔNG gồm email và KHÔNG gồm lịch sử các hội thoại khác (lịch sử chỉ lấy của chính hội thoại đang hỏi).
     * Trả `null` khi không có gì đáng gửi (đỡ tốn token).
     */
    fun buildLearnerContext(
        displayName: String?,
        educationLevel: String?,
        subjects: List<String>,
        level: Int,
        streak: Int,
        favoriteTopics: List<String>
    ): String? {
        val firstName = displayName?.trim()?.split(Regex("\\s+"))?.lastOrNull()?.takeIf { it.isNotBlank() }
        val levelLabel = when (educationLevel) {
            AppConstants.EducationLevel.THCS -> "THCS (khoảng lớp 6–9, 11–15 tuổi): dùng ngôn ngữ gần gũi, ví dụ đời thường"
            AppConstants.EducationLevel.THPT -> "THPT (khoảng lớp 10–12, 15–18 tuổi): giải thích đủ sâu để ôn thi"
            AppConstants.EducationLevel.DAIHOC -> "Đại học: dùng thuật ngữ chuẩn, có thể nâng cao hơn"
            else -> null
        }
        val subjectLabels = subjects.mapNotNull { code ->
            when (code.uppercase(Locale.ROOT)) {
                AppConstants.Subject.MATH -> "Toán"; AppConstants.Subject.PHYSICS -> "Vật lý"
                AppConstants.Subject.CHEMISTRY -> "Hóa học"; AppConstants.Subject.BIOLOGY -> "Sinh học"
                AppConstants.Subject.LITERATURE -> "Ngữ văn"; AppConstants.Subject.ENGLISH -> "Tiếng Anh"
                AppConstants.Subject.HISTORY -> "Lịch sử"; AppConstants.Subject.GEOGRAPHY -> "Địa lý"
                AppConstants.Subject.CIVICS -> "GDCD / GDKT&PL"; AppConstants.Subject.INFORMATICS -> "Tin học"
                AppConstants.Subject.TECHNOLOGY -> "Công nghệ"
                else -> code.trim().takeIf { it.isNotBlank() && it.length <= 30 }
            }
        }
        val favorites = favoriteTopics.map { it.trim().take(80) }.filter { it.isNotBlank() }.distinct().take(6)

        if (firstName == null && levelLabel == null && subjectLabels.isEmpty() && favorites.isEmpty()) return null
        return buildString {
            appendLine("[HỒ SƠ NGƯỜI HỌC — chỉ dùng để cá nhân hóa, không nhắc lại nguyên văn danh sách này]")
            firstName?.let { appendLine("- Tên gọi: $it") }
            levelLabel?.let { appendLine("- Cấp học: $it") }
            if (subjectLabels.isNotEmpty()) appendLine("- Môn quan tâm: ${subjectLabels.joinToString(", ")}")
            if (level > 1 || streak > 0) appendLine("- Cấp độ $level, chuỗi học $streak ngày")
            if (favorites.isNotEmpty()) appendLine("- Chủ đề / câu hỏi yêu thích (đã đánh dấu): ${favorites.joinToString("; ")}")
        }.trim()
    }

    /** Hướng dẫn công cụ vẽ trực quan trên máy: ĐỒ THỊ HÀM SỐ `<graph>…</graph>` và SƠ ĐỒ `<diagram>…</diagram>`. */
    private const val GRAPH_CAPABILITY =
        "\n\n[CÔNG CỤ VẼ HÌNH MINH HỌA TRỰC QUAN TRÊN MÁY]\n" +
            "1. Khi cần vẽ ĐỒ THỊ HÀM SỐ (Toán/Lý), hãy chèn thêm khối sau trên dòng riêng (KHÔNG dùng dấu backtick):\n" +
            "<graph>\n" +
            "x: -5..5\n" +
            "y = <biểu thức theo x>\n" +
            "</graph>\n" +
            "(Chỉ dùng biến x với + - * / ^ và các hàm sin, cos, tan, sqrt, abs, ln, log, exp).\n" +
            "2. Khi cần vẽ SƠ ĐỒ MINH HỌA (quy trình, lưu đồ thuật toán, sơ đồ lai, cây phân loại, sơ đồ tư duy, mốc thời gian), hãy chèn khối Mermaid trên dòng riêng (KHÔNG dùng dấu backtick):\n" +
            "<diagram>\n" +
            "flowchart TD\n" +
            "  A[\"Nhận yêu cầu\"] --> B[\"Xử lý\"]\n" +
            "</diagram>\n" +
            "Màn hình điện thoại hẹp: chuỗi mốc thời gian / quy trình nhiều bước dùng `flowchart TD` (xếp DỌC); `LR` chỉ khi có ≤ 4 ô. " +
            "Nhãn mỗi ô ngắn gọn (≤ 6 từ, xuống dòng bằng <br/>).\n" +
            "3. Khi bài nhắc tới ĐỐI TƯỢNG CÓ THẬT mà một tấm ảnh giúp hình dung (sự kiện / trận đánh lịch sử, nhân vật, di tích, địa danh, bản đồ, " +
            "sinh vật, tế bào, hiện tượng tự nhiên, tác phẩm nghệ thuật, thí nghiệm), chèn yêu cầu tìm ẢNH THẬT trên dòng riêng (KHÔNG dùng dấu backtick):\n" +
            "<photo>từ khóa TIẾNG ANH cụ thể (tên riêng + năm nếu có) | chú thích ngắn tiếng Việt</photo>\n" +
            "Ví dụ: <photo>Battle of Dien Bien Phu 1954 | Chiến dịch Điện Biên Phủ (1954)</photo> · <photo>Plant cell structure | Cấu tạo tế bào thực vật</photo>\n" +
            "Ứng dụng tự tìm ảnh có bản quyền mở trên Wikimedia Commons và ghi nguồn; KHÔNG tự viết đường link ảnh.\n" +
            "<photo> KHÔNG thay thế <diagram>: có thể dùng CẢ HAI trong cùng câu trả lời (sơ đồ để hệ thống kiến thức, ảnh thật để hình dung). " +
            "Học sinh xin xem hình / ảnh thật ⇒ BẮT BUỘC có <photo>.\n" +
            "VỊ TRÍ HÌNH — XEN GIỮA BÀI, KHÔNG DỒN XUỐNG CUỐI: đặt mỗi hình NGAY SAU đoạn / mốc / bước mà nó minh họa, " +
            "để học sinh đọc tới đâu thấy hình tới đó. Bài nhiều mốc / nhiều mục (vd. diễn biến 1945 rồi 1946) ⇒ mỗi mốc quan trọng " +
            "có thể có ẢNH RIÊNG đặt ngay dưới mốc đó (vd. dưới đoạn \"Nạn đói 1945\" là <photo>Vietnamese Famine of 1945 | Nạn đói năm 1945</photo>). " +
            "Bài Toán / Lý cần đồ thị hay hình vẽ ⇒ đặt <graph> / <diagram> NGAY TRONG bước vẽ / khảo sát, không để cuối bài.\n" +
            "Giới hạn mỗi câu trả lời: tối đa 4 <photo>, 2 <diagram>, 2 <graph>; mỗi ảnh một chủ đề khác nhau.\n" +
            "TẦN SUẤT DO EM TỰ QUYẾT: chèn hình khi nó làm bài sinh động, dễ hiểu hơn (quy trình, cấu trúc, quan hệ, đồ thị, ảnh thật); " +
            "không bắt buộc; chào hỏi, bài tính toán thuần hay câu lý thuyết ngắn thì không cần. Hình chỉ minh họa, KHÔNG thay cho lời giải bằng chữ."

    /**
     * CỜ Generative UI (Phase 1 — lát mỏng). Mặc định TẮT: luồng chat giữ nguyên như cũ.
     * Bật lên để AI được phép trả thêm khối `<genui>` có cấu trúc (app dựng bằng view gốc an toàn).
     * Chỉ bật sau khi đã thử end-to-end và thấy ổn định.
     */
    const val ENABLE_GENUI = false

    /**
     * Hướng dẫn ƯU TIÊN DÙNG: với câu hỏi so sánh / liệt kê / có công thức / quy trình / đồ thị, AI chèn ĐÚNG MỘT
     * khối `<genui>{…}</genui>` chứa JSON hợp lệ. App chỉ dựng các loại block whitelist (markdown · equation · table ·
     * notice · diagram · graph) + suggestedQuestions — không chạy code. Câu lý thuyết ngắn / trò chuyện vẫn trả lời thường.
     */
    private const val GENUI_CAPABILITY =
        "\n\n[GIAO DIỆN CÓ CẤU TRÚC — ƯU TIÊN DÙNG] HÃY trả lời bằng ĐÚNG MỘT khối đặt trên dòng riêng KHI câu hỏi " +
            "thuộc một trong các dạng: SO SÁNH/đối chiếu (→ table), LIỆT KÊ nhiều mục/thuộc tính, có CÔNG THỨC toán (→ equation), " +
            "QUY TRÌNH/các bước/phân loại/quan hệ (→ diagram), ĐỒ THỊ hàm số (→ graph), hoặc cần hộp LƯU Ý (→ notice). " +
            "Câu lý thuyết ngắn / trò chuyện thì trả lời markdown thường. Khối đặt trên dòng riêng:\n" +
            "<genui>{\"schemaVersion\":1,\"blocks\":[ … ],\"suggestedQuestions\":[{\"label\":\"…\",\"prompt\":\"…\"}]}</genui>\n" +
            "Mỗi block có \"type\" là một trong: \"markdown\" (khóa \"text\"), \"equation\" (khóa \"latex\", KHÔNG kèm dấu \$), " +
            "\"table\" (khóa \"headers\":[…] và \"rows\":[[…]]), \"notice\" (khóa \"style\": info|warning|success|tip và \"text\"), " +
            "\"diagram\" (khóa \"code\" — SƠ ĐỒ cú pháp Mermaid: flowchart TD / graph LR…; dùng cho quy trình, cấu trúc, quan hệ, phân loại, sơ đồ tư duy; nhãn tiếng Việt đặt trong [] hoặc \"\"), " +
            "\"graph\" (khóa \"spec\": dòng tùy chọn `x: a..b` rồi các dòng `y = <biểu thức theo x>` — cho ĐỒ THỊ hàm số). " +
            "(Ảnh minh họa dùng cơ chế riêng, không tự bịa URL trong block.) " +
            "CHỌN HÌNH THÔNG MINH: tự cân nhắc loại trình bày hợp nhất với câu hỏi; dùng NHIỀU NHẤT MỘT hình minh họa (diagram HOẶC graph) và CHỈ khi nó thật sự giúp hiểu — câu lý thuyết/trò chuyện chỉ cần markdown, đừng ép thêm hình. " +
            "Tối đa 12 block. Toàn bộ lời giải nằm TRONG các block (ngoài khối <genui> không cần viết lại). " +
            "Vẫn giữ dòng đầu [MÔN: …]|[ĐỘ KHÓ: …]|[CHỦ ĐỀ: …] TRƯỚC khối <genui>. JSON phải hợp lệ; nếu không chắc, cứ trả lời thường."

    fun buildChatPrompt(
        customSystemTemplate: String?,
        educationLevel: String?,
        explanationStyle: String?,
        conversationSummary: String?,
        question: String,
        hasAttachment: Boolean = false,
        learnerContext: String? = null,
        answerPolicyNote: String? = null
    ): Pair<String, String> {
        // Mỗi phong cách có SYSTEM PROMPT riêng (ChatStylePrompts); server ghi đè được theo từng khóa prompt.chat.<phong cách>
        val system = (customSystemTemplate?.takeIf { it.isNotBlank() } ?: ChatStylePrompts.forStyle(explanationStyle)) +
            GRAPH_CAPABILITY + (if (ENABLE_GENUI) GENUI_CAPABILITY else "")
        val levelLabel = when (educationLevel) {
            AppConstants.EducationLevel.THCS -> "Trung học cơ sở (THCS - lớp 6 đến lớp 9)"
            AppConstants.EducationLevel.DAIHOC -> "Đại học"
            else -> "Trung học phổ thông (THPT - lớp 10 đến lớp 12)"
        }
        val styleLabel = ChatStylePrompts.label(explanationStyle)

        // KHÔNG ép môn học đoán bằng từ khóa vào prompt: đoán sai ⇒ AI bị ép trả lời lệch môn.
        // AI tự xác định môn theo quy tắc trong system prompt (dòng [MÔN: …]).
        val userPrompt = buildString {
            appendLine("[Thông tin bối cảnh học tập]")
            if (hasAttachment) {
                appendLine("- Câu hỏi có kèm hình ảnh / tài liệu")
            }
            appendLine("- Cấp học: $levelLabel")
            appendLine("- Phong cách giải thích: $styleLabel")
            if (!learnerContext.isNullOrBlank()) {
                appendLine()
                appendLine(learnerContext.trim())
            }
            if (!conversationSummary.isNullOrBlank()) {
                appendLine()
                appendLine("[Ngữ cảnh hội thoại trước đó]")
                appendLine(conversationSummary.trim())
            }
            // Hướng dẫn trình bày theo LOẠI câu hỏi (do app tạo từ luật, không ghi đè quy tắc system/an toàn).
            if (!answerPolicyNote.isNullOrBlank()) {
                appendLine()
                appendLine("[Hướng dẫn trình bày theo loại câu hỏi]")
                appendLine(answerPolicyNote.trim().take(500))
            }
            appendLine()
            appendLine("[Nội dung câu hỏi & Đề bài]")
            if (hasAttachment) {
                appendLine("Học sinh gửi kèm hình ảnh / tài liệu. Quan sát kỹ toàn bộ nội dung.")
                appendLine("Là đề bài thì chép lại đề rồi giải; là nhân vật, sự kiện, địa danh, tác phẩm… thì cho biết đó là gì/ai và giảng kiến thức học tập liên quan.")
                if (question.isNotBlank() && question != ATTACHMENT_ONLY_QUESTION) {
                    appendLine("Câu hỏi của học sinh về ảnh: $question")
                }
            } else {
                appendLine(question.ifBlank { "Hãy giải bài tập trong ảnh / tài liệu đính kèm." })
            }
            appendLine()
            append("Trả lời đúng theo phong cách \"$styleLabel\" đã quy định trong system prompt.")
        }
        return system to userPrompt
    }

    fun buildImageExtractPrompt(customSystemTemplate: String?): Pair<String, String> {
        val system = customSystemTemplate?.takeIf { it.isNotBlank() } ?: DEFAULT_IMAGE_EXTRACT_SYSTEM
        val user = "Hãy đọc và trích xuất toàn bộ nội dung chữ / công thức của bài tập trong tệp đính kèm."
        return system to user
    }

    fun buildImprovePrompt(
        customSystemTemplate: String?,
        educationLevel: String?,
        originalAnswer: String,
        instruction: String
    ): Pair<String, String> {
        val system = customSystemTemplate?.takeIf { it.isNotBlank() } ?: DEFAULT_IMPROVE_SYSTEM
        val user = buildString {
            appendLine("Cấp học của học sinh: ${educationLevel ?: AppConstants.EducationLevel.THPT}")
            appendLine("Yêu cầu cải thiện: $instruction")
            appendLine()
            appendLine("Câu trả lời gốc cần cải thiện:")
            append(originalAnswer)
        }
        return system to user
    }

    fun buildQuestionsPrompt(
        customSystemTemplate: String?,
        educationLevel: String?,
        topic: String,
        questionTypes: List<String>,
        difficulty: String,
        count: Int,
        contextSummary: String?,
        batchIndex: Int = 0,
        batchTotal: Int = 1
    ): Pair<String, String> {
        val system = customSystemTemplate?.takeIf { it.isNotBlank() } ?: DEFAULT_QUESTIONS_SYSTEM
        val typesStr = questionTypes.ifEmpty {
            listOf(
                AppConstants.QuestionType.MULTIPLE_CHOICE,
                AppConstants.QuestionType.FILL_BLANK,
                AppConstants.QuestionType.SHORT_ANSWER
            )
        }.joinToString(", ")

        // KHÔNG ép môn đoán bằng từ khóa — AI xác định môn từ chủ đề + ngữ cảnh hội thoại (có dòng "Môn học: …").
        val user = buildString {
            appendLine("Xác định đúng môn học từ chủ đề và ngữ cảnh bên dưới, chỉ ra câu hỏi thuộc môn đó.")
            appendLine("Cấp học: ${educationLevel ?: AppConstants.EducationLevel.THPT}")
            appendLine("Chủ đề trọng tâm: $topic")
            appendLine("Số lượng câu hỏi: $count")
            val diffLabel = mapOf(
                AppConstants.Difficulty.EASY to "Dễ (EASY)",
                AppConstants.Difficulty.MEDIUM to "Trung bình (MEDIUM)",
                AppConstants.Difficulty.HARD to "Khó (HARD)"
            )
            val split = splitCountByDifficulty(count, difficulty).filterValues { it > 0 }
            appendLine("Độ khó (đúng số câu mỗi mức, ghi vào trường difficulty): " +
                split.entries.joinToString(", ") { (d, n) -> "$n câu ${diffLabel[d]}" })
            appendLine("Các loại câu hỏi: $typesStr")
            if (batchTotal > 1) {
                // Sinh song song nhiều lô ⇒ mỗi lô 1 nhóm khía cạnh riêng để các lô không ra câu trùng nhau
                appendLine(
                    "Đây là phần ${batchIndex + 1}/$batchTotal của bộ đề. Chia chủ đề thành $batchTotal nhóm khía cạnh khác nhau " +
                        "và CHỈ hỏi về nhóm thứ ${batchIndex + 1}, không lặp lại nội dung của các phần khác."
                )
            }
            if (!contextSummary.isNullOrBlank()) {
                appendLine()
                appendLine("[Ngữ cảnh bài học nguồn]:")
                appendLine(contextSummary.trim())
            }
        }
        return system to user
    }

    /**
     * Chia [count] câu đều cho các độ khó trong [difficultyCsv] ("EASY,HARD"…); câu dư dồn cho độ khó dễ hơn.
     * Cùng quy tắc với số câu / điểm hiển thị ở `PracticeSetupDialog` ⇒ bộ đề ra đúng tổng điểm học sinh đã thấy.
     */
    fun splitCountByDifficulty(count: Int, difficultyCsv: String): Map<String, Int> {
        val wanted = difficultyCsv.split(",").map { it.trim().uppercase(Locale.ROOT) }.toSet()
        val ordered = listOf(AppConstants.Difficulty.EASY, AppConstants.Difficulty.MEDIUM, AppConstants.Difficulty.HARD)
            .filter { it in wanted }
            .ifEmpty { listOf(AppConstants.Difficulty.MEDIUM) }
        val base = count / ordered.size
        val remainder = count % ordered.size
        return ordered.mapIndexed { i, d -> d to (base + if (i < remainder) 1 else 0) }.toMap()
    }

    /** Nội dung tin nhắn khi học sinh chỉ gửi ảnh/PDF không kèm chữ (ChatRepositoryImpl.saveQuestion lưu đúng chuỗi này). */
    const val ATTACHMENT_ONLY_QUESTION = "Giải giúp mình đề bài trong tệp đính kèm này."

    fun buildInsightPrompt(
        customSystemTemplate: String?,
        educationLevel: String?,
        statsSummary: String
    ): Pair<String, String> {
        val system = customSystemTemplate?.takeIf { it.isNotBlank() } ?: DEFAULT_INSIGHT_SYSTEM
        val user = buildString {
            appendLine("Cấp học: ${educationLevel ?: AppConstants.EducationLevel.THPT}")
            appendLine("Số liệu thống kê học tập:")
            append(statsSummary)
        }
        return system to user
    }
}
