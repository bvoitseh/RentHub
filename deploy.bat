@echo off
rem Starts RentHub in Docker (D-66). Asks for the server, or takes it as the first argument:
rem   local   profile app from this working copy: http://localhost (STACK_URL overridden; HTTP_PORT from .env)
rem   global  profile tunnel from the latest origin/main, checked out into the .deploy\main worktree (never this
rem           working copy): https://NGROK_DOMAIN through ngrok (STACK_URL from .env)
rem Both use this folder's Compose project name, so the containers and volumes are the same ones; the other profile's
rem front door is stopped first, so only one runs at a time. When the site is up it prints its URL and opens two
rem windows following the logs: the backend, and the front door (Nginx; with ngrok for global). Then it keeps running
rem and watches the backend until S is pressed, which stops the deploy and closes the log windows. Closing a window
rem instead leaves the containers running. Settings: .env (D-55).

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
call :env HTTP_PORT
set "STACK_URL=http://localhost"
if defined HTTP_PORT if not "%HTTP_PORT%"=="80" set "STACK_URL=http://localhost:%HTTP_PORT%"
docker compose --profile tunnel stop tunnel ngrok
set "COMPOSE=docker compose --profile app"
%COMPOSE% up -d --build || goto fail
set "SOURCE=local working copy %CD%"
set "FRONT=frontend"
goto started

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
call :env STACK_URL
if not defined STACK_URL (
    echo STACK_URL is not set in .env ^(https://^<NGROK_DOMAIN^>^).
    goto fail
)
docker compose --profile app stop frontend
set "COMPOSE=docker compose -p %PROJECT% --project-directory "%MAIN%" -f "%MAIN%\docker-compose.yml" --profile tunnel"
%COMPOSE% up -d --build || goto fail
for /f %%C in ('git -C "%MAIN%" rev-parse --short HEAD') do set "SOURCE=origin/main %%C"
set "FRONT=tunnel ngrok"
goto started

:started
start "RentHub logs: backend" cmd /k "%COMPOSE% logs -f --tail 100 backend"
start "RentHub logs: %FRONT%" cmd /k "%COMPOSE% logs -f --tail 100 %FRONT%"
echo.
echo ============================================================
echo  RentHub deployed (%SERVER%)
echo  URL:    %STACK_URL%
echo  Source: %SOURCE%
echo  Logs:   separate windows "backend" and "%FRONT%"
echo ============================================================
echo.
echo Running. Press S here to stop the deploy (backend and %FRONT% stop, the log windows close).
set "LAST=up"

rem Waits for S; every 15 seconds checks the backend and prints a line when its state changes.
:watch
choice /c sw /t 15 /d w /n >nul
if errorlevel 2 goto check
goto stop

:check
set "STATE=down"
for /f %%I in ('%COMPOSE% ps -q --status running backend 2^>nul') do set "STATE=up"
if not "%STATE%"=="%LAST%" echo [%time:~0,8%] backend: %STATE%
set "LAST=%STATE%"
goto watch

:stop
echo Stopping...
%COMPOSE% stop %FRONT% backend
taskkill /fi "WINDOWTITLE eq RentHub logs*" /t /f >nul 2>&1
echo Deploy stopped. PostgreSQL, Redis and SeaweedFS keep running.
exit /b 0

:fail
echo.
echo Deploy failed.
exit /b 1

rem call :env NAME  sets NAME to its value in .env (first word, so a trailing "# comment" is ignored), or clears it.
:env
set "%~1="
for /f "usebackq eol=# tokens=1,* delims==" %%A in (".env") do (
    if /i "%%A"=="%~1" for /f "tokens=1" %%V in ("%%B") do set "%~1=%%V"
)
exit /b 0
