# Script sinh tự động openapi.json và openapi.yaml từ Spring Boot backend
$ErrorActionPreference = "Stop"

$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Definition
$rootDir = (Resolve-Path "$scriptDir\..").Path
$backendDir = Join-Path $rootDir "core-backend"

Write-Host ">>> Đang chạy test sinh tài liệu OpenAPI từ core-backend..." -ForegroundColor Cyan
Push-Location $backendDir

try {
    mvn test -Dtest=OpenApiGeneratorTest
    if ($LASTEXITCODE -ne 0) {
        Write-Error "Sinh OpenAPI thất bại! Vui lòng kiểm tra log lỗi của Maven."
        exit $LASTEXITCODE
    }
    Write-Host ">>> Đã sinh thành công:" -ForegroundColor Green
    Write-Host " - $rootDir\openapi.json"
    Write-Host " - $rootDir\openapi.yaml"
}
finally {
    Pop-Location
}
