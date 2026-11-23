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

Server (`Server_Web_Ai_Study_Mentor`) đã có: đăng nhập Admin, trang **Thông báo** (tạo / sửa / xóa / gửi ngay / hẹn giờ),
`FcmPushSender` và job Hangfire gửi thông báo hẹn giờ mỗi phút.

> 📁 Các bước dưới đây làm ở **thư mục server `Server_Web_Ai_Study_Mentor/`**.

### 4.1 Lấy khóa service account (1 lần)

Firebase Console ⇒ ⚙️ **Project settings** ⇒ **Service accounts** ⇒ **Generate new private key** ⇒ file JSON.
Chép file vào **`Server_Web_Ai_Study_Mentor/firebaseFCM/PrivateKey/`** (thư mục có sẵn). Giữ bí mật, **không commit** —
`.gitignore` đã chặn mọi file trong thư mục này, `.csproj` không đưa nó vào bản build / publish.

### 4.2 Cấu hình server bằng User Secrets

**Cách nhanh:** chạy `Server_Web_Ai_Study_Mentor/chay_server_tunnel.ps1` — script tự đặt `Firebase:CredentialPath` theo file
khóa ở 4.1, và hỏi nhập 3 khóa còn lại nếu chưa có (chỉ hỏi lần đầu).

**Cách thủ công:** trong thư mục `Server_Web_Ai_Study_Mentor` chạy:

```powershell
dotnet user-secrets set "Firebase:CredentialPath" "<đường dẫn>\Server_Web_Ai_Study_Mentor\firebaseFCM\PrivateKey\<tên file khóa>.json"
dotnet user-secrets set "ConnectionStrings:SupabaseDb" "<chuỗi kết nối PostgreSQL của Supabase>"
dotnet user-secrets set "Supabase:Url" "https://<project>.supabase.co"
dotnet user-secrets set "Supabase:AnonKey" "<anon key>"
```

- Thiếu `Firebase:CredentialPath` ⇒ server vẫn chạy, nhưng thông báo cho máy có token giữ trạng thái "Đã lên lịch" (log cảnh báo).
- Thiếu `ConnectionStrings:SupabaseDb` ⇒ Hangfire không bật (không có gửi hẹn giờ).
- Hangfire tự tạo schema `hangfire` trong database ở lần chạy đầu.

### 4.3 Tạo tài khoản Admin

Đăng ký 1 tài khoản bình thường (app hoặc Supabase Dashboard ⇒ Authentication ⇒ Add user), rồi trong Supabase SQL Editor:

```sql
UPDATE users SET role = 'admin' WHERE email = '<email>';
```

### 4.4 Gửi thử

1. Chạy server ⇒ mở `http://localhost:5231/` ⇒ trang đăng nhập ⇒ đăng nhập bằng tài khoản Admin.
2. Trang **Thông báo** ⇒ **Tạo thông báo** ⇒ chọn loại, nhập tiêu đề, nội dung ⇒ **Gửi ngay** ⇒ **Tạo thông báo**.
3. Máy ảo (đã đăng nhập app bằng tài khoản học sinh, đã gửi token lên server) hiện thông báo.
4. Trang chi tiết hiện số người nhận / đã nhận / đã đọc. Thử **Lên lịch** vài phút sau ⇒ đến giờ máy nhận (job chạy mỗi phút).
5. Xem job: `http://localhost:5231/hangfire` (chỉ Admin).

### 4.5 Định dạng tin server gửi

Tin **chỉ có `data`** để app tự lọc theo công tắc và chọn đúng channel:

```json
{ "message": { "token": "<fcm token>", "data": { "title": "...", "body": "...", "type": "system" } } }
```

`type` phía server (ERD): `reminder` · `quiz` · `reward` · `streak` · `system`. App hiện hiểu `reminder` · `mistake` ·
`motivation` · `summary` · `system`; loại lạ app hiện bằng channel "Thông báo hệ thống". Nhóm cần chốt 1 danh sách (06 dòng 764 và 1154 đang khác nhau).
