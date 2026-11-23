# Chạy server + Dev Tunnel cùng lúc ⇒ app trên điện thoại gọi server qua URL https cố định (không cần adb / IP LAN).
#
# Cách chạy (đứng ở đâu cũng được):
#   powershell -ExecutionPolicy Bypass -File <đường dẫn>\chay_server_tunnel.ps1 [-TunnelName ten-tunnel]
# Dừng: Ctrl+C ⇒ server tắt, tunnel tắt theo.
#
# Lần đầu: cài `winget install Microsoft.devtunnel`. Script tự đăng nhập (GitHub, mã thiết bị) và tự tạo tunnel nếu chưa có.
# Lấy URL ở cửa sổ tunnel ("Connect via browser: https://...") ⇒ đặt vào App_Ai_Study_Mentor/local.properties:
#   API_BASE_URL=https://<url>/      rồi build lại app.
# Tunnel bị xóa nếu 30 ngày không dùng ⇒ chạy lại script là tạo lại, nhưng URL MỚI ⇒ sửa lại API_BASE_URL.
# KHÔNG commit URL tunnel (ai có URL cũng vào được server).

param([string]$TunnelName = "aistudy")

$port = 5231   # trùng profile "http" trong Properties/launchSettings.json

# Tìm devtunnel.exe (PATH trước, không có thì tìm trong thư mục winget)
$devtunnel = (Get-Command devtunnel -ErrorAction SilentlyContinue).Source
if (-not $devtunnel) {
    $devtunnel = (Get-ChildItem "$env:LOCALAPPDATA\Microsoft\WinGet" -Recurse -Filter devtunnel.exe -ErrorAction SilentlyContinue |
        Select-Object -First 1).FullName
}
if (-not $devtunnel) { Write-Host "Không tìm thấy devtunnel — cài bằng: winget install Microsoft.devtunnel" -ForegroundColor Red; exit 1 }

# 1. Đăng nhập (nếu chưa)
if ((& $devtunnel user show | Out-String) -match "Not logged in") {
    & $devtunnel user login -g -d
    if ($LASTEXITCODE -ne 0) { Write-Host "Đăng nhập devtunnel thất bại." -ForegroundColor Red; exit 1 }
}

# 2. Tạo tunnel + cổng (nếu chưa có)
& $devtunnel show $TunnelName *> $null
if ($LASTEXITCODE -ne 0) {
    Write-Host "Chưa có tunnel '$TunnelName' ⇒ tạo mới..." -ForegroundColor Cyan
    & $devtunnel create $TunnelName --allow-anonymous
    if ($LASTEXITCODE -ne 0) { Write-Host "Tạo tunnel thất bại (tên có thể đã bị dùng) ⇒ chạy lại với -TunnelName <tên khác>." -ForegroundColor Red; exit 1 }
    & $devtunnel port create $TunnelName -p $port --protocol http
}

# 3. Bật tunnel ở cửa sổ riêng (xem URL / lỗi ở đó)
$tunnel = Start-Process $devtunnel -ArgumentList "host", $TunnelName -PassThru
Write-Host "Tunnel '$TunnelName' đang chạy — xem URL ở cửa sổ tunnel." -ForegroundColor Green

# 4. Chạy server (profile http ⇒ http://localhost:5231); Ctrl+C để dừng
try {
    Push-Location $PSScriptRoot
    dotnet run --launch-profile http
}
finally {
    Pop-Location
    if (-not $tunnel.HasExited) { Stop-Process -Id $tunnel.Id -Force }
    Write-Host "Đã tắt tunnel." -ForegroundColor Yellow
}
