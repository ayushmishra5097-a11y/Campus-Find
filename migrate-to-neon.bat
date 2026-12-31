@echo off
setlocal
cd /d "%~dp0"

if defined DATABASE_URL (
    echo [CampusFind] DATABASE_URL inherited from the current terminal; value hidden.
) else (
    echo [CampusFind] DATABASE_URL is not inherited; secure input will be requested.
)

powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0migrate-to-neon.ps1"
exit /b %ERRORLEVEL%
