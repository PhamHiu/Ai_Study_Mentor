# PHẦN D — NHẬN XÉT AI F32 VÀ CACHE JSON NGOẠI TUYẾN

## 1. Luồng người dùng

Chỉ gọi IAiRepository.insight khi bấm Tạo/Cập nhật nhận xét, không tự gọi khi mở Progress hoặc số liệu đổi.
Dùng snapshot Tuần/Tháng/Tất cả, gồm kỳ trước và XP; không đưa email/UID/nội dung câu hỏi vào payload số liệu.
Giữ xử lý thiếu dữ liệu, mất mạng, hết lượt và phản hồi sai cấu trúc.

Kết quả hợp lệ hiển thị ngay, được thử lưu JSON trên máy:
- Lỗi ghi vẫn giữ phản hồi trong UI và báo chưa lưu; Thử lưu lại chỉ ghi file, không gọi AI/tiêu lượt.
- Mở lại app đọc cache của đúng tài khoản/kỳ/mốc; có mạng hay không cũng không tự gọi gateway.
- Số liệu đổi thì giữ nhận xét cũ và nhắc cập nhật.
- Lỗi đọc có Thử tải lại; số liệu học tập được quản lý riêng.
- Đổi kỳ hủy yêu cầu UI cũ. Kết quả không được ghi sang tài khoản khác.

## 2. Dữ liệu JSON

Không còn ProgressInsightEntity, ProgressInsightDao hoặc bảng progress_insight_cache trong DB hiện tại.
ProgressJsonStore lưu tối đa một nhận xét mới nhất mỗi WEEK/MONTH/ALL:
- noBackupFilesDir/progress_json/<SHA-256 owner>/insight-WEEK.json (tương tự MONTH/ALL).
- Envelope version 1, ownerUid và StoredProgressInsightDto:
  ownerUid, period, fromMillis, untilMillis, fingerprint, content, generatedAt.
- Chỉ đọc nếu owner/period/mốc kỳ khớp. Nội dung tối đa 16.000 ký tự, fingerprint SHA-256 và thời điểm hợp lệ.
- AtomicFile và lock theo đường dẫn giữ bản trước khi ghi lỗi, chống mất cập nhật đồng thời.
- Phản hồi cũ có generatedAt nhỏ hơn không ghi đè bản mới.
- File sai cấu trúc được báo lỗi; nhận xét mới hợp lệ có thể thay cache JSON hỏng.
- File có owner hoặc version không đúng bị từ chối, không hiển thị lẫn tài khoản.

Đây là JSON trong vùng riêng của app, không được mã hóa bằng SQLCipher.
noBackupFilesDir không vào backup hệ thống; gỡ/xóa dữ liệu app sẽ mất file.
Luồng chuyển tài khoản dọn file owner cũ. Chưa có backup/đồng bộ nhận xét giữa thiết bị hoặc API server cho file này.

## 3. Kiến trúc

- ProgressViewModel chỉ gọi UseCase; UI không tự đọc/ghi File.
- ProgressInsightRepositoryImpl / IProgressInsightRepository đọc profile Room và ProgressJsonStore.
- ObserveSavedInsightsUseCase, SaveInsightsUseCase giữ nguyên hợp đồng.
- GetInsightsUseCase kiểm owner trước gateway và trước lưu; kiểm tra nội dung/fingerprint trước ghi.
- Không tạo Outbox cho cache. Không dùng app_settings làm nơi chứa dữ liệu người dùng.
- AI log/Outbox đã commit không biến thành lỗi gọi AI khi SyncScheduler lỗi; cancellation vẫn truyền.

## 4. Nâng cấp từ hai bảng thử nghiệm

Room hiện tại ở version 8, chỉ có 17 bảng chung:
- v5 lên thẳng v8, không tạo bảng khoảng đọc hoặc cache.
- v6/v7 xuất dữ liệu hiện có sang JSON rồi gỡ hai bảng riêng.
- Lỗi xuất file rollback DB; thử lại an toàn với UID checkpoint/thời điểm nhận xét.
- Cache cũ sai JSON không sử dụng được thì bỏ qua; không chặn nâng cấp toàn bộ DB vì cache hỏng.
- Schema 5/6/7 giữ làm fixture test, schema 8 là schema hiện tại.

Chi tiết thời gian đọc: [Part_D_Thoi_Gian_On_Tap_F31.md](Part_D_Thoi_Gian_On_Tap_F31.md).

## 5. Kiểm thử và phạm vi xác minh

- ProgressInsightCacheTest: 3 kỳ, owner/window, mở lại repository, phản hồi đến muộn,
  JSON hỏng, ghi lỗi giữ bản trước, thử lại và Flow cập nhật.
- ProgressInsightPersistentViewModelTest: khôi phục offline, stale, lỗi đọc/lưu và thử lưu không gọi AI.
- ProgressInsightMigrationTest: SQLCipher v6/v7 → v8, xuất dữ liệu thật từ bảng thử sang JSON,
  giữ XP/bookmark, không còn hai bảng riêng; lỗi xuất giữa chừng rollback và thử lại không cộng trùng.
- ProgressJsonStoreTest dùng thư mục độc lập, không mở dữ liệu của app chính.
- Bộ kiểm thử thường không gọi AI thật. Không coi cache/provider giả đạt là gateway thật đã được kiểm chứng.
- Kết quả bàn giao: [Part_D_JSON_Storage.md](../commit_reports/Part_D_JSON_Storage.md).

## 6. LiveTest opt-in

Luồng AI thật chưa được kiểm chứng trong lần chuyển JSON theo yêu cầu bỏ qua gọi AI thật.
Nếu cần chạy sau này:
1. Cấu hình DEEPSEEK_KEY_MAIN/DEEPSEEK_KEY_CONTENT hoặc OPENAI_API_KEY trong local.properties riêng.
2. Build với -Pf32Verification=true, không bật cùng -Pf35Verification=true.
3. Chạy riêng ProgressInsightLiveTest với f32_live=true trên com.aistudymentor.f32check.
4. Test dùng số liệu tự tạo và thư mục riêng, không đọc dữ liệu học tập thật, không in khóa/phản hồi.
Chỉ xác nhận gateway thật khi có F32_LIVE_SUCCESS, không lấy kết quả skip làm bằng chứng đạt.
