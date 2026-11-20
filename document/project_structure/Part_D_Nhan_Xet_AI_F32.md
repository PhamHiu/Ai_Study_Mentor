# PHẦN D — NHẬN XÉT TIẾN ĐỘ AI F32 VÀ CACHE NGOẠI TUYẾN

## 1. Luồng người dùng

- Chỉ gọi IAiRepository.insight khi người dùng bấm Tạo/Cập nhật nhận xét.
- Dùng số liệu Room của đúng Tuần/Tháng/Tất cả, kèm baseline/XP đã thống nhất ở bước trước.
  Không gửi email, UID hay nội dung câu hỏi/đáp án trong payload số liệu.
- Xử lý thiếu dữ liệu, mất mạng, hết hạn mức và phản hồi sai cấu trúc; không hiển thị nhận xét giả.
- Khi có kết quả hợp lệ: lưu cache, hiển thị nội dung và thời điểm; gợi ý mở form tạo bài ôn của C.
- Phiên app mới đọc cache của đúng tài khoản/kỳ/mốc từ Room, dùng được offline, không gọi AI lại.
- Dữ liệu thay đổi: giữ nhận xét cũ và báo cần cập nhật. Không tự tiêu thêm hạn mức.
- Lỗi ghi cache: vẫn hiển thị nhận xét đã nhận, kèm cảnh báo chưa lưu và nút Thử lưu lại.
  Nút này chỉ thử ghi Room, không gọi AI. Lỗi đọc cache có nút Thử tải lại, số liệu tiến độ vẫn riêng.
- Đổi kỳ hủy yêu cầu UI cũ; phản hồi không được gán sang kỳ mới.
  Kiểm lại chủ dữ liệu khi lưu, không ghi nhận xét của tài khoản cũ sang tài khoản mới.

## 2. Cache và kiến trúc

- ProgressInsightRepositoryImpl / IProgressInsightRepository chỉ truy cập cache + profile Room, không gọi mạng.
- StoredProgressInsightDto là hợp đồng dữ liệu cục bộ, không gửi qua API.
- ObserveSavedInsightsUseCase và SaveInsightsUseCase cho UI, GetInsightsUseCase lưu sau khi AI trả hợp lệ.
- ProgressInsight mang ownerUid/savedLocally để UI không khẳng định đã lưu khi ghi lỗi.
  Fingerprint tiếp tục gồm thống kê hiện tại và baseline; không chứa nội dung lịch sử.
- ProgressViewModel DI thật luôn có cache repository qua UseCase. Constructor nội bộ cũ chỉ phục vụ
  test điều phối không có hạ tầng cache; ứng dụng không dùng đường khôi phục SavedStateHandle không có owner.
- Mỗi tài khoản tối đa một nhận xét mới nhất cho mỗi bộ lọc WEEK/MONTH/ALL.
  Chỉ hiển thị khi cả from/until khớp; sang tuần/tháng mới không tự gán nhận xét cũ.
  Nhận xét tới muộn có generatedAt cũ hơn không ghi đè bản mới hơn trong cache.
- JSON hỏng/nội dung rỗng/sai fingerprint không được render; không tạo nội dung mẫu để thay thế.
- Kết quả AI và lỗi quota do B quản lý. Nếu log/Outbox AI đã commit nhưng SyncScheduler lỗi,
  giữ kết quả; cancellation vẫn được truyền. Không gọi lại provider chỉ để hẹn backup.

## 3. Database — cần A/Hieu review trước khi ghép/push

Thêm bảng cục bộ thứ 19 progress_insight_cache; Room version 6 → 7.
MIGRATION_6_7 chỉ tạo bảng/chỉ mục, không xóa hoặc sửa dữ liệu bảng cũ.
Đăng ký chuỗi 5→6→7, giữ nguyên schema 5/6 để kiểm thử.

| Cột | Kiểu | Ý nghĩa |
|---|---|---|
| local_id | Long PK tự tăng | R4 |
| uid | String unique | UUID bản cache |
| user_uid | String FK users.user_uid | Xóa user thì xóa cache |
| period | String | WEEK / MONTH / ALL |
| from_millis, until_millis | Long? | Mốc kỳ UTC, ALL dùng null |
| fingerprint | String | SHA-256 snapshot |
| content_json | String | InsightDto đã kiểm tra, tối đa 16.000 ký tự nội dung |
| generated_at | Long | Lúc AI trả nhận xét |

Unique(user_uid, period), unique(uid). Cache thay thế nguyên bản, không phải dữ liệu backup;
không thêm Outbox hoặc API/server table. Dữ liệu được mã hóa cùng SQLCipher của app.
Đăng xuất/xóa dữ liệu app/đổi máy không có bảo đảm khôi phục từ server.
Theo xác nhận của Ngọc trong phiên bàn giao, Hieu đã duyệt migration F32 6→7 trước khi push.
PR tích hợp vẫn chờ Lead review/merge. Luồng gọi AI thật chưa được kiểm chứng và không chạy trong đợt bàn giao này.

## 4. Kiểm thử và bảo vệ dữ liệu demo

- ProgressInsightCacheTest: nguồn cache, 3 kỳ, chống phản hồi cũ, giới hạn đầu vào, JSON hỏng,
  tách owner/xóa owner, rollback/lưu lại, Flow cập nhật.
- ProgressInsightPersistentViewModelTest: VM mới khôi phục offline không gọi AI, giữ phản hồi khi lưu lỗi,
  nút thử lưu không tiêu thêm lượt, stale khi số liệu đổi, đổi kỳ không hiển thị nhầm.
- ProgressInsightMigrationTest: tái tạo DB SQLCipher version 6 từ schema export trong file riêng,
  giữ XP/bookmark/thời gian đọc; lưu report rồi đóng/mở DB xác nhận tồn tại.
- AnswerReviewMigrationTest kiểm chuỗi schema 5 đến phiên bản hiện tại.
- ProgressInsightLiveTest chỉ chạy riêng với f32_live=true; mọi số liệu/profile/history đều tự tạo
  trong Room in-memory riêng, không mở AppDatabase.NAME, không đọc dữ liệu học tập trên máy.
  Dùng cấu hình AI debug hiện có qua API của app, không in giá trị khóa hoặc nội dung phản hồi.
  Bản test thường không gọi provider thật.
- Không chạy connectedDebugAndroidTest hoặc gỡ/clear app. Cài bằng install -r -t.

## 5. Kết quả xác minh ngày 18/11/2026

- assembleDebug, testDebugUnitTest và assembleDebugAndroidTest thành công.
- OPPO CPH2531: **OK (122 tests)** trong bộ cache/VM/migration và hồi quy tiến độ,
  Home, F31, History, XP, huy hiệu, quota nhận xét, palette. Cache có 7 test,
  VM cache có 3 test, migration cache có 1 test. DB kiểm thử riêng.
- Test migration SQLCipher 6→7 và chuỗi 5→6→7 đạt; cache còn sau khi đóng/mở DB.
  VM mới khôi phục khi offline, lỗi ghi có thể thử lưu lại mà không gọi AI thêm.
- LiveTest được gọi riêng với f32_live=true nhưng **bị bỏ qua** do bản debug chưa có cấu hình AI
  (AssumptionViolatedException). Dòng OK (1 test) của runner không chứng minh gateway thành công;
  chưa có dấu F32_LIVE_SUCCESS, chưa phát sinh yêu cầu AI thật trong lần kiểm tra này.
  Cần cấu hình khóa debug theo luồng B ở file riêng không commit, build lại rồi chạy riêng LiveTest.
  Chỉ số tự tạo vẫn phải nằm trong DB test; không dùng dữ liệu học tập trên điện thoại để thay thế.
- Cài đè giữ dữ liệu demo rồi kiểm tra Home/Progress: tổng 117 XP, cấp 2, 52 XP tuần;
  Progress 9 câu tuần, 25% lượt đầu, thời gian đọc khoảng 1 phút và làm lại quiz 18 phút.
  Thẻ nhận xét trống hiện lời mời tạo, không kẹt tải hoặc tự xuất hiện nhận xét mẫu.
  Chưa kiểm tra giao diện với phản hồi gateway thật trên tài khoản dùng app.
- Chưa commit/push; schema/version/migration vẫn cần A/Hieu review trước khi ghép/push.

## 6. Bản xác minh gateway thật riêng

Bổ sung ngày 18/11/2026, sau kiểm thử XP Chat:

- Build opt-in F32 dùng package com.aistudymentor.f32check và tài khoản giả;
  app chính com.aistudymentor giữ nguyên. Không bật cờ F35 cùng lúc.
- Gradle kiểm cấu hình trước build: chỉ in đường dẫn, file tồn tại và hai boolean có khóa,
  không in giá trị. Thiếu khóa dừng với F32_CONFIG_MISSING.
- File cần lưu là App_Ai_Study_Mentor/local.properties, không phải local.properties.example,
  gradle.properties hoặc file ở thư mục gốc Git_ASM_AD.
  Dùng đúng tên GEMINI_API_KEY hoặc OPENAI_API_KEY; giữ file riêng ngoài Git.
- Live test mặc định vẫn opt-out. Bật f32_live=true sẽ yêu cầu đúng package riêng và khóa;
  thiếu cấu hình trả lỗi thay vì bị bỏ qua. Không coi OK của test skip là đã gọi AI.

Build trong thư mục App_Ai_Study_Mentor:

```text
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest "-Pf32Verification=true"
```

Windows dùng gradlew.bat với JDK Android Studio. Cài hai APK bằng adb install -r -t,
kiểm tra đúng package riêng trước khi chạy:

```text
adb -s <serial> shell am instrument -w -r -e class com.aistudymentor.data.repository.ProgressInsightLiveTest -e f32_live true com.aistudymentor.f32check.test/com.aistudymentor.GamificationTestRunner
```

Kết quả hiện tại: kiểm tra không dùng configuration cache xác nhận file đúng đường dẫn có tồn tại,
nhưng gemini=false và openai=false. Build F32 dừng trước khi tạo APK/gọi provider.
Chưa có F32_LIVE_SUCCESS. Không kết luận khóa bị từ chối vì chưa có yêu cầu tới provider.

Các bước còn chờ cấu hình:

- [ ] Live test trả nhận xét thật, lưu cache, tính đúng một lượt insight và không cộng XP.
- [ ] UI Progress tạo/cập nhật nhận xét trên dữ liệu giả của package F32.
- [ ] Đổi kỳ không tự gọi AI/hiển thị nhầm nhận xét.
- [ ] Mở app lại khi offline vẫn đọc cache; thử cập nhật báo offline và giữ nhận xét.
- [ ] Tạo bài ôn theo gợi ý chỉ mở form C và điền chủ đề, không tự gọi tạo game.
- [ ] Ghi kết quả thực tế, không thay thế bằng nhận xét mẫu.

Không thay schema/dependency, không commit/push/merge trong bước chuẩn bị này.
