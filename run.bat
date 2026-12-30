@echo off
setlocal
cd /d "%~dp0"

call compile.bat
if %ERRORLEVEL% neq 0 (
    pause
    exit /b %ERRORLEVEL%
)

set "JAVA_BIN=java"
if exist "C:\Program Files\Java\jdk-26.0.2\bin\java.exe" (
    set "JAVA_BIN=C:\Program Files\Java\jdk-26.0.2\bin\java.exe"
) else if defined JAVA_HOME (
    if exist "%JAVA_HOME%\java.exe" set "JAVA_BIN=%JAVA_HOME%\java.exe"
    if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_BIN=%JAVA_HOME%\bin\java.exe"
)

"%JAVA_BIN%" -cp out com.campusfind.Main 8080
pause
