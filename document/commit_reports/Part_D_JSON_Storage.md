# PULL REQUEST REPORT – FEATURE

## 1. Thông tin chung

- **Tên nhánh:** `feature/d-gamification-overview`.
- **Tên chức năng:** Chuyển thời gian ôn tập F31 và nhận xét AI F32 sang file JSON cục bộ.
- **Commit message:** `refactor(progress): lưu F31 và F32 bằng JSON cục bộ`.
- **Mô tả chức năng:** Thay hai bảng Room riêng bằng JSON trên app, giữ thống kê thời gian đọc,
  cache nhận xét theo tài khoản/kỳ và việc đọc lại qua phiên app. Cập nhật cùng PR chung #41.
- **Phạm vi báo cáo:** Các thay đổi sau commit `940dda3`; các chức năng XP/huy hiệu/phần thưởng/UI đã bàn giao giữ nguyên.

## 2. Các thay đổi trong code

### 2.1. File được tạo mới (Create)

- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/file/ProgressJsonStore.kt`: Lưu JSON nguyên tử theo owner/ngày hoặc owner/kỳ, chống ghi trùng.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/ProgressJsonMigration.kt`: v5/6/7→8; xuất JSON trước khi gỡ hai bảng riêng.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/ProgressJsonStoreTest.kt`: Test dữ liệu/file/migration trên thư mục và DB riêng.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/ProgressJsonTestFiles.kt`: Test dữ liệu/file/migration trên thư mục và DB riêng.
- `App_Ai_Study_Mentor/app/schemas/com.aistudymentor.data.local.AppDatabase/8.json`: Schema v8 có đúng 17 bảng, khớp cấu trúc chung v5.
- `document/commit_reports/Part_D_JSON_Storage.md`: Cập nhật hợp đồng/báo cáo theo lưu JSON và giữ 17 bảng chung.

### 2.2. File được chỉnh sửa (Modify)

- `App_Ai_Study_Mentor/README.md`: Cập nhật hợp đồng/báo cáo theo lưu JSON và giữ 17 bảng chung.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/AnswerReviewMigrationTest.kt`: Test dữ liệu/file/migration trên thư mục và DB riêng.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/AnswerReviewRepositoryTest.kt`: Test dữ liệu/file/migration trên thư mục và DB riêng.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/ChatXpReadIntegrationTest.kt`: Test dữ liệu/file/migration trên thư mục và DB riêng.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/OverviewStatisticsTest.kt`: Test dữ liệu/file/migration trên thư mục và DB riêng.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/PeriodStatisticsRepositoryTest.kt`: Test dữ liệu/file/migration trên thư mục và DB riêng.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/PracticeRoomIntegrationTest.kt`: Test dữ liệu/file/migration trên thư mục và DB riêng.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/ProgressInsightCacheTest.kt`: Test dữ liệu/file/migration trên thư mục và DB riêng.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/ProgressInsightLiveTest.kt`: Test dữ liệu/file/migration trên thư mục và DB riêng.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/ProgressInsightMigrationTest.kt`: Test dữ liệu/file/migration trên thư mục và DB riêng.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/ProgressInsightPersistentViewModelTest.kt`: Test dữ liệu/file/migration trên thư mục và DB riêng.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/ProgressInsightQuotaTest.kt`: Test dữ liệu/file/migration trên thư mục và DB riêng.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/ProgressRepositoryTest.kt`: Test dữ liệu/file/migration trên thư mục và DB riêng.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/ProgressSampleSeederTest.kt`: Test dữ liệu/file/migration trên thư mục và DB riêng.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/AppDatabase.kt`: Bỏ hai Entity/DAO, khai báo v8 và migration xuất JSON.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/dao/ConversationDao.kt`: Đọc nguồn câu trả lời cũ từ DAO hội thoại hiện có.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/remote/dto/progress/StoredProgressInsightDto.kt`: Bổ sung serialization cho dữ liệu JSON, giữ luật đo hiện có.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/AnswerReviewRepositoryImpl.kt`: Dùng JSON thay DAO F31/F32 và kết hợp Flow cho Progress.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/ProgressInsightRepositoryImpl.kt`: Dùng JSON thay DAO F31/F32 và kết hợp Flow cho Progress.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/ProgressRepositoryImpl.kt`: Dùng JSON thay DAO F31/F32 và kết hợp Flow cho Progress.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/SyncRepositoryImpl.kt`: Dọn JSON của owner cũ khi chuyển tài khoản.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/di/AppModule.kt`: Bỏ provider hai DAO cũ; Hilt inject file store.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/utils/AnswerReviewTimer.kt`: Bổ sung serialization cho dữ liệu JSON, giữ luật đo hiện có.
- `document/commit_reports/Part_D_Overview_V5.md`: Cập nhật hợp đồng/báo cáo theo lưu JSON và giữ 17 bảng chung.
- `document/project_structure/06_Cau_Truc_Android_MVVM.md`: Cập nhật hợp đồng/báo cáo theo lưu JSON và giữ 17 bảng chung.
- `document/project_structure/09_Phan_Cong_Android.md`: Cập nhật hợp đồng/báo cáo theo lưu JSON và giữ 17 bảng chung.
- `document/project_structure/Part_D_Nhan_Xet_AI_F32.md`: Cập nhật hợp đồng/báo cáo theo lưu JSON và giữ 17 bảng chung.
- `document/project_structure/Part_D_Thoi_Gian_On_Tap_F31.md`: Cập nhật hợp đồng/báo cáo theo lưu JSON và giữ 17 bảng chung.

### 2.3. File bị xóa (Delete)

- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/AnswerReviewMigration.kt`: Gỡ Entity/DAO hoặc migration tạo bảng F31/F32 cũ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/ProgressInsightMigration.kt`: Gỡ Entity/DAO hoặc migration tạo bảng F31/F32 cũ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/dao/AnswerReviewDao.kt`: Gỡ Entity/DAO hoặc migration tạo bảng F31/F32 cũ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/dao/ProgressInsightDao.kt`: Gỡ Entity/DAO hoặc migration tạo bảng F31/F32 cũ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/entity/AnswerReviewIntervalEntity.kt`: Gỡ Entity/DAO hoặc migration tạo bảng F31/F32 cũ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/entity/ProgressInsightEntity.kt`: Gỡ Entity/DAO hoặc migration tạo bảng F31/F32 cũ.

## 3. Thay đổi Database

- **Có tác động đến Database:** Có, phục vụ chuyển dữ liệu bản thử đã cài; không thêm bảng mới.
- **Đề xuất thay đổi:**
  - Thêm bảng: Không.
  - Sửa bảng: Không sửa cấu trúc 17 bảng chung.
  - Xóa bảng: `answer_review_intervals` và `progress_insight_cache` trên bản thử v6/v7, sau khi xuất JSON.
  - Thay đổi cấu trúc cột: Không thay cột của bảng chung.
- **Ghi chú:**
  - Room version 8 để nâng cấp an toàn các bản thử 6/7; không hạ version hoặc xóa DB.
  - Bản main v5 đi thẳng v8, không tạo hai bảng riêng.
  - Schema 8 có đúng 17 bảng, `entities` khớp hoàn toàn schema 5.
  - Lỗi xuất file làm migration rollback; thử lại không nhân checkpoint hoặc ghi đè cache mới hơn.
  - Schema 6/7 giữ làm fixture kiểm thử, không phải schema hoạt động hiện tại.
  - Không tạo/sửa database server, API hoặc loại Outbox cho file JSON.

## 4. Kiểm tra trước khi Push

- [x] Đã kiểm tra code và các thay đổi.
- [x] Đã kiểm tra chức năng hoạt động.
- [x] Đã xử lý các xung đột; không có file unmerged.
- [x] Nhánh hiện tại đã chứa origin/main mới nhất; kiểm tra lại bằng fetch trước khi publish.
- [x] Đã kiểm tra sau đồng bộ main.
- [x] Commit theo message ở Mục 1 khi phát hành thay đổi này.

Kết quả ngày 21/11/2026:
- Build `:app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest -Pf35Verification=true`: thành công.
- OPPO CPH2531: **OK (204 tests)** trong 32 lớp, không gọi AI thật.
- Test JSON: owner/path, cửa sổ kỳ, 3 nhận xét theo kỳ, ghi đồng thời nhiều instance,
  rollback AtomicFile, chống trùng, file hỏng/format sai, khôi phục cache qua instance mới.
- Migration SQLCipher 5→8, 6→8, 7→8 giữ XP/bookmark/config, xuất dữ liệu đọc/cache;
  lỗi xuất giữa chừng giữ DB cũ, retry không cộng trùng.
- ViewModel lỗi ghi giữ phản hồi và thử lưu không gọi lại AI/không tiêu thêm lượt.
- Cài cập nhật trên bản riêng `com.aistudymentor.f35check`, giữ app chính.
  Home/Progress vẫn 2.002 XP, cấp 6, 1 phút ôn; JSON được tạo từ dữ liệu cũ.
- Không bật máy bay hoặc gọi gateway thật để kiểm tra.
- File Requirement riêng của người dùng và các thư mục/báo cáo lẻ cũ không được đưa vào commit.

Lưu trữ:
- `noBackupFilesDir/progress_json/<SHA-256 owner>/review-YYYY-MM-DD.json`.
- `noBackupFilesDir/progress_json/<SHA-256 owner>/insight-WEEK.json` (MONTH/ALL tương tự).
- Format JSON version 1; ghi AtomicFile, lock theo thư mục, thông báo thay đổi sau commit.
- File nằm trong vùng riêng của app, không được mã hóa bằng SQLCipher và không vào backup hệ thống.
- Đổi tài khoản dọn file owner cũ. Gỡ/xóa dữ liệu app sẽ mất file; chưa có đồng bộ giữa thiết bị.
- F31 chỉ đo nội dung hiển thị khi tương tác; kill đột ngột có thể mất checkpoint chưa flush.
- F32 gọi AI thật vẫn chưa được kiểm chứng; bộ test dùng provider giả.

## 5. Xác nhận Push

- **Đã Merge trước khi Push:** Có — origin/main đã nằm trong nhánh hiện tại, không merge ngược vào main.
- **Đã kiểm tra sau Merge:** Có — build, unit và 204 test OPPO như trên.
- **Đã Push lên Remote:** Có — phát hành trên cùng nhánh của PR #41, không tạo nhánh/PR lẻ.

**Ghi chú:** Chỉ Lead quyết định review/merge. Không push/merge trực tiếp main, không sửa khóa hoặc dữ liệu app chính.
