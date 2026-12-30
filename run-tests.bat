@echo off
setlocal
cd /d "%~dp0"

call compile.bat
if %ERRORLEVEL% neq 0 exit /b %ERRORLEVEL%

if not exist test-out mkdir test-out
powershell -NoProfile -Command "Get-ChildItem -Path 'test' -Filter '*.java' -Recurse | ForEach-Object { '\"' + ($_.FullName -replace '\\','/') + '\"' } | Set-Content -Path 'test-sources.txt' -Encoding ascii"
javac -encoding UTF-8 -cp out -d test-out @test-sources.txt
set "ERR=%ERRORLEVEL%"
del /q test-sources.txt 2>nul
if %ERR% neq 0 exit /b %ERR%

java -cp "out;test-out" com.campusfind.CampusFindTestMain
