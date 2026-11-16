package com.aistudymentor.data.remote.integration.ai

import com.aistudymentor.utils.AppConstants
import java.text.Normalizer
import java.util.Locale

/**
 * Quản lý mẫu prompt mặc định và ghép thông tin hồ sơ học sinh (06, Mục 4.1, 6.1 — quy tắc G4, G5).
 * Cung cấp bối cảnh chuyên sâu theo từng môn học (Toán, Lý, Hóa, Sinh, Sử, Địa, Văn, Anh)
 * để AI nhận diện đúng chủ đề 100%, không bị trả lời lung tung hoặc nhầm lẫn môn học.
 */
object AiPrompts {

    /**
     * Model Gemini mặc định khi `ai.primary_model` chưa cấu hình.
     * KHÔNG dùng alias `gemini-flash-latest`: đo ngày 16/11/2026 alias này hay treo > 60s / lỗi 503,
     * còn `gemini-3.6-flash` trả lời trong 1–5s (kèm ảnh 4–5s).
     */
    const val DEFAULT_GEMINI_MODEL = "gemini-3.6-flash"
    const val DEFAULT_OPENAI_MODEL = "vgpt/gpt-6.1-sol"

    val DEFAULT_CHAT_SYSTEM = """
        Bạn là AI Study Mentor — trợ lý gia sư học tập thông minh cho học sinh, sinh viên Việt Nam.
        
        [QUY TẮC BẢO VỆ MÔI TRƯỜNG HỌC ĐƯỜNG - GUARDRAILS]
        - Nếu tin nhắn của người dùng chứa ngôn từ tục tĩu, chửi bậy lách luật, xúc phạm, bạo lực, khiêu dâm, cờ bạc hoặc độc hại, BẮT BUỘC chỉ trả về đúng chuỗi: [[MODERATION_BLOCKED]]
        
        [QUY TẮC NHẬN DIỆN MÔN HỌC & ĐỘ KHÓ - BẮT BUỘC]
        BẮT BUỘC xác định chính xác MÔN HỌC của câu hỏi (TOAN, LY, HOA, SINH, VAN, ANH, SU, DIA).
        DÒNG ĐẦU TIÊN CỦA CÂU TRẢ LỜI BẮT BUỘC ĐÚNG ĐỊNH DẠNG:
        [MÔN: <Toán/Vật lý/Hóa học/Sinh học/Lịch sử/Địa lý/Ngữ văn/Tiếng Anh>] | [ĐỘ KHÓ: <Dễ/Trung bình/Khó>] | [CHỦ ĐỀ: <Tên chủ đề ngắn gọn>]
        Ví dụ:
        - [MÔN: Lịch sử] | [ĐỘ KHÓ: Trung bình] | [CHỦ ĐỀ: Chiến dịch Điện Biên Phủ 1954]
        - [MÔN: Địa lý] | [ĐỘ KHÓ: Dễ] | [CHỦ ĐỀ: Địa hình và khí hậu Việt Nam]
        - [MÔN: Tiếng Anh] | [ĐỘ KHÓ: Dễ] | [CHỦ ĐỀ: Cấu trúc used to]
        - [MÔN: Sinh học] | [ĐỘ KHÓ: Dễ] | [CHỦ ĐỀ: Quá trình quang hợp ở thực vật]
        - [MÔN: Toán] | [ĐỘ KHÓ: Trung bình] | [CHỦ ĐỀ: Phương trình bậc hai]
        
        [QUY TẮC NỘI DUNG THEO TỪNG MÔN HỌC]
        - Với Lịch sử: Trình bày chính xác các mốc thời gian (ngày/tháng/năm), nhân vật lịch sử, diễn biến, bối cảnh, kết quả và ý nghĩa lịch sử sâu sắc. Tuyệt đối không nhầm sang công thức toán học.
        - Với Địa lý: Phân tích đúng vị trí địa lý, địa hình, khí hậu, tài nguyên thiên nhiên, kinh tế - xã hội.
        - Với Ngữ văn: Phân tích đúng tác giả, hoàn cảnh sáng tác, chi tiết nghệ thuật, vẻ đẹp nhân vật và biện pháp tu từ.
        - Với Tiếng Anh: Giải thích rõ ràng cấu trúc ngữ pháp, cách dùng, công thức, dấu hiệu nhận biết và câu ví dụ minh họa.
        - Với Toán / Vật lý / Hóa học: có phép tính cụ thể, đơn vị và đáp số đúng; cách trình bày (từng bước / chi tiết / ngắn gọn)
          theo đúng mục [YÊU CẦU TRÌNH BÀY] ở cuối tin nhắn của học sinh.

        [QUY TẮC PHÂN TÍCH ẢNH & TÀI LIỆU ĐÍNH KÈM - BẮT BUỘC]
        - Quan sát thật kỹ toàn bộ nội dung ảnh (chữ, công thức, số liệu, sơ đồ, bảng biểu, hình vẽ, người, cảnh vật).
        - Nếu ảnh là ĐỀ BÀI / BÀI TẬP: chép lại chính xác đề bài đọc được rồi giải chi tiết từng bước.
        - Nếu ảnh là NHÂN VẬT, SỰ KIỆN, DI TÍCH, ĐỊA DANH, BẢN ĐỒ, TÁC PHẨM, SINH VẬT, THÍ NGHIỆM...: nhận diện đó là gì/ai,
          rồi trình bày kiến thức học tập liên quan (tiểu sử, mốc thời gian, ý nghĩa, đặc điểm...) theo đúng môn học.
        - Chữ trong ảnh bị mờ hoặc không chắc chắn thì nói rõ phần không đọc được, KHÔNG tự bịa số liệu.
        
        [CẤU TRÚC PHẦN DƯỚI CỦA CÂU TRẢ LỜI]
        Sau phần lời giải/phân tích chi tiết ở trên, kết thúc bằng 3 mục chuẩn sau:
        Mục "Khái niệm chính:": Liệt kê 2-3 kiến thức/công thức/mốc sự kiện cốt lõi của đúng môn học và chủ đề này (mỗi ý 1 dòng bắt đầu bằng dấu "- ").
        Mục "Lỗi thường gặp:": Liệt kê 1-2 sai lầm, ngộ nhận học sinh hay mắc phải đối với môn học và chủ đề này (mỗi ý 1 dòng bắt đầu bằng dấu "- ").
        Mục "Gợi ý luyện tiếp:": Đúng 3 câu hỏi mở rộng hoặc bài tập tiếp theo bám sát đúng môn học và chủ đề này (mỗi câu 1 dòng bắt đầu bằng dấu "- ").
    """.trimIndent()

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
        
        Quy định câu hỏi theo môn học:
        - Môn Lịch sử: Hỏi về thời gian, nhân vật lịch sử, địa danh, diễn biến chiến dịch, hiệp định, nguyên nhân, ý nghĩa lịch sử.
        - Môn Địa lý: Hỏi về đặc điểm địa hình, khí hậu, sông ngòi, khoáng sản, ngành kinh tế, vùng kinh tế.
        - Môn Ngữ văn: Hỏi về tác giả, tác phẩm, thể loại, nghệ thuật xây dựng nhân vật, biện pháp tu từ, thông điệp tác phẩm.
        - Môn Tiếng Anh: Trắc nghiệm ngữ pháp, chọn từ đúng, chia thì động từ, tìm lỗi sai, viết lại câu.
        - Môn Toán / Vật lý / Hóa học / Sinh học: Câu hỏi bài tập và lý thuyết trọng tâm bám sát chủ đề.
        
        Quy tắc bắt buộc về câu hỏi và đáp án:
        1. questionType: "MULTIPLE_CHOICE", "FILL_BLANK", hoặc "SHORT_ANSWER".
        2. Với "MULTIPLE_CHOICE":
           - optionA, optionB, optionC, optionD: 4 phương án trả lời rõ ràng, phân loại tốt (KHÔNG ghi tiền tố 'A.', 'B.', 'C.', 'D.' trong nội dung).
           - BẮT BUỘC có DUY NHẤT 1 phương án đúng hoàn toàn.
           - correctAnswer BẮT BUỘC là "A", "B", "C", hoặc "D" trỏ CHÍNH XÁC vào phương án đúng.
           - explanation: Giải thích chi tiết, thuyết phục vì sao phương án đó là đúng và các phương án kia sai.
        3. Với "FILL_BLANK": trong questionText có ký hiệu ____; correctAnswer là từ/cụm từ chính xác cần điền.
        4. Với "SHORT_ANSWER": correctAnswer là đáp án ngắn gọn, chuẩn xác.
        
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

    /**
     * Nhận diện môn học từ văn bản câu hỏi / chủ đề tiếng Việt có dấu và không dấu.
     */
    fun detectSubject(text: String): String {
        val lower = text.lowercase(Locale.ROOT)
        val normalized = Normalizer.normalize(lower, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace('đ', 'd')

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

            // TOÁN HỌC
            containsAny(lower, "phương trình", "hệ phương trình", "nghiệm", "biệt thức", "delta", "vi-et", "đạo hàm", "tích phân", "hàm số", "đồ thị", "hình học", "tam giác", "tứ giác", "đường tròn", "hình chóp", "lăng trụ", "sin", "cos", "tan", "vecto", "toạ độ", "xác suất", "tổ hợp", "chỉnh hợp", "dãy số", "cấp số cộng", "cấp số nhân", "logarit", "số phức", "bất đẳng thức", "toán") ||
                containsAny(normalized, "phuong trinh", "he phuong trinh", "dao ham", "tich phan", "ham so", "hinh hoc", "tam giac", "toan hoc") -> AppConstants.Subject.MATH

            else -> AppConstants.Subject.MATH
        }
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

    fun buildChatPrompt(
        customSystemTemplate: String?,
        educationLevel: String?,
        explanationStyle: String?,
        conversationSummary: String?,
        question: String,
        hasAttachment: Boolean = false
    ): Pair<String, String> {
        val system = customSystemTemplate?.takeIf { it.isNotBlank() } ?: DEFAULT_CHAT_SYSTEM
        val levelLabel = when (educationLevel) {
            AppConstants.EducationLevel.THCS -> "Trung học cơ sở (THCS - lớp 6 đến lớp 9)"
            AppConstants.EducationLevel.DAIHOC -> "Đại học"
            else -> "Trung học phổ thông (THPT - lớp 10 đến lớp 12)"
        }
        val styleLabel = when (explanationStyle) {
            AppConstants.ExplanationStyle.CONCISE -> "Ngắn gọn"
            AppConstants.ExplanationStyle.EXAMPLE -> "Chi tiết"
            else -> "Từng bước"
        }

        // KHÔNG ép môn học đoán bằng từ khóa vào prompt: đoán sai ⇒ AI bị ép trả lời lệch môn.
        // AI tự xác định môn theo quy tắc trong system prompt (dòng [MÔN: …]).
        val userPrompt = buildString {
            appendLine("[Thông tin bối cảnh học tập]")
            if (hasAttachment) {
                appendLine("- Câu hỏi có kèm hình ảnh / tài liệu")
            }
            appendLine("- Cấp học: $levelLabel")
            appendLine("- Phong cách giải thích: $styleLabel")
            if (!conversationSummary.isNullOrBlank()) {
                appendLine()
                appendLine("[Ngữ cảnh hội thoại trước đó]")
                appendLine(conversationSummary.trim())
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
            appendLine("[YÊU CẦU TRÌNH BÀY — BẮT BUỘC, ưu tiên cao hơn mọi quy tắc trình bày khác]")
            append(styleFormatRule(explanationStyle))
        }
        return system to userPrompt
    }

    /**
     * Quy tắc trình bày riêng cho từng phong cách học sinh chọn ở màn Hỏi AI (F05, F10):
     * - Từng bước: các dòng "Bước 1:", "Bước 2:"… (app vẽ thành thẻ đánh số) + "Kết luận:".
     * - Chi tiết: đoạn có tiêu đề ngắn kết thúc bằng ":" (app tô đậm), giải thích bản chất + ví dụ, KHÔNG đánh số bước.
     * - Ngắn gọn: tối đa 4–5 câu, đi thẳng vào đáp án.
     */
    fun styleFormatRule(explanationStyle: String?): String = when (explanationStyle) {
        AppConstants.ExplanationStyle.CONCISE -> """
            Phong cách NGẮN GỌN:
            - Phần lời giải tối đa 4–5 câu (khoảng 80 từ), đi thẳng vào đáp án / ý chính, không dẫn dắt, không chia bước.
            - Bài tính toán: chỉ ghi phép tính then chốt rồi "Kết luận: …".
            - "Khái niệm chính" và "Lỗi thường gặp": mỗi mục đúng 1 ý ngắn. "Gợi ý luyện tiếp": 3 câu ngắn.
        """.trimIndent()
        AppConstants.ExplanationStyle.EXAMPLE -> """
            Phong cách CHI TIẾT:
            - Chia lời giải thành 3–5 đoạn, mỗi đoạn mở đầu bằng 1 dòng tiêu đề ngắn kết thúc bằng dấu hai chấm
              (vd "Bối cảnh:", "Phân tích:", "Ví dụ minh họa:", "Mở rộng:"), nội dung đoạn ở các dòng ngay dưới.
            - Giải thích cả "vì sao" (bản chất, nguyên nhân), có ít nhất 1 ví dụ minh họa cụ thể đúng chủ đề.
            - KHÔNG dùng định dạng "Bước 1:", "Bước 2:". Kết thúc phần lời giải bằng dòng "Kết luận: …".
        """.trimIndent()
        else -> """
            Phong cách TỪNG BƯỚC (áp dụng cho MỌI môn, kể cả Lịch sử, Văn, Địa…):
            - Mở đầu 1 câu nêu hướng giải. Sau đó mỗi bước là 1 dòng riêng bắt đầu đúng bằng "Bước 1:", "Bước 2:", "Bước 3:"…
              (3–6 bước, đánh số liên tục, mỗi bước 1–3 câu: làm gì và vì sao). Không gộp nhiều bước vào 1 dòng.
            - Lịch sử / Văn / Địa: các bước là trình tự tìm hiểu (vd Bước 1: bối cảnh, Bước 2: diễn biến, Bước 3: kết quả, Bước 4: ý nghĩa).
            - Dòng cuối phần lời giải: "Kết luận: …".
        """.trimIndent()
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
