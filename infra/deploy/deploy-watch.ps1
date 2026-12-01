# Keeps deploy.bat running while the deploy is up (D-66). Every 15 seconds checks that the backend container runs and
# prints a line when that changes. Ctrl+C ends the watch, and the finally block stops the deploy: the backend and the
# front door (docker compose stop, data kept; PostgreSQL, Redis and SeaweedFS keep running) and closes the log windows.
# Input from deploy.bat: RENTHUB_COMPOSE_ARGS (e.g. "compose --profile app") and RENTHUB_FRONT (e.g. "frontend").

$compose = $env:RENTHUB_COMPOSE_ARGS -split ' '
$front = $env:RENTHUB_FRONT -split ' '
$last = 'up'

try {
    while ($true) {
        Start-Sleep -Seconds 15
        $running = & docker @compose ps -q --status running backend 2>$null
        $state = if ($running) { 'up' } else { 'down' }
        if ($state -ne $last) {
            Write-Host ('[{0:HH:mm:ss}] backend: {1}' -f (Get-Date), $state)
            $last = $state
        }
    }
}
finally {
    Write-Host 'Stopping the deploy, please wait...'
    & docker @compose stop @front backend
    taskkill /fi 'WINDOWTITLE eq RentHub logs*' /t /f *> $null
    Write-Host 'Deploy stopped. PostgreSQL, Redis and SeaweedFS keep running.'
}
