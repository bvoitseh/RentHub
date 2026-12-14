# Starts RentHub in Docker and keeps running until Ctrl+C, which stops the deploy (D-66). Run from a console:
#   powershell -ExecutionPolicy Bypass -File .\deploy.ps1 [local|global]
# Asks for the server when it is not given:
#   local   profile app from this working copy: http://localhost (STACK_URL overridden; HTTP_PORT from .env)
#   global  profile tunnel from the latest origin/main, checked out into the .deploy\main worktree (never this
#           working copy): STACK_URL from .env, the ngrok address
# Both use this folder's Compose project name, so the containers and volumes are the same ones; the other profile's
# front door is stopped first, so only one runs at a time. When the site is up it prints the URL and opens two windows
# following the logs (backend; the front door: Nginx, with ngrok for global). Ctrl+C stops the backend and the front
# door (data kept; PostgreSQL, Redis and SeaweedFS keep running for bootRun) and closes the log windows. Closing the
# window instead leaves the containers running. Settings: .env (D-55). ASCII only: Windows PowerShell 5.1 reads
# BOM-less files in the ANSI code page.
param([string]$Server)

$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

# KEY=VALUE pairs of .env; blank lines, comments and a trailing " # comment" are ignored, surrounding quotes removed.
function Read-DotEnv {
    $values = @{}
    foreach ($line in Get-Content -LiteralPath '.env') {
        if ($line -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$') {
            $value = ($Matches[2] -replace '\s+#.*$', '').Trim().Trim('"', "'")
            $values[$Matches[1]] = $value
        }
    }
    return $values
}

function Invoke-Docker([string[]]$Arguments) {
    & docker @Arguments
    if ($LASTEXITCODE -ne 0) { throw "docker $($Arguments -join ' ') failed (exit code $LASTEXITCODE)" }
}

function Invoke-Git([string[]]$Arguments) {
    & git @Arguments
    if ($LASTEXITCODE -ne 0) { throw "git $($Arguments -join ' ') failed (exit code $LASTEXITCODE)" }
}

# A new PowerShell window titled $Title that follows the logs of $Services.
function Start-LogWindow([string]$Title, [string[]]$Compose, [string[]]$Services) {
    $quoted = ($Compose + 'logs' + '-f' + '--tail' + '100' + $Services | ForEach-Object { "'" + ($_ -replace "'", "''") + "'" }) -join ' '
    $command = "`$Host.UI.RawUI.WindowTitle = '$Title'; & docker $quoted"
    $encoded = [Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes($command))
    Start-Process powershell -ArgumentList '-NoProfile', '-NoExit', '-EncodedCommand', $encoded -PassThru
}

function Test-BackendRunning([string[]]$Compose) {
    # Continue: Windows PowerShell 5.1 would turn Compose warnings on stderr into terminating errors here.
    $ErrorActionPreference = 'Continue'
    $ids = & docker @($Compose + 'ps' + '-q' + '--status' + 'running' + 'backend') 2>$null
    return [bool]($ids | Where-Object { $_ -is [string] -and $_.Trim() })
}

$savedStackUrl = $env:STACK_URL
try {
    if (-not (Test-Path -LiteralPath '.env')) { throw ".env not found in $PWD" }
    $dotEnv = Read-DotEnv
    $project = (& docker compose config --format json | ConvertFrom-Json).name
    if ($LASTEXITCODE -ne 0 -or -not $project) { throw 'Cannot read the Compose project: is Docker running?' }

    $target = $Server.Trim().ToLower()
    while ($target -notin 'local', 'global') {
        $target = (Read-Host 'Server (local / global)').Trim().ToLower()
    }

    if ($target -eq 'local') {
        $port = $dotEnv['HTTP_PORT']
        $url = if ($port -and $port -ne '80') { "http://localhost:$port" } else { 'http://localhost' }
        $env:STACK_URL = $url
        Invoke-Docker @('compose', '--profile', 'tunnel', 'stop', 'tunnel', 'ngrok')
        $compose = @('compose', '--profile', 'app')
        Invoke-Docker ($compose + 'up' + '-d' + '--build')
        $source = "working copy $PWD"
        $front = @('frontend')
    }
    else {
        $url = $dotEnv['STACK_URL']
        if (-not $url) { throw 'STACK_URL is not set in .env (https://<NGROK_DOMAIN>).' }
        # A template placeholder left in .env would become the photo and chat base URL (S3_PUBLIC_URL, APP_BASE_URL).
        if ($url -notmatch '^https?://[^\s<>/]+$') {
            throw "STACK_URL in .env is not a site address: '$url'. Set the real one, e.g. https://$($dotEnv['NGROK_DOMAIN'])."
        }
        $main = Join-Path $PSScriptRoot '.deploy\main'
        Invoke-Git @('fetch', 'origin', 'main')
        if (Test-Path -LiteralPath (Join-Path $main '.git')) {
            Invoke-Git @('-C', $main, 'checkout', '--force', '--detach', 'origin/main')
        }
        else {
            Invoke-Git @('worktree', 'prune')
            Invoke-Git @('worktree', 'add', '--force', '--detach', $main, 'origin/main')
        }
        $mainCompose = Join-Path $main 'docker-compose.yml'
        if (-not ((Test-Path -LiteralPath $mainCompose) -and (Select-String -LiteralPath $mainCompose -SimpleMatch 'profiles: [tunnel]' -Quiet))) {
            throw 'origin/main has no "tunnel" profile yet: merge develop into main first.'
        }
        Copy-Item -LiteralPath '.env' -Destination (Join-Path $main '.env') -Force
        $env:STACK_URL = $url
        Invoke-Docker @('compose', '--profile', 'app', 'stop', 'frontend')
        $compose = @('compose', '-p', $project, '--project-directory', $main, '-f', $mainCompose, '--profile', 'tunnel')
        Invoke-Docker ($compose + 'up' + '-d' + '--build')
        $source = 'origin/main ' + (& git -C $main rev-parse --short HEAD)
        $front = @('tunnel', 'ngrok')
    }
}
catch {
    $env:STACK_URL = $savedStackUrl
    Write-Host "Deploy failed: $($_.Exception.Message)" -ForegroundColor Red
    exit 1
}

$frontName = $front -join ' + '
$windows = @(
    Start-LogWindow 'RentHub logs: backend' $compose @('backend')
    Start-LogWindow "RentHub logs: $frontName" $compose $front
)
Write-Host ''
Write-Host '============================================================'
Write-Host " RentHub deployed ($target)" -ForegroundColor Green
Write-Host " URL:    $url" -ForegroundColor Green
Write-Host " Source: $source"
Write-Host " Logs:   windows 'backend' and '$frontName'"
Write-Host '============================================================'
Write-Host ''
Write-Host 'Running. Press Ctrl+C to stop the deploy.'

try {
    $last = $true
    while ($true) {
        Start-Sleep -Seconds 15
        $running = Test-BackendRunning $compose
        if ($running -ne $last) {
            $state = if ($running) { 'up' } else { 'down' }
            Write-Host ('[{0:HH:mm:ss}] backend: {1}' -f (Get-Date), $state)
            $last = $running
        }
    }
}
finally {
    Write-Host 'Stopping the deploy, please wait...'
    & docker @($compose + 'stop' + $front + 'backend')
    foreach ($window in $windows) { & taskkill /pid $window.Id /t /f *> $null }
    $env:STACK_URL = $savedStackUrl
    Write-Host 'Deploy stopped. PostgreSQL, Redis and SeaweedFS keep running.'
}
