@echo off
setlocal
cd /d "%~dp0"

set "JAVAC_BIN=javac"
if exist "C:\Program Files\Java\jdk-26.0.2\bin\javac.exe" (
    set "JAVAC_BIN=C:\Program Files\Java\jdk-26.0.2\bin\javac.exe"
) else if defined JAVA_HOME (
    if exist "%JAVA_HOME%\javac.exe" set "JAVAC_BIN=%JAVA_HOME%\javac.exe"
    if exist "%JAVA_HOME%\bin\javac.exe" set "JAVAC_BIN=%JAVA_HOME%\bin\javac.exe"
)

if not exist out mkdir out
powershell -NoProfile -Command "Get-ChildItem -Path 'src' -Filter '*.java' -Recurse | ForEach-Object { '\"' + ($_.FullName -replace '\\','/') + '\"' } | Set-Content -Path 'sources.txt' -Encoding ascii"

echo Compiling CampusFind Core Java sources...
"%JAVAC_BIN%" -encoding UTF-8 -d out @sources.txt
set "ERR=%ERRORLEVEL%"
del /q sources.txt 2>nul

if %ERR% neq 0 (
    echo [ERROR] Compilation failed!
    exit /b %ERR%
)

echo [OK] Compiled successfully into out\
exit /b 0
