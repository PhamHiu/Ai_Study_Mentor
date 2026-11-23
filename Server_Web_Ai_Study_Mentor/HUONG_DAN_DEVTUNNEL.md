# Hướng dẫn Dev Tunnel cho server

## 1. Tạo và cấu hình tunnel (làm 1 lần)

```
winget install Microsoft.devtunnel
devtunnel user login -g -d                     # mở github.com/login/device, nhập mã hiện ra
devtunnel create aistudy --allow-anonymous
devtunnel port create aistudy -p 5231 --protocol http
devtunnel host aistudy                         # chạy thử để lấy URL
```

Lệnh `host` in ra URL dạng `https://xxxx-5231.asse.devtunnels.ms` ⇒ dán vào `App_Ai_Study_Mentor/local.properties`:

```
API_BASE_URL=https://xxxx-5231.asse.devtunnels.ms/
```

Rồi **Run** lại app trong Android Studio.

## 2. Cách dùng hằng ngày

**Cách nhanh (1 lệnh):** chạy script `Server_Web_Ai_Study_Mentor/chay_server_tunnel.ps1` — tự đăng nhập / tạo tunnel nếu chưa có, bật tunnel + server (`dotnet run`), Ctrl+C là tắt cả hai. Đứng ở thư mục gốc `Ai_Study_Mentor`:

```
powershell -ExecutionPolicy Bypass -File .\Server_Web_Ai_Study_Mentor\chay_server_tunnel.ps1
```

**Cách thủ công (khi cần bấm Run / debug trong IDE):**

1. Chạy server (Visual Studio/Rider).
2. Mở terminal: `devtunnel host aistudy` — để cửa sổ đó mở.

Sau đó mở app trên điện thoại ⇒ đồng bộ được ở mọi máy, mọi mạng.

- Kiểm tra nhanh: mở `https://xxxx-5231.asse.devtunnels.ms/api/v1/config` ⇒ thấy **401** là đã thông tới server.
- Xem request app gửi lên: `https://xxxx-5231-inspect.asse.devtunnels.ms`.
- Tắt tunnel/server ⇒ app vẫn chạy offline, bật lại sẽ tự đồng bộ.

## 3. Tạo lại khi quá 30 ngày không dùng

Tunnel tự bị xóa nếu 30 ngày không host. Làm lại:

```
devtunnel user login -g -d          # chỉ khi báo chưa đăng nhập
devtunnel create aistudy --allow-anonymous
devtunnel port create aistudy -p 5231 --protocol http
devtunnel host aistudy
```

URL mới sẽ **khác** ⇒ sửa lại `API_BASE_URL` trong `local.properties` rồi **Run** lại app.

> ⚠️ Không đưa URL tunnel lên git / chỗ công khai — ai có URL cũng vào được server.
