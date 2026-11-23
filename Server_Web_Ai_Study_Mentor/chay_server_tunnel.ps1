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

# 2b. User Secrets (HUONG_DAN_FIREBASE.md Mục 4.2) — chạy trong thư mục server
Push-Location $PSScriptRoot
$secrets = (dotnet user-secrets list 2>$null | Out-String)
# Firebase: tự trỏ tới file khóa trong firebaseFCM/PrivateKey (đặt file vào đó ở Mục 4.1)
$key = Get-ChildItem "$PSScriptRoot\firebaseFCM\PrivateKey" -Filter *.json -ErrorAction SilentlyContinue | Select-Object -First 1
if ($key) {
    if ($secrets -notmatch [regex]::Escape("Firebase:CredentialPath = $($key.FullName)")) {
        dotnet user-secrets set "Firebase:CredentialPath" $key.FullName | Out-Null
        Write-Host "Đã đặt Firebase:CredentialPath = $($key.Name)" -ForegroundColor Cyan
    }
} else {
    Write-Host "Chưa có file khóa Firebase trong firebaseFCM\PrivateKey ⇒ server chạy nhưng chưa gửi được push." -ForegroundColor Yellow
}
# 3 khóa còn lại: chưa có thì hỏi nhập 1 lần (Enter để bỏ qua)
foreach ($name in "ConnectionStrings:SupabaseDb", "Supabase:Url", "Supabase:AnonKey") {
    if ($secrets -notmatch "(?m)^$([regex]::Escape($name)) = ") {
        $value = Read-Host "Chưa có $name — nhập giá trị (Enter để bỏ qua)"
        if ($value) { dotnet user-secrets set $name $value | Out-Null }
    }
}
Pop-Location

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
