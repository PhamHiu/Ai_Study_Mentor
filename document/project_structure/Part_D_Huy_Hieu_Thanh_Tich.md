# PHẦN D — HUY HIỆU THÀNH TÍCH F36

Phạm vi app độc lập theo 09: dữ liệu Room, không gọi AI/server để xét huy hiệu.
Các mốc Bậc thầy Toán, Cú đêm và Nhà thám hiểm được Ngọc xác nhận ngày 17/11/2026.
Tên và bố cục lấy từ prototype `m-level`; số đã đạt, tiến độ và trạng thái đều là dữ liệu thật.

## 1. Sáu điều kiện

| Mã reward_value | ID mặc định | Huy hiệu | Điều kiện |
|---|---:|---|---|
| badge_streak_7 | 3601 | Chuỗi 7 ngày | Chuỗi dài nhất đạt 7 ngày có XP. Dùng ngày ledger XP dương hợp lệ theo giờ Việt Nam và kỷ lục longest_streak đã lưu của hồ sơ, cùng ý nghĩa với Home. |
| badge_questions_100 | 3602 | 100 câu hỏi | Có 100 UID câu trả lời AI gốc khác nhau đã ghi XP CHAT dương. Không đếm câu chờ/lỗi, improve, XP 0 hoặc ledger trùng source_ref_uid khác chữ hoa/thường. |
| badge_perfect | 3603 | Điểm tuyệt đối | Có một quiz DONE với số câu > 0, trả lời đủ và đúng toàn bộ câu thuộc chính quiz. Không suy ra từ score cache, cờ XP hoặc dòng chỉ đánh dấu ghi nhớ. |
| badge_math_master | 3604 | Bậc thầy Toán | 10 quiz PRACTICE khác nhau có môn Toán ở hội thoại nguồn, đúng ít nhất 80% tổng số câu. Câu bỏ trống tính sai; không tính 10 lượt của cùng quiz. |
| badge_night_owl | 3605 | Cú đêm | Có XP dương từ 22:00 (bao gồm) đến trước 05:00, giờ Việt Nam. |
| badge_explorer | 3606 | Nhà thám hiểm | Có câu trả lời AI gốc đã ghi XP CHAT ở 5 nhãn môn khác nhau; bỏ null/rỗng/OTHER, gom alias phổ thông bằng parser nhãn của B và chuẩn hóa chữ hoa/khoảng trắng. |

Các query bỏ sự kiện tương lai. Nguồn XP hợp lệ là chat, practice, quiz, review, retake.
Điểm tuyệt đối và Bậc thầy Toán cho phép làm lại; không thay quy tắc F30 chỉ thống kê lượt DONE đầu tiên.
Bài DONE đang chờ chốt XP vẫn có thể chứng minh thành tích làm bài. Huy hiệu không cộng thêm XP.

Môn học của STANDARD/EXAM hiện không được lưu trong bảng games, nên không đoán từ topic.
Bậc thầy Toán chỉ tính PRACTICE có hội thoại nguồn còn lưu và nhãn được xác định là MATH.
Explorer dùng nhãn hiện có ở hội thoại. Nguồn đã xóa trước khi được ghi nhận có thể không còn đủ
dữ liệu để xét các điều kiện này; không tạo lại dữ liệu giả để bù. Huy hiệu đã ghi nhận không bị thu hồi.

## 2. Cấu trúc và lưu trữ

- `utils/Achievement.kt`: mã, ngưỡng, mô tả điều kiện và tính tiến độ thuần.
- `data/local/seed/DefaultAchievementCatalog.kt`: 6 dòng cấu hình sản phẩm; không chứa trạng thái đã đạt giả.
- Thêm query ở khối D của GamificationDao, ConversationDao và AttemptDao; không sửa query B/C.
- `AchievementQuizRow` là projection, `AchievementDto` là snapshot cho UseCase/UI.
- `IAchievementRepository` / `AchievementRepositoryImpl` xét snapshot trong một transaction.
- `GetAchievementsUseCase` cung cấp Flow; MainViewModel duy trì theo dõi trong phiên Activity.
  Lỗi DB/Outbox chờ thử lại; RewardViewModel vẫn có trạng thái lỗi và nút thử lại riêng.
- `RewardAdapter` gộp các badge vào nhóm Huy hiệu, hiển thị x/y, tiến độ và Đã đạt/Chưa đạt.
  Chạm thẻ để xem đủ điều kiện và thời điểm ghi nhận.

Không thêm bảng/cột/index/version hay dependency. Dùng `level_rewards`, `user_level_rewards`, `outbox` sẵn có.
Khi đủ điều kiện, tự ghi user_level_rewards ở trạng thái claimed và Outbox user_reward trong cùng transaction.
Nếu đã unclaimed thì giữ UID/unlocked_at, tăng row_version một lần khi chuyển claimed.
Nếu đã claimed thì giữ nguyên UID, thời điểm, version; progress hiển thị đủ ngưỡng kể cả nguồn bị xóa.
earnedAt là lúc app ghi nhận thành tích, không khẳng định là thời điểm sự kiện lịch sử xảy ra.
Lỗi Outbox rollback toàn bộ batch; lỗi hẹn sync sau commit không làm mất huy hiệu đã lưu.
Đăng xuất/đổi tài khoản vẫn theo quy trình A xóa Room; không lấy huy hiệu của tài khoản trước.

## 3. Danh mục và tương thích

- Giữ nguyên 5 phần thưởng cấp 2–6 và ID/value cũ. Huy hiệu Chăm chỉ (ID 3) vẫn theo cấp 4 và nhận như cũ.
- Bộ mặc định có thêm 6 thành tích, nên UI có 7 huy hiệu gồm 1 cũ + 6 mới. Không chép số 3/6 của HTML.
- Nâng cấp danh mục chỉ khi nhận diện đầy đủ 5 dòng mặc định theo ID/type/value/level, và mọi dòng đang có
  đều thuộc bộ mặc định hoặc bộ F36 tương ứng. Chỉ insert mục còn thiếu, không upsert metadata/trạng thái cũ.
- Catalog một phần, custom hoặc ID xung đột không được tự bổ sung/ghi đè.
  Catalog server có mã thành tích hợp lệ được dùng theo ID của chính server; mã trùng bị từ chối trước khi ghi.
- `RewardCatalogTransactions.unlockThroughLevel` bỏ qua 6 mã thành tích. `claimReward` không cho nhận tắt
  huy hiệu chưa đạt theo cấp; badge đã claimed vẫn trả kết quả cũ an toàn.
- GetRewardsUseCase bỏ các badge này khỏi collection theo cấp để không hiển thị trùng.
- Trước khi bật server sync, A/Hieu cần bảo đảm GET /config và bảng danh mục server có ID/value tương ứng
  hoặc có kế hoạch ánh xạ. Giai đoạn 1 chỉ xếp Outbox; không gửi các ID này đến server chưa có cấu hình.

## 4. Kiểm thử

- AchievementTest: ngưỡng, số âm/lớn, ngày trùng/đứt chuỗi/năm nhuận, mã/ID không trùng.
- GetAchievementsUseCaseTest và RewardUseCasesTest: Flow, lỗi/cancellation, không hiển thị hai lần.
- AchievementRepositoryTest: fixture Kotlin nạp bằng DAO thật vào Room in-memory, đủ các mốc trước/sau,
  99/100 câu, môn trùng/chuyên ngành, 7 ngày, 22:00/05:00 VN, nộp trắng/đáp án ngoại/quiz rỗng,
  làm lại/80%/10 quiz, lưu một lần, đồng thời với XP, rollback/thử lại, config/đổi tài khoản.
- AchievementAdapterTest: chuyển thẻ Chưa đạt → Đã đạt → thưởng theo cấp không sót nút/tiến độ;
  đếm đúng huy hiệu cũ và mới.
- Chạy cùng các test XP/reward/avatar/theme để giữ tương thích.

Build trong App_Ai_Study_Mentor:

```text
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest
```

Trên máy có dữ liệu demo, cài đè hai APK bằng adb install -r -t rồi chạy am instrument với
GamificationTestRunner và class test đã chọn. Không dùng uninstall/clear; không gọi AI trong test.
Không chạy connectedDebugAndroidTest nếu muốn tránh việc bộ chạy dọn APK sau test.

## 5. Kết quả xác minh ngày 17/11/2026

- assembleDebug, testDebugUnitTest và assembleDebugAndroidTest: BUILD SUCCESSFUL.
- OPPO CPH2531: OK (80 tests), gồm 19 test repository huy hiệu, 2 test adapter huy hiệu
  và hồi quy danh mục, XP, phần thưởng, avatar, theme. Test dùng Room in-memory riêng.
- Kiểm tra app: Home vẫn 117 XP/cấp 2. Nhóm Huy hiệu hiển thị 2/7;
  Điểm tuyệt đối và Cú đêm được ghi nhận từ dữ liệu đã lưu. Chuỗi 7 ngày 5/7,
  100 câu hỏi 4/100, Bậc thầy Toán 0/10, Nhà thám hiểm 3/5.
- Mở chi tiết Cú đêm thấy đầy đủ điều kiện giờ Việt Nam, tiến độ 1/1 và
  thời điểm ghi nhận 17:17 17/11/2026; đóng bình thường.
- Không bấm nhận thưởng, thêm XP hay gọi AI để kiểm tra. Luồng tự ghi nhận huy hiệu
  có tạo user_level_rewards và Outbox tương ứng; không thay đổi XP/profile/đáp án nguồn.
- Chưa commit hoặc push các thay đổi F36; không merge vào main.
