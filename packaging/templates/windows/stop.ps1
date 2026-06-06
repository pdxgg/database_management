$ErrorActionPreference = "Stop"

$AppHome = Split-Path -Parent $PSScriptRoot
$PidFile = Join-Path $AppHome "app.pid"

if (-not (Test-Path $PidFile)) {
    Write-Host "My DB App is not running."
    exit 0
}

$AppPid = Get-Content $PidFile -ErrorAction SilentlyContinue
$Process = Get-Process -Id $AppPid -ErrorAction SilentlyContinue
if ($Process) {
    Stop-Process -Id $AppPid
    $Process.WaitForExit(20000)
    if (-not $Process.HasExited) {
        Stop-Process -Id $AppPid -Force
    }
}

Remove-Item $PidFile -Force -ErrorAction SilentlyContinue
Write-Host "My DB App stopped."
