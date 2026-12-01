@echo off
rem Starts RentHub in Docker (D-66). Asks for the server, or takes it as the first argument:
rem   local   profile app from this working copy: http://localhost (STACK_URL overridden; HTTP_PORT from .env)
rem   global  profile tunnel from the latest origin/main, checked out into the .deploy\main worktree (never this
rem           working copy): https://NGROK_DOMAIN through ngrok (STACK_URL from .env)
rem Both use this folder's Compose project name, so the containers and volumes are the same ones; the other profile's
rem front door is stopped first, so only one runs at a time. Settings: .env (D-55).
setlocal
cd /d "%~dp0"

if not exist .env (
    echo .env not found in %CD%
    exit /b 1
)

set "PROJECT="
for /f "tokens=2" %%N in ('docker compose config 2^>nul ^| findstr /b "name:"') do set "PROJECT=%%N"
if not defined PROJECT (
    echo Cannot read the Compose project: is Docker running?
    exit /b 1
)

set "SERVER=%~1"
if "%SERVER%"=="" set /p "SERVER=Server (local / global): "

if /i "%SERVER%"=="local" goto local
if /i "%SERVER%"=="global" goto global
echo Unknown server "%SERVER%": use local or global.
exit /b 1

:local
set "HTTP_PORT="
for /f "usebackq eol=# tokens=1,* delims==" %%A in (".env") do if /i "%%A"=="HTTP_PORT" set "HTTP_PORT=%%B"
set "STACK_URL=http://localhost"
if defined HTTP_PORT if not "%HTTP_PORT%"=="80" set "STACK_URL=http://localhost:%HTTP_PORT%"
docker compose --profile tunnel stop tunnel ngrok
docker compose --profile app up -d --build || exit /b 1
echo RentHub ^(local, %CD%^): %STACK_URL%
goto end

:global
set "MAIN=.deploy\main"
git fetch origin main || (echo Cannot fetch origin/main. & exit /b 1)
if exist "%MAIN%\.git" (
    git -C "%MAIN%" checkout --force --detach origin/main || exit /b 1
) else (
    git worktree prune
    git worktree add --force --detach "%MAIN%" origin/main || exit /b 1
)
findstr /l /c:"profiles: [tunnel]" "%MAIN%\docker-compose.yml" >nul 2>&1 || (
    echo origin/main has no "tunnel" profile yet: merge develop into main first.
    exit /b 1
)
copy /y .env "%MAIN%\.env" >nul || exit /b 1
docker compose --profile app stop frontend
docker compose -p %PROJECT% --project-directory "%MAIN%" -f "%MAIN%\docker-compose.yml" --profile tunnel up -d --build || exit /b 1
for /f %%C in ('git -C "%MAIN%" rev-parse --short HEAD') do echo RentHub ^(global, main %%C^): STACK_URL from .env
echo Logs: docker compose --profile tunnel logs ngrok

:end
endlocal
