# Hướng dẫn Firebase (FCM) cho server — gửi thông báo từ Web Admin

Phần app (tạo project Firebase, `google-services.json`, gửi thử từ Firebase Console): `App_Ai_Study_Mentor/HUONG_DAN_FIREBASE.md`.

Server (`Server_Web_Ai_Study_Mentor`) đã có: đăng nhập Admin, trang **Thông báo** (tạo / sửa / xóa / gửi ngay / hẹn giờ),
`FcmPushSender` và job Hangfire gửi thông báo hẹn giờ mỗi phút.

## 1. Lấy khóa service account (1 lần)

Firebase Console ⇒ ⚙️ **Project settings** ⇒ **Service accounts** ⇒ **Generate new private key** ⇒ file JSON.
Chép file vào **`Server_Web_Ai_Study_Mentor/firebaseFCM/PrivateKey/`** (thư mục có sẵn trong repo).
Giữ bí mật, **không commit**: `.gitignore` đã chặn mọi file trong thư mục này (trừ `.gitkeep`) và `*firebase-adminsdk*.json`;
`.csproj` loại thư mục `firebaseFCM` khỏi bản build / publish.

## 2. Cấu hình server bằng User Secrets

Trong thư mục `Server_Web_Ai_Study_Mentor` chạy:

```powershell
dotnet user-secrets set "Firebase:CredentialPath" "<đường dẫn tuyệt đối>\Server_Web_Ai_Study_Mentor\firebaseFCM\PrivateKey\<tên file khóa>.json"
dotnet user-secrets set "ConnectionStrings:SupabaseDb" "<chuỗi kết nối PostgreSQL của Supabase>"
dotnet user-secrets set "Supabase:Url" "https://<project>.supabase.co"
dotnet user-secrets set "Supabase:AnonKey" "<anon key>"
```

- Thiếu `Firebase:CredentialPath` ⇒ server vẫn chạy, nhưng thông báo cho máy có token giữ trạng thái "Đã lên lịch" (log cảnh báo).
- Thiếu `ConnectionStrings:SupabaseDb` ⇒ Hangfire không bật (không có gửi hẹn giờ).
- Hangfire tự tạo schema `hangfire` trong database ở lần chạy đầu.

## 3. Tạo tài khoản Admin

Đăng ký 1 tài khoản bình thường (app hoặc Supabase Dashboard ⇒ Authentication ⇒ Add user), rồi trong Supabase SQL Editor:

```sql
UPDATE users SET role = 'admin' WHERE email = '<email>';
```

## 4. Gửi thử

1. Chạy server ⇒ mở `http://localhost:5231/` ⇒ trang đăng nhập ⇒ đăng nhập bằng tài khoản Admin.
2. Trang **Thông báo** ⇒ **Tạo thông báo** ⇒ chọn loại, nhập tiêu đề, nội dung ⇒ **Gửi ngay** ⇒ **Tạo thông báo**.
3. Máy ảo (đã đăng nhập app bằng tài khoản học sinh, đã gửi token lên server) hiện thông báo.
4. Trang chi tiết hiện số người nhận / đã nhận / đã đọc. Thử **Lên lịch** vài phút sau ⇒ đến giờ máy nhận (job chạy mỗi phút).
5. Xem job: `http://localhost:5231/hangfire` (chỉ Admin).

## 5. Định dạng tin server gửi

Tin **chỉ có `data`** để app tự lọc theo công tắc và chọn đúng channel:

```json
{ "message": { "token": "<fcm token>", "data": { "title": "...", "body": "...", "type": "system" } } }
```

`type` phía server (ERD): `reminder` · `quiz` · `reward` · `streak` · `system`. App hiện hiểu `reminder` · `mistake` ·
`motivation` · `summary` · `system`; loại lạ app hiện bằng channel "Thông báo hệ thống". Nhóm cần chốt 1 danh sách (06 dòng 764 và 1154 đang khác nhau).
