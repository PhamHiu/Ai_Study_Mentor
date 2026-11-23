# Hướng dẫn cài Firebase (FCM) cho app

App đã có code nhận thông báo push: `AppFirebaseMessagingService` (`data/remote/integration/fcm/`) và
`NotificationHelper` (`notification/`). Chỉ cần thêm file `google-services.json` là chạy.

## 1. Tạo project Firebase (làm 1 lần cho cả nhóm)

1. Vào https://console.firebase.google.com ⇒ **Create a project** (hoặc **Add project**).
2. Đặt tên, ví dụ `ai-study-mentor` ⇒ có thể **tắt Google Analytics** (app không dùng) ⇒ **Create project**.
3. Trong trang project, bấm biểu tượng **Android** để thêm app:
   - **Android package name:** `com.aistudymentor` (phải đúng y hệt `applicationId` trong `app/build.gradle.kts`).
   - App nickname: tùy ý. SHA-1: bỏ trống (FCM không cần).
4. Bấm **Register app** ⇒ **Download google-services.json**.
5. Bỏ qua các bước "Add Firebase SDK" (app đã có sẵn) ⇒ **Continue to console**.

> Chỉ 1 người tạo project, sau đó gửi file `google-services.json` cho cả nhóm qua kênh riêng.

## 2. Đặt file vào app

- Chép `google-services.json` vào thư mục **`App_Ai_Study_Mentor/app/`** (cùng chỗ với `build.gradle.kts` của app).
- **Không commit** file này. Gradle tự bật plugin `google-services` khi thấy file (`app/build.gradle.kts`, dòng 15–18).
- Android Studio ⇒ **Sync Project with Gradle Files** ⇒ Run.

## 3. Gửi thử 1 thông báo

1. Chạy app trên máy ảo **có Google Play** (khi tạo emulator chọn image có biểu tượng Play Store) hoặc điện thoại thật.
2. Vào màn **Cá nhân** ⇒ bật công tắc **Thông báo** ⇒ cho phép quyền thông báo khi máy hỏi.
3. Lấy FCM token: Android Studio ⇒ **Logcat**, lọc tag `AppFcm` ⇒ dòng `FCM token: ...` (chỉ bản debug).
   Token chỉ in ở lần chạy đầu sau khi có `google-services.json` — không thấy thì gỡ app rồi cài lại.
4. Firebase Console ⇒ **Engage / Messaging** ⇒ **Create your first campaign** ⇒ **Firebase Notification messages**.
5. Nhập tiêu đề, nội dung ⇒ **Send test message** ⇒ dán token ⇒ **Test**.

Kết quả:
- App **đang ở nền / đã tắt**: Android tự hiện thông báo (channel "Thông báo hệ thống").
- App **đang mở**: `onMessageReceived` chạy, `NotificationHelper` hiện thông báo theo công tắc ở màn Cá nhân.

## 4. Server gửi thông báo (Web Admin)

Xem `Server_Web_Ai_Study_Mentor/HUONG_DAN_FIREBASE_SERVER.md` (khóa service account, User Secrets, tài khoản Admin, gửi thử, định dạng tin).
