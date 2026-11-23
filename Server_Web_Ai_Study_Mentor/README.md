# AI Study Mentor — Server + Web Admin

ASP.NET Core MVC (.NET 10): Web Admin + Web API `/api/v1` (backup / cấu hình cho app Android).
Kiến trúc + hợp đồng API: `../document/project_structure/05_Cau_Truc_Backend_WebAdmin.md`.

## 1. Cần cài

- .NET SDK 10
- `dotnet-ef` (khi cần chạy migration): `dotnet tool install --global dotnet-ef`
- Dev Tunnels (khi chạy app trên điện thoại thật): `winget install Microsoft.devtunnel`

## 2. Cấu hình (làm 1 lần)

Khóa để **trống** trong `appsettings.json`, giá trị thật đặt bằng User Secrets (xin khóa qua kênh riêng — **không commit**).
Chạy trong thư mục này:

```
dotnet user-secrets set "ConnectionStrings:SupabaseDb" "<chuỗi kết nối PostgreSQL Supabase>"
dotnet user-secrets set "Supabase:Url" "https://<project>.supabase.co"
dotnet user-secrets set "Supabase:AnonKey" "<anon key>"
```

**Cơ sở dữ liệu mới** (DB đã dựng sẵn thì bỏ qua):

1. `dotnet ef database update` — tạo bảng theo `MentorDB/Migrations/`.
2. Chạy tay trong Supabase SQL Editor theo thứ tự: `MentorDB/Scripts/01_auth_user_trigger.sql` ⇒ `02_seed_data.sql` ⇒ `03_sync_seq.sql` ⇒ `04_security.sql` (chạy lại nhiều lần không sao).

## 3. Chạy server

| Cách | Lệnh | Dùng khi |
|---|---|---|
| Chỉ server | `dotnet run` (hoặc bấm Run trong Visual Studio / Rider) | App chạy trên emulator, hoặc cần debug |
| Server + tunnel | `powershell -ExecutionPolicy Bypass -File .\chay_server_tunnel.ps1` | App chạy trên điện thoại thật |

Server chạy ở `http://localhost:5231`. Kiểm tra nhanh: mở `http://localhost:5231/api/v1/config` ⇒ thấy **401** (chưa có token) là server đã chạy.

**Script `chay_server_tunnel.ps1`:** tự đăng nhập Dev Tunnels (GitHub, mã thiết bị) và tự tạo tunnel `aistudy` nếu chưa có, rồi bật tunnel + `dotnet run`. **Ctrl+C** ⇒ tắt cả hai.
Tên tunnel đã bị dùng ⇒ chạy với `-TunnelName <tên khác>`.

## 4. Nối app Android với server

Sửa `API_BASE_URL` trong `App_Ai_Study_Mentor/local.properties` rồi build lại app:

| App chạy trên | `API_BASE_URL` |
|---|---|
| Emulator | `http://10.0.2.2:5231/` |
| Điện thoại thật | URL tunnel, vd `https://xxxx-5231.asse.devtunnels.ms/` (xem ở cửa sổ tunnel, dòng `Connect via browser`) |

- URL tunnel **cố định** qua các lần chạy ⇒ chỉ đặt 1 lần.
- Tunnel bị xóa nếu **30 ngày không dùng** ⇒ chạy lại script là tạo lại, nhưng URL **mới** ⇒ sửa lại `API_BASE_URL`.
- **Không commit URL tunnel** — ai có URL cũng vào được server.

## 5. Test

- Test tay API: `Server_Web_Ai_Study_Mentor.http` (không commit token / mật khẩu thật).
- Test tự động: `dotnet test Server_Web_Ai_Study_Mentor.slnx` (project `../Server_Web_Ai_Study_Mentor.Tests/`, cần PostgreSQL cài trên máy + `ConnectionStrings:TestPostgresAdmin` trong User Secrets của project test).

## 6. Lỗi thường gặp

| Hiện tượng | Cách xử lý |
|---|---|
| `address already in use` / cổng 5231 bận | Đang có server khác chạy (IDE / terminal khác) ⇒ tắt nó trước |
| App báo không đồng bộ, logcat `Failed to connect to localhost:5231` | `API_BASE_URL` đang là `localhost` ⇒ đổi theo bảng Mục 4 |
| Gọi API trả 401 | Bình thường khi chưa gửi token; trong app ⇒ đăng nhập lại |
| Gọi qua URL tunnel không được | Kiểm tra cửa sổ tunnel còn chạy và báo `Ready to accept connections` |
