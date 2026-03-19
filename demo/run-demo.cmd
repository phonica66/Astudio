@echo off
setlocal EnableExtensions EnableDelayedExpansion

rem Quick launcher for project defense/demo on Windows.
rem Uses Maven Wrapper so Maven installation is not required.
rem Optional: place portable JDK 17 to .\jdk (next to this script).

set "SCRIPT_DIR=%~dp0"
set "BUNDLED_JAVA=%SCRIPT_DIR%jdk\bin\java.exe"
set "USE_BUNDLED="

if exist "%BUNDLED_JAVA%" (
  set "USE_BUNDLED=1"
)

if defined USE_BUNDLED (
  set "JAVA_HOME=%SCRIPT_DIR%jdk"
  set "Path=%JAVA_HOME%\bin;%Path%"
  set "JAVA_EXE=%BUNDLED_JAVA%"
) else (
  where java >nul 2>nul
  if errorlevel 1 (
    echo [ERROR] Java not found in PATH.
    echo Install JDK 17 or copy portable JDK into demo\jdk.
    exit /b 1
  )
  set "JAVA_EXE=java"
)

set "JAVA_LINE="
for /f "delims=" %%i in ('"%JAVA_EXE%" -version 2^>^&1') do (
  set "JAVA_LINE=%%i"
  goto :got_java_line
)

:got_java_line
if not defined JAVA_LINE (
  echo [ERROR] Could not detect Java version.
  echo Install JDK 17 or copy portable JDK into demo\jdk.
  exit /b 1
)

set "JAVA_VERSION_RAW="
for /f "tokens=3" %%v in ("!JAVA_LINE!") do set "JAVA_VERSION_RAW=%%~v"

if not defined JAVA_VERSION_RAW (
  echo [ERROR] Could not parse Java version.
  echo Current output: !JAVA_LINE!
  exit /b 1
)

set "JAVA_MAJOR="
for /f "tokens=1,2 delims=." %%a in ("!JAVA_VERSION_RAW!") do (
  if "%%a"=="1" (
    set "JAVA_MAJOR=%%b"
  ) else (
    set "JAVA_MAJOR=%%a"
  )
)

if not defined JAVA_MAJOR (
  echo [ERROR] Could not detect Java major version.
  echo Current output: !JAVA_LINE!
  exit /b 1
)

echo Detected Java: !JAVA_LINE!
if !JAVA_MAJOR! LSS 17 (
  echo [ERROR] Project requires Java 17+.
  echo Current Java version is !JAVA_VERSION_RAW!.
  echo.
  echo Fix options:
  echo 1. Install JDK 17+ and set JAVA_HOME/Path.
  echo 2. Copy portable JDK 17+ into demo\jdk.
  exit /b 1
)

if "%ASTUDIO_DB_URL%"=="" set "ASTUDIO_DB_URL=jdbc:postgresql://localhost:5432/Astudio"
if "%ASTUDIO_DB_USER%"=="" set "ASTUDIO_DB_USER=postgres"
if "%ASTUDIO_DB_PASSWORD%"=="" (
  echo [WARN] ASTUDIO_DB_PASSWORD is empty. If DB has password, set it before start.
)

echo Running Astudio...
call "%~dp0mvnw.cmd" -f "%~dp0pom.xml" javafx:run
set "EXIT_CODE=%ERRORLEVEL%"
if not "%EXIT_CODE%"=="0" (
  echo [ERROR] Application failed to start. Exit code: %EXIT_CODE%
)
exit /b %EXIT_CODE%
