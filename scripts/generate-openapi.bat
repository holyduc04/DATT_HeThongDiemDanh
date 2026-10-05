@echo off
setlocal
cd /d "%~dp0\..\core-backend"
echo [INFO] Dang chay Maven de sinh OpenAPI spec...
call mvn test -Dtest=OpenApiGeneratorTest
if %ERRORLEVEL% NEQ 0 (
    echo [ERROR] Sinh OpenAPI that bai!
    exit /b %ERRORLEVEL%
)
echo [SUCCESS] Da sinh thanh cong openapi.json va openapi.yaml tai thu muc goc!
