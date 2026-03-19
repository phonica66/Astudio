@echo off
setlocal EnableExtensions EnableDelayedExpansion

rem Creates the Astudio database if it does not exist.
rem Table structure is created automatically by the app on first start.

set "DB_HOST=localhost"
set "DB_PORT=5432"
set "DB_NAME=Astudio"
set "DB_USER=postgres"

if not "%ASTUDIO_DB_USER%"=="" set "DB_USER=%ASTUDIO_DB_USER%"
if not "%ASTUDIO_DB_NAME%"=="" set "DB_NAME=%ASTUDIO_DB_NAME%"

set "PSQL_EXE="
where psql >nul 2>nul
if not errorlevel 1 (
  set "PSQL_EXE=psql"
  goto :psql_found
)

for /f "delims=" %%v in ('dir /b /ad "%ProgramFiles%\PostgreSQL" 2^>nul ^| sort /R') do (
  if exist "%ProgramFiles%\PostgreSQL\%%v\bin\psql.exe" (
    set "PSQL_EXE=%ProgramFiles%\PostgreSQL\%%v\bin\psql.exe"
    goto :psql_found
  )
)

:psql_found
if "%PSQL_EXE%"=="" (
  echo [ERROR] psql not found.
  echo Install PostgreSQL ^(with command-line tools^) or add psql to PATH.
  exit /b 1
)

if "%ASTUDIO_DB_PASSWORD%"=="" (
  echo [WARN] ASTUDIO_DB_PASSWORD is empty.
  echo If your PostgreSQL requires password, set it before this script:
  echo   set ASTUDIO_DB_PASSWORD=your_password
)

if not "%ASTUDIO_DB_PASSWORD%"=="" (
  set "PGPASSWORD=%ASTUDIO_DB_PASSWORD%"
)

echo Checking database "%DB_NAME%"...
set "DB_EXISTS="
for /f "delims=" %%i in ('"%PSQL_EXE%" -w -h "%DB_HOST%" -p "%DB_PORT%" -U "%DB_USER%" -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname=''%DB_NAME%'';" 2^>nul') do set "DB_EXISTS=%%i"

if "%DB_EXISTS%"=="1" (
  echo Database "%DB_NAME%" already exists.
) else (
  echo Creating database "%DB_NAME%"...
  "%PSQL_EXE%" -w -h "%DB_HOST%" -p "%DB_PORT%" -U "%DB_USER%" -d postgres -c "CREATE DATABASE \"%DB_NAME%\";"
  if errorlevel 1 (
    echo [ERROR] Failed to create database.
    echo Check PostgreSQL access and user permissions.
    exit /b 1
  )
  echo Database "%DB_NAME%" created.
)

if "%ASTUDIO_DB_URL%"=="" set "ASTUDIO_DB_URL=jdbc:postgresql://%DB_HOST%:%DB_PORT%/%DB_NAME%"
if "%ASTUDIO_DB_USER%"=="" set "ASTUDIO_DB_USER=%DB_USER%"

echo.
echo Next step:
echo   demo\run-demo.cmd
echo.
echo Current connection:
echo   ASTUDIO_DB_URL=%ASTUDIO_DB_URL%
echo   ASTUDIO_DB_USER=%ASTUDIO_DB_USER%
if "%ASTUDIO_DB_PASSWORD%"=="" (
  echo   ASTUDIO_DB_PASSWORD=^(empty^)
) else (
  echo   ASTUDIO_DB_PASSWORD=^(set^)
)

exit /b 0
