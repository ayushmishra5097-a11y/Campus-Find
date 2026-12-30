@echo off
setlocal
cd /d "%~dp0"

where mvn >nul 2>nul
if errorlevel 1 (
    echo Maven is required to run the one-time Neon migration.
    exit /b 1
)

call mvn -q -DskipTests package dependency:copy-dependencies -DoutputDirectory=target/dependency
if errorlevel 1 exit /b %ERRORLEVEL%

powershell -NoProfile -Command "$secure = Read-Host 'Enter the Neon connection URL (input is hidden)' -AsSecureString; $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure); try { $env:DATABASE_URL = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr); $env:APP_ENV = 'prod'; & java -cp 'target\classes;target\dependency\*' com.campusfind.Main --migrate-data; exit $LASTEXITCODE } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr); Remove-Item Env:DATABASE_URL -ErrorAction SilentlyContinue }"
exit /b %ERRORLEVEL%
