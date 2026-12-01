@echo off
rem Starts RentHub in Docker (D-66). Asks for the server, or takes it as the first argument:
rem   local   profile app from this working copy: http://localhost (STACK_URL overridden; HTTP_PORT from .env)
rem   global  profile tunnel from the latest origin/main, checked out into the .deploy\main worktree (never this
rem           working copy): https://NGROK_DOMAIN through ngrok (STACK_URL from .env)
rem Both use this folder's Compose project name, so the containers and volumes are the same ones; the other profile's
rem front door is stopped first, so only one runs at a time. Afterwards it follows the logs (Ctrl+C stops following,
rem the containers keep running); on an error the window waits for a key. Settings: .env (D-55).

rem Re-run inside "cmd /k", so the window stays open whatever happens (also when cmd aborts the script).
if not defined RENTHUB_DEPLOY_SHELL (
    set "RENTHUB_DEPLOY_SHELL=1"
    cmd /k call "%~f0" %*
    exit /b
)
setlocal
cd /d "%~dp0"

if not exist .env (
    echo .env not found in %CD%
    goto fail
)

set "PROJECT="
for /f "tokens=2" %%N in ('docker compose config 2^>nul ^| findstr /b "name:"') do set "PROJECT=%%N"
if not defined PROJECT (
    echo Cannot read the Compose project: is Docker running?
    goto fail
)

set "SERVER=%~1"
if "%SERVER%"=="" set /p "SERVER=Server (local / global): "

if /i "%SERVER%"=="local" goto local
if /i "%SERVER%"=="global" goto global
echo Unknown server "%SERVER%": use local or global.
goto fail

:local
set "HTTP_PORT="
for /f "usebackq eol=# tokens=1,* delims==" %%A in (".env") do if /i "%%A"=="HTTP_PORT" set "HTTP_PORT=%%B"
set "STACK_URL=http://localhost"
if defined HTTP_PORT if not "%HTTP_PORT%"=="80" set "STACK_URL=http://localhost:%HTTP_PORT%"
docker compose --profile tunnel stop tunnel ngrok
set "COMPOSE=docker compose --profile app"
%COMPOSE% up -d --build || goto fail
set "INFO=RentHub (local, %CD%): %STACK_URL%"
set "SERVICES=backend frontend"
goto logs

:global
set "MAIN=.deploy\main"
git fetch origin main || (echo Cannot fetch origin/main. & goto fail)
if exist "%MAIN%\.git" (
    git -C "%MAIN%" checkout --force --detach origin/main || goto fail
) else (
    git worktree prune
    git worktree add --force --detach "%MAIN%" origin/main || goto fail
)
findstr /l /c:"profiles: [tunnel]" "%MAIN%\docker-compose.yml" >nul 2>&1 || (
    echo origin/main has no "tunnel" profile yet: merge develop into main first.
    goto fail
)
copy /y .env "%MAIN%\.env" >nul || goto fail
docker compose --profile app stop frontend
set "COMPOSE=docker compose -p %PROJECT% --project-directory "%MAIN%" -f "%MAIN%\docker-compose.yml" --profile tunnel"
%COMPOSE% up -d --build || goto fail
for /f %%C in ('git -C "%MAIN%" rev-parse --short HEAD') do set "COMMIT=%%C"
set "INFO=RentHub (global, main %COMMIT%): STACK_URL from .env"
set "SERVICES=backend tunnel ngrok"
goto logs

:logs
echo.
echo %INFO%
echo Logs of %SERVICES% follow. Ctrl+C stops following; the containers keep running.
echo.
%COMPOSE% logs -f --tail 100 %SERVICES%
echo.
echo %INFO%
pause
exit /b 0

:fail
echo.
echo Deploy failed.
pause
exit /b 1
