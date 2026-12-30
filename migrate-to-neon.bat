@echo off
setlocal
cd /d "%~dp0"

if not exist target\dependency mkdir target\dependency
if not exist target\dependency\postgresql-42.7.4.jar (
    curl.exe --fail --location --silent --show-error ^
      https://repo.maven.apache.org/maven2/org/postgresql/postgresql/42.7.4/postgresql-42.7.4.jar ^
      --output target\dependency\postgresql-42.7.4.jar
    if errorlevel 1 exit /b %ERRORLEVEL%
)

call compile.bat
if errorlevel 1 exit /b %ERRORLEVEL%

powershell -NoProfile -Command "$secure = Read-Host 'Enter the Neon connection URL (input is hidden)' -AsSecureString; $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure); try { $env:DATABASE_URL = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr); $env:APP_ENV = 'prod'; & java -cp 'out;target\dependency\postgresql-42.7.4.jar' com.campusfind.Main --migrate-data; exit $LASTEXITCODE } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr); Remove-Item Env:DATABASE_URL -ErrorAction SilentlyContinue }"
exit /b %ERRORLEVEL%
