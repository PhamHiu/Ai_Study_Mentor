# PULL REQUEST REPORT – FEATURE

> Cập nhật lưu trữ JSON: F31/F32 không còn dùng hai bảng Room. Phần bàn giao v7 bên dưới là lịch sử trước chuyển đổi; trạng thái hiện tại, DB v8 và kiểm thử ở [Part_D_JSON_Storage.md](Part_D_JSON_Storage.md).

## 1. Thông tin chung

- **Tên nhánh:** `feature/d-overview-v5`.
- **Tên chức năng:** Bàn giao tích hợp phần D: XP, huy hiệu, phần thưởng, History/Home/Progress và UI Prototype V5.
- **Commit message:** `feat(overview): hoàn thiện phần D và giao diện prototype V5`.
- **Mô tả chức năng:** Gộp các chức năng bổ sung của 13 nhánh đã push trước đây cùng các chỉnh sửa hiện tại vào một nhánh/PR chung, theo yêu cầu bàn giao của Lead và Ngọc. Nhánh mới bắt đầu từ `origin/main` tại `e345705` (PR #39), không đưa lại lịch sử merge Data Contracts vào PR.
- **PR được thay thế về phạm vi:** #21, #22, #23, #24, #25, #26, #27, #28, #29, #30, #31, #32, #33. Báo cáo này không tự đóng/xóa các PR hoặc nhánh cũ.
- **Nhánh đích:** `main`; chỉ Lead review/approve/merge.

| PR cũ | Nhánh cũ | Nội dung trong bản gộp |
|---|---|---|
| #21 | `feature/d-restore-ai-tab` | Khôi phục tab Hỏi AI; Hồ sơ mở từ avatar Home. |
| #22 | `feature/d-exam-confirmation` | Đóng xác nhận khi Exam tự nộp và trước điều hướng kết quả. |
| #23 | `feature/d-badges-f36` | Điều kiện, tiến độ, tự ghi nhận và chống trao trùng F36. |
| #24 | `feature/d-period-progress` | XP tuần/tháng và so sánh kỳ trước, thống nhất Home/Progress. |
| #25 | `feature/d-history-attachments` | Thumbnail, phóng ảnh, PDF từng trang, lỗi tệp và fixture debug. |
| #26 | `feature/d-answer-review-time` | F31 đo nội dung câu trả lời cũ thực sự hiển thị. |
| #27 | `feature/d-insight-cache` | F32 lưu nhận xét theo tài khoản/kỳ và dùng cache offline. |
| #28 | `feature/d-chat-xp` | Nhãn XP Chat chỉ đọc ledger thực, không ghi cứng +5 XP. |
| #29 | `feature/d-review-xp-label` | Nhãn ôn tập theo ngày Việt Nam, không hứa XP đã nhận. |
| #30 | `feature/d-equip-rewards` | Nhận, chọn và áp dụng avatar/theme F35. |
| #31 | `feature/d-quiz-xp-settlement` | Nộp trắng chốt 0 XP; giữ luồng thử lại và chống cộng trùng. |
| #32 | `feature/d-reading-progress-baseline` | Kỳ chỉ đọc ôn vẫn có hoạt động; khôi phục đủ test DTO. |
| #33 | `feature/d-offline-resilience` | Kết quả/log đã commit không mất khi hẹn backup lỗi. |

Bổ sung trên chuỗi cũ: Home/History/Bookmark/Progress/Reward theo Prototype V5 và quy chuẩn font;
palette theme nối tới các màn dùng chung; giữ typography Chat của B sau PR #39.
Home đã bỏ hai nút Dịch thuật/Máy tính theo yêu cầu mới của Ngọc, giữ Hỏi AI/camera và hạn mức.
Chuông thông báo, bảng xếp hạng và đồng bộ server tiếp tục nằm ngoài phạm vi giai đoạn 1.

## 2. Các thay đổi trong code

Đường dẫn tính từ gốc repository. Các thay đổi trong Chat/Game/Profile chủ yếu là điểm giao
XP/F31/tệp đính kèm/avatar/theme; không đưa lại phiên bản cũ của chức năng A/B/C.
Danh mục dưới đây liệt kê toàn bộ 273 file trong bản bàn giao.

### 2.1. File được tạo mới (Create)

- `App_Ai_Study_Mentor/app/schemas/com.aistudymentor.data.local.AppDatabase/6.json`: Schema Room phục vụ xác minh migration giữ dữ liệu.
- `App_Ai_Study_Mentor/app/schemas/com.aistudymentor.data.local.AppDatabase/7.json`: Schema Room phục vụ xác minh migration giữ dữ liệu.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/AchievementRepositoryTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/AnswerReviewMigrationTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/AnswerReviewRepositoryTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/ChatXpReadIntegrationTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/HistoryAttachmentChatBindingTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/HistoryAttachmentRepositoryTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/HistoryAttachmentSampleSeederTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/HistoryAttachmentViewModelTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/PeriodStatisticsRepositoryTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/ProgressInsightCacheTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/ProgressInsightLiveTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/ProgressInsightMigrationTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/ProgressInsightPersistentViewModelTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/RewardAvatarRepositoryTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/RewardThemeRepositoryTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/RewardVerificationSeederTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/ui/chat/ChatXpBadgeBindingTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/ui/game/QuizPlayViewModelTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/ui/gamification/AchievementAdapterTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/ui/history/ConversationReviewViewModelTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/ui/theme/ThemePaletteTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/debug/java/com/aistudymentor/fakedata/HistoryAttachmentSampleSeeder.kt`: Dữ liệu mẫu debug, tách dữ liệu tài khoản thật.
- `App_Ai_Study_Mentor/app/src/debug/java/com/aistudymentor/fakedata/RewardVerificationSeeder.kt`: Dữ liệu mẫu debug, tách dữ liệu tài khoản thật.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/AnswerReviewMigration.kt`: Migration cộng thêm bảng/index, giữ dữ liệu cũ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/dao/AchievementQuizRow.kt`: Truy vấn Room cho huy hiệu, XP và thống kê phần D.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/dao/AnswerReviewDao.kt`: Truy vấn Room cho huy hiệu, XP và thống kê phần D.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/dao/ProgressInsightDao.kt`: Truy vấn Room cho huy hiệu, XP và thống kê phần D.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/entity/AnswerReviewIntervalEntity.kt`: Khai báo dữ liệu cục bộ và hợp đồng trường liên quan.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/entity/ProgressInsightEntity.kt`: Khai báo dữ liệu cục bộ và hợp đồng trường liên quan.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/ProgressInsightMigration.kt`: Migration cộng thêm bảng/index, giữ dữ liệu cũ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/seed/DefaultAchievementCatalog.kt`: Danh mục huy hiệu mặc định có kiểm soát.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/remote/dto/gamification/AchievementDto.kt`: Hợp đồng dữ liệu nghiệp vụ và số liệu tổng hợp.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/remote/dto/history/HistoryAttachmentPage.kt`: Hợp đồng dữ liệu nghiệp vụ và số liệu tổng hợp.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/remote/dto/progress/ProgressBaselineDto.kt`: Hợp đồng dữ liệu nghiệp vụ và số liệu tổng hợp.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/remote/dto/progress/StoredProgressInsightDto.kt`: Hợp đồng dữ liệu nghiệp vụ và số liệu tổng hợp.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/AchievementRepositoryImpl.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/AnswerReviewRepositoryImpl.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/HistoryAttachmentRepositoryImpl.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/IAchievementRepository.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/IAnswerReviewRepository.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/IChatXpRepository.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/IHistoryAttachmentRepository.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/IProgressInsightRepository.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/IRewardAvatarRepository.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/IRewardThemeRepository.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/ProgressInsightRepositoryImpl.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/RewardThemeRepositoryImpl.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/gamification/RewardAvatarImages.kt`: Hiển thị và thao tác huy hiệu, avatar/theme, phần thưởng.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/history/HistoryAttachmentDialog.kt`: Lịch sử, ôn tập, nhãn XP và trình xem tệp cục bộ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/history/HistoryAttachmentViewModel.kt`: Lịch sử, ôn tập, nhãn XP và trình xem tệp cục bộ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/history/ZoomableAttachmentView.kt`: Lịch sử, ôn tập, nhãn XP và trình xem tệp cục bộ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/progress/AnswerReviewObserver.kt`: Tiến độ V5, cache nhận xét và đo thời gian đọc F31.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/progress/AnswerReviewViewModel.kt`: Tiến độ V5, cache nhận xét và đo thời gian đọc F31.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/theme/RewardThemeStyles.kt`: Áp dụng palette theme theo lựa chọn phần thưởng.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/gamification/EquipAvatarUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/gamification/EquipThemeUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/gamification/GetAchievementsUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/gamification/GetEquippedAvatarUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/gamification/GetEquippedThemeUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/gamification/ObserveChatXpUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/history/ObserveConversationReviewStatusUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/history/ReadHistoryAttachmentUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/history/ReviewDayChanges.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/progress/ObserveSavedInsightsUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/progress/OpenAnswerReviewUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/progress/RecordAnswerReviewUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/progress/SaveInsightsUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/utils/Achievement.kt`: Hàm thuần và hỗ trợ tính toán/lưu lựa chọn phần D.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/utils/AnswerReviewTimer.kt`: Hàm thuần và hỗ trợ tính toán/lưu lựa chọn phần D.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/utils/RewardAvatar.kt`: Hàm thuần và hỗ trợ tính toán/lưu lựa chọn phần D.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/utils/RewardTheme.kt`: Áp dụng palette theme theo lựa chọn phần thưởng.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/utils/ThemeColors.kt`: Áp dụng palette theme theo lựa chọn phần thưởng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_d_v5_xp.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_d_globe.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_d_moon.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/dialog_history_attachment.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/values-night/themes_rewards.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/values/attrs_reward_theme.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/values/strings_chat_xp.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/values/strings_history_attachment.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/values/strings_part_d_v5.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/values/themes_rewards.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/test/java/com/aistudymentor/data/remote/dto/progress/ProgressBaselineDtoTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/test/java/com/aistudymentor/usecase/gamification/EquipAvatarUseCaseTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/test/java/com/aistudymentor/usecase/gamification/GetAchievementsUseCaseTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/test/java/com/aistudymentor/usecase/gamification/ObserveChatXpUseCaseTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/test/java/com/aistudymentor/usecase/gamification/ThemeUseCasesTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/test/java/com/aistudymentor/usecase/progress/PeriodComparisonTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/test/java/com/aistudymentor/utils/AchievementTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/test/java/com/aistudymentor/utils/AnswerReviewTimerTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `document/commit_reports/Part_D_Overview_V5.md`: Báo cáo PR chung theo README mục 5.4.
- `document/project_structure/Part_D_Ap_Dung_Phan_Thuong_F35.md`: Tài liệu hợp đồng/phạm vi và cách xác minh phần D.
- `document/project_structure/Part_D_Huy_Hieu_Thanh_Tich.md`: Tài liệu hợp đồng/phạm vi và cách xác minh phần D.
- `document/project_structure/Part_D_Nhan_Xet_AI_F32.md`: Tài liệu hợp đồng/phạm vi và cách xác minh phần D.
- `document/project_structure/Part_D_Tep_Dinh_Kem_History.md`: Tài liệu hợp đồng/phạm vi và cách xác minh phần D.
- `document/project_structure/Part_D_Thoi_Gian_On_Tap_F31.md`: Tài liệu hợp đồng/phạm vi và cách xác minh phần D.
- `document/project_structure/Part_D_XP_Theo_Ky_Va_So_Sanh.md`: Tài liệu hợp đồng/phạm vi và cách xác minh phần D.
- `document/prototype/AI_Study_Mentor_Prototype_V5_Brand_Colors.html`: Prototype V5 làm nguồn đối chiếu giao diện phần D.

### 2.2. File được chỉnh sửa (Modify)

- `App_Ai_Study_Mentor/app/build.gradle.kts`: Bản kiểm tra riêng và tài nguyên test migration.
- `App_Ai_Study_Mentor/app/src/androidTest/java/com/aistudymentor/data/repository/HomeSummaryIntegrationTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/debug/java/com/aistudymentor/fakedata/FakeDataSeeder.kt`: Dữ liệu mẫu debug, tách dữ liệu tài khoản thật.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/AppDatabase.kt`: Đăng ký schema 7 và chuỗi migration 5→6→7.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/dao/AttemptDao.kt`: Truy vấn Room cho huy hiệu, XP và thống kê phần D.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/dao/ConversationDao.kt`: Truy vấn Room cho huy hiệu, XP và thống kê phần D.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/dao/GamificationDao.kt`: Truy vấn Room cho huy hiệu, XP và thống kê phần D.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/dao/ProfileDao.kt`: Truy vấn Room cho huy hiệu, XP và thống kê phần D.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/local/entity/ProfileEntity.kt`: Khai báo dữ liệu cục bộ và hợp đồng trường liên quan.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/remote/dto/gamification/XpStatusDto.kt`: Hợp đồng dữ liệu nghiệp vụ và số liệu tổng hợp.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/remote/dto/progress/ProgressSummaryDto.kt`: Hợp đồng dữ liệu nghiệp vụ và số liệu tổng hợp.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/AiRepositoryImpl.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/GamificationRepositoryImpl.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/IGameRepository.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/IProgressRepository.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/ProgressRepositoryImpl.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/data/repository/RewardCatalogTransactions.kt`: Đọc/ghi nghiệp vụ qua Room, bảo đảm lỗi và transaction.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/di/AppModule.kt`: Binding Hilt cho DAO/repository phần D.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/di/RepositoryModule.kt`: Binding Hilt cho DAO/repository phần D.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/MainActivity.kt`: Điều hướng Hỏi AI, theme và theo dõi thành tích.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/MainViewModel.kt`: Điều hướng Hỏi AI, theme và theo dõi thành tích.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/chat/AiThinkingDotsView.kt`: Nối XP thực, F31, xem tệp và màu theme; giữ luồng B.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/chat/ChatFragment.kt`: Nối XP thực, F31, xem tệp và màu theme; giữ luồng B.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/chat/ChatViewModel.kt`: Nối XP thực, F31, xem tệp và màu theme; giữ luồng B.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/chat/MessageAdapter.kt`: Nối XP thực, F31, xem tệp và màu theme; giữ luồng B.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/chat/PracticePlayFragment.kt`: Nối XP thực, F31, xem tệp và màu theme; giữ luồng B.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/chat/PracticeSetupDialog.kt`: Nối XP thực, F31, xem tệp và màu theme; giữ luồng B.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/chat/ShimmerTextView.kt`: Nối XP thực, F31, xem tệp và màu theme; giữ luồng B.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/game/GameUi.kt`: Điểm giao Exam/XP và màu theme; giữ luật Game của C.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/game/QuizPlayFragment.kt`: Điểm giao Exam/XP và màu theme; giữ luật Game của C.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/game/QuizPlayViewModel.kt`: Điểm giao Exam/XP và màu theme; giữ luật Game của C.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/gamification/RewardAdapter.kt`: Hiển thị và thao tác huy hiệu, avatar/theme, phần thưởng.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/gamification/RewardFragment.kt`: Hiển thị và thao tác huy hiệu, avatar/theme, phần thưởng.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/gamification/RewardHeaderAdapter.kt`: Hiển thị và thao tác huy hiệu, avatar/theme, phần thưởng.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/gamification/RewardViewModel.kt`: Hiển thị và thao tác huy hiệu, avatar/theme, phần thưởng.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/history/BookmarkFragment.kt`: Lịch sử, ôn tập, nhãn XP và trình xem tệp cục bộ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/history/ConversationReviewFragment.kt`: Lịch sử, ôn tập, nhãn XP và trình xem tệp cục bộ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/history/ConversationReviewViewModel.kt`: Lịch sử, ôn tập, nhãn XP và trình xem tệp cục bộ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/history/HistoryAdapter.kt`: Lịch sử, ôn tập, nhãn XP và trình xem tệp cục bộ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/history/HistoryFragment.kt`: Lịch sử, ôn tập, nhãn XP và trình xem tệp cục bộ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/history/HistoryMarkdown.kt`: Lịch sử, ôn tập, nhãn XP và trình xem tệp cục bộ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/history/HistoryMessageAdapter.kt`: Lịch sử, ôn tập, nhãn XP và trình xem tệp cục bộ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/history/HistoryUi.kt`: Lịch sử, ôn tập, nhãn XP và trình xem tệp cục bộ.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/home/HomeFragment.kt`: Home V5, XP tuần và bỏ lối tắt Dịch thuật/Máy tính.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/home/HomeViewModel.kt`: Home V5, XP tuần và bỏ lối tắt Dịch thuật/Máy tính.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/profile/ProfileFragment.kt`: Đồng bộ avatar đã trang bị với hồ sơ của A.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/profile/ProfileViewModel.kt`: Đồng bộ avatar đã trang bị với hồ sơ của A.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/progress/ProgressFragment.kt`: Tiến độ V5, cache nhận xét và đo thời gian đọc F31.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/ui/progress/ProgressViewModel.kt`: Tiến độ V5, cache nhận xét và đo thời gian đọc F31.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/game/SubmitQuizUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/gamification/GetRewardsUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/history/ObserveBookmarkReviewStatusUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/progress/GetInsightsUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/progress/GetProgressSummaryUseCase.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/progress/ProgressInsight.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/usecase/progress/ProgressPeriod.kt`: Điều phối nghiệp vụ phần D qua interface repository.
- `App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor/utils/SecureStorage.kt`: Hàm thuần và hỗ trợ tính toán/lưu lựa chọn phần D.
- `App_Ai_Study_Mentor/app/src/main/res/color/d_period_background.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/color/history_search_stroke.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/color/history_tab_text.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/color/selector_button_primary.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/color/selector_input_stroke.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_ai_dot.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_bubble_user_pending.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_bubble_user.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_card_dashed.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_card_flat.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_card.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_chip_selected.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_chip_unselected.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_composer_btn.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_composer_input.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_composer_send.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_dialog.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_hbtn.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_ico_surface.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_ico_teal.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_opt_selected.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_opt_unselected.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_sheet.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_step_num.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_suggest_item.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_tag_muted.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_tag_teal.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_textarea.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_upload_attached.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_chat_upload_dashed.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_d_avatar.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_d_xp.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_divider.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_game_nav_cell.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_history_tab.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_history_tabs.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_ico.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_icon_button.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_progress_ai_icon.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_result_emblem_glow.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_result_emblem_ring.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_result_score_ring.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/bg_tag.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_attach.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_back.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_book.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_bookmark.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_camera.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_chevron_right.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_clock.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_close.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_cloud.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_edit.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_flag.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_image.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_info.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_list.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_minus.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_plus.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_send.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_sparkle.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_chat_wand.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_d_astronaut.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_d_award.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_d_owl.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_history_download.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_history_search.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/drawable/ic_result_rise.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/activity_main.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/dialog_attachment_sheet.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/dialog_create_game.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/dialog_duplicate_question.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/dialog_practice_setup.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/fragment_bookmark.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/fragment_chat.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/fragment_conversation_review.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/fragment_history.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/fragment_home.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/fragment_practice_play.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/fragment_profile.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/fragment_progress.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/fragment_quiz_play.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/fragment_quiz_result.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/fragment_reward.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/fragment_stage_list.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/item_game.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/item_history_message.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/item_history_subject.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/item_history.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/item_message_ai.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/item_message_user.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/item_progress_subject.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/item_reward_header.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/item_reward_section.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/item_reward.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/item_stage.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/view_home_usage.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/layout/view_progress_insights.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/menu/bottom_nav_menu.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/values-night/colors.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/values/colors_game.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/values/colors.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/values/strings_part_d.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/values/strings.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/values/styles_game.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/values/styles_part_d.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/values/styles.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/main/res/values/themes.xml`: Tài nguyên UI V5, typography và màu theme tương ứng.
- `App_Ai_Study_Mentor/app/src/test/java/com/aistudymentor/MainViewModelTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/test/java/com/aistudymentor/usecase/game/SubmitQuizUseCaseTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/test/java/com/aistudymentor/usecase/gamification/RewardUseCasesTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/test/java/com/aistudymentor/usecase/history/HistoryUseCasesTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/app/src/test/java/com/aistudymentor/usecase/progress/GetInsightsUseCaseTest.kt`: Kiểm thử và hồi quy logic/tích hợp liên quan.
- `App_Ai_Study_Mentor/README.md`: Hướng dẫn chạy, phạm vi bàn giao và quy ước PR gộp.
- `document/project_structure/06_Cau_Truc_Android_MVVM.md`: Tài liệu hợp đồng/phạm vi và cách xác minh phần D.
- `document/project_structure/09_Phan_Cong_Android.md`: Tài liệu hợp đồng/phạm vi và cách xác minh phần D.

### 2.3. File bị xóa (Delete)

- Không xóa file nguồn. Hai nút Home và listener tương ứng được gỡ trong file hiện có.
- Không phục hồi tài nguyên Auth cũ đã bị main thay thế và không còn được tham chiếu.

## 3. Thay đổi Database

- **Có tác động đến Database:** Có.
- **Đề xuất thay đổi:**
  - Thêm bảng: `answer_review_intervals` (F31, migration 5→6), `progress_insight_cache` (F32, migration 6→7).
  - Sửa bảng: Không thay cấu trúc/cột của 17 bảng gốc.
  - Xóa bảng: Không.
  - Thay đổi cấu trúc cột: Không thay cột của bảng cũ; cột/chỉ mục bảng mới theo Entity và schema 6/7.
- **Ghi chú:**
  - Room version 7, đăng ký chuỗi 5→6→7; kiểm thử nâng cấp SQLCipher giữ dữ liệu cũ.
  - Theo xác nhận của Ngọc trong phiên làm việc, Hieu đã duyệt cả hai migration trước khi push.
  - Hai bảng phục vụ cục bộ, không bổ sung API/Outbox/server giả cho dữ liệu F31/F32.
  - Dữ liệu đọc/cache chỉ có từ phiên bản hỗ trợ, không chuyển thời gian làm lại quiz thành thời gian đọc.

## 4. Kiểm tra trước khi Push

- [x] Đã kiểm tra code và các thay đổi, đối chiếu nội dung chuỗi 13 nhánh cũ.
- [x] Đã kiểm tra chức năng hoạt động.
- [x] Đã xử lý các xung đột; không còn file unmerged.
- [x] Đã tiến hành đồng bộ nhánh gốc vào nhánh hiện tại: tạo từ `origin/main e345705`, chạy `git merge origin/main`.
- [x] Đã kiểm tra đồng bộ main thành công và giữ code mới của A/B/C.
- [x] Đã Commit các thay đổi theo message ở Mục 1.

Bằng chứng kiểm tra ngày 20/11/2026:

- `:app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest -Pf35Verification=true`: BUILD SUCCESSFUL.
- Chạy lại unit test sau khi phục hồi `ProgressBaselineDtoTest`, gồm kỳ chỉ đọc ôn và kỳ rỗng.
- OPPO CPH2531: **OK (182 tests)** trong 29 lớp hồi quy phần D; không chọn LiveTest gọi AI thật.
- Cài cập nhật bằng `adb install -r -t` trên `com.aistudymentor.f35check`; giữ app chính và dữ liệu của nó.
- Kiểm tra UI trong cùng phiên: lọc Toán, Bookmark/ôn tập, PDF 2 trang và khóa nút ở trang cuối;
  hoàn tất ôn cộng đúng 2 XP, Home/Progress cùng 2.002 XP, nhãn chuyển Đã ôn hôm nay/Tiếp tục ôn tập;
  đổi Tuần/Tháng, thống kê dạng câu, mở Reward từ Progress, nhận/dùng avatar và cập nhật avatar Home.
- Home sau khi gỡ hai nút đã build/cài/xem lại trên OPPO; hạn mức nằm ngay dưới Hỏi AI/camera.
- `git diff --cached --check` đạt; không stage khóa, file cấu hình riêng, APK/build hoặc thư mục worktree.

Giới hạn xác minh:

- F32 đã kiểm thử cache/quota/owner và điều phối bằng dữ liệu/provider kiểm thử; **chưa kiểm chứng gọi AI thật** theo yêu cầu bỏ qua của Ngọc.
- Không coi toàn bộ ứng dụng/Auth/AI/server đã được nghiệm thu bởi bộ test phần D.
- Khả năng đọc offline được kiểm tra ở tầng Room/cache; lượt kiểm tra UI này không bật chế độ máy bay trên điện thoại.
- Thời gian F31 đo nội dung hiển thị khi tương tác, không khẳng định người học đã hiểu; kill đột ngột có thể mất phần chưa flush.
- Theme là lựa chọn cục bộ giai đoạn 1; chưa có đồng bộ lựa chọn theme giữa thiết bị.

## 5. Xác nhận Push

- **Đã Merge trước khi Push:** Có — nhánh chung được đồng bộ từ `origin/main` mới nhất; không merge ngược vào main.
- **Đã kiểm tra sau Merge:** Có — build, unit test, 182 test OPPO và UI như Mục 4.
- **Đã Push lên Remote:** Có — chỉ nhánh `feature/d-overview-v5`, báo cáo được phát hành cùng commit chức năng.

**Ghi chú:**
- Một nhánh và một PR chung; không yêu cầu Lead merge lẻ 13 nhánh cũ.
- Nhánh cũ và stash sao lưu được giữ làm dự phòng, không force-push hoặc xóa lịch sử.
- Các báo cáo lẻ lịch sử, thư mục `.worktrees/`, chỉnh sửa Requirement riêng của người dùng và tài nguyên Auth cũ không dùng không nằm trong commit này.
- Lead quyết định review/merge vào main; báo cáo không xác nhận đã merge.
