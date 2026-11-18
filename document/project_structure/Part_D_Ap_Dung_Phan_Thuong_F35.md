# PHẦN D — ÁP DỤNG PHẦN THƯỞNG F35

## Phạm vi

Theo README mục 3.7 và prototype m-level: nhận thưởng và áp dụng là hai thao tác riêng.
Chỉ avatar/theme đã claimed và mã được app hỗ trợ mới có Dùng/Đang dùng.
Avatar lưu users.url_avt + version/Outbox; theme là preference mã hóa cục bộ theo user_uid.
Lựa chọn cần giữ qua mở lại app và recreate/đổi cấu hình. Không cộng XP khi nhận/dùng.
Chưa backup theme/URI avatar lên server hoặc khôi phục trên thiết bị khác.

## Bản kiểm tra riêng

Trong App_Ai_Study_Mentor, bật opt-in khi build:

```text
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest "-Pf35Verification=true"
```

Windows dùng gradlew.bat với JDK của Android Studio. Không ghi property này vào gradle.properties dùng chung.

- Package kiểm tra: com.aistudymentor.f35check; app thường vẫn com.aistudymentor.
- Chỉ debug; ép USE_FAKE_DATA=true và để trống khóa AI trong APK kiểm tra.
- RewardVerificationSeeder chỉ chạy khi cả cờ F35_VERIFICATION, package riêng và FakeAccount.USER_UID đúng.
- Dùng LevelCalculator để lấy mốc cấp cao nhất của danh mục mặc định, kể cả cấp vượt mốc cấu hình cuối.
  Fixture thêm một ledger XP mẫu có UID marker ổn định và cập nhật cache XP/level của hồ sơ.
- Repository thật tự mở thưởng; fixture không ghi claimed hoặc lựa chọn avatar/theme.
  Nhận và áp dụng phải thực hiện bằng UI thật.
- Fixture không xếp Outbox; thao tác nhận/dùng sau đó vẫn ghi theo repository thật trên DB bản thử.
- Marker ngăn nạp lại; mở lại app không tăng XP, nhận hộ hoặc xóa lựa chọn đang dùng.
- Constructor FakeDataSeeder(db) của test cũ không tự bật fixture F35.
- Build không có property thì cờ false, package và dữ liệu demo thường giữ nguyên.
- Không thêm dependency hoặc thay schema/version DB.

Không cài APK com.aistudymentor của bản cũ schema 5 lên app chính đang dùng schema 7.
Cài đè APK kiểm tra cùng package bằng adb install -r -t; không dùng uninstall/clear app chính.

## Kiểm thử tự động

- RewardAvatarRepositoryTest: quyền sở hữu, lưu/reset, idempotence, rollback và đổi tài khoản.
- RewardThemeRepositoryTest: lưu/khôi phục, lỗi/thử lại, quyền, cấu hình đổi, không ghi Room.
- ThemePaletteTest: ba theme và hai chế độ sáng/tối, màu và inflate layout.
- RewardVerificationSeederTest: cờ/package/user guard; cấp 6 và mở thưởng qua repository thật;
  gọi lại sau nhận/dùng không thay avatar, theme, profile, XP hoặc Outbox.
- Chạy cùng ProgressSampleSeederTest để giữ hành vi fixture/test khởi tạo cũ.

Các test dùng DB riêng trong bộ nhớ; không đọc DB app chính và không gọi AI.

## Kết quả xác minh ngày 18/11/2026

Thiết bị OPPO CPH2531. Tài khoản FakeAccount, DB của package f35check;
dùng UI và repository thật, không gọi AI hoặc sửa DB app chính.

- Build opt-in: assembleDebug, testDebugUnitTest, assembleDebugAndroidTest — BUILD SUCCESSFUL.
- Build thường không có property: assembleDebug, testDebugUnitTest — BUILD SUCCESSFUL.
  Không cài APK thường lên app chính.
- Instrumentation: **OK (29 tests)**: avatar 8, theme 10, palette 3, fixture F35 3,
  ProgressSampleSeeder 5. Đã chạy lại sau sửa khởi động.
- [x] Cú mèo và Phi hành gia: Nhận → Dùng → Đang dùng; chỉ một avatar được dùng.
  Cú mèo cập nhật Home/Hồ sơ; Phi hành gia khôi phục ở Home/header Reward sau mở lại.
- [x] Đại dương xanh biển, Thiên hà tím: Nhận → Dùng → Đang dùng; chỉ một theme được dùng.
  Nhận không tự áp dụng; đổi theme vẫn ở Reward.
- [x] Xoay ngang rồi dọc: giữ Reward, avatar/theme và XP. Đã trả cài đặt xoay máy về giá trị ban đầu.
- [x] Mở lại app giữ Phi hành gia/Thiên hà, XP 2.000/cấp 6; marker không nạp thêm.
- [x] Dùng avatar/giao diện mặc định: trở về hình mặc định và palette xanh ngọc;
  vẫn ở Reward, 4 thưởng đã nhận, cả hai avatar/theme lại có Dùng. Home vẫn 2.000 XP/cấp 6.

## Lỗi khởi động đã sửa

Trước sửa: mở lại app có theme Thiên hà đã lưu, Home có trong cây view nhưng splash vẫn che màn.
Logcat lặp cancelAndRedraw ở điều kiện giữ SplashScreen.

MainActivity hiện chờ theme đầu tiên để setTheme trước khi tạo content và nav;
theme có sẵn qua recreate/xoay máy thì tạo container ngay. Chỉ các lần đổi sau mới recreate.
Điều kiện giữ splash là nav graph chưa sẵn sàng, tránh phụ thuộc mismatch theme ở frame đầu.
Sau sửa, khởi động lại hiện đúng Home tím/Phi hành gia, xoay vẫn giữ Reward,
reset về mặc định vẫn giữ màn. Luồng auth/deep link tiếp tục dùng MainViewModel hiện có.

## Giới hạn

- UI thử thủ công ở chế độ sáng; palette sáng/tối có test tự động, chưa thử mọi màn thủ công ở chế độ tối.
- Chưa xác minh nhận/dùng với Supabase thật; fixture không chứng minh đồng bộ server hoặc nhiều thiết bị.
- Theme vẫn là preference cục bộ theo user; backup/khôi phục khi đổi máy thuộc F46.
- Đây là thay đổi F35 không thêm schema/dependency; migration F31/F32 có sẵn là phạm vi riêng,
  vẫn cần A/Hieu review trước đợt Git sau.
- Chưa commit/push/merge hoặc đổi nhánh trong bước này.
