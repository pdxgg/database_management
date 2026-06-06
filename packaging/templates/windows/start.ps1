$ErrorActionPreference = "Stop"

$AppHome = Split-Path -Parent $PSScriptRoot
$PidFile = Join-Path $AppHome "app.pid"
$Url = "http://127.0.0.1:9006"
$Java = Join-Path $AppHome "runtime\bin\java.exe"
$Jar = Join-Path $AppHome "app\my-db-app.jar"
$Config = Join-Path $AppHome "config\application.yaml"
$Data = Join-Path $AppHome "data"
$Logs = Join-Path $AppHome "logs"
$ConfigArgument = $Config.Replace("\", "/")
$DataArgument = $Data.Replace("\", "/")

New-Item -ItemType Directory -Force -Path $Data, $Logs | Out-Null

if (Test-Path $PidFile) {
    $ExistingPid = Get-Content $PidFile -ErrorAction SilentlyContinue
    if ($ExistingPid -and (Get-Process -Id $ExistingPid -ErrorAction SilentlyContinue)) {
        Write-Host "My DB App is already running (PID $ExistingPid)."
        Start-Process $Url
        exit 0
    }
    Remove-Item $PidFile -Force
}

$Arguments = @(
    "-cp", "`"$Jar;$AppHome\app\lib\*`"",
    "com.pdx.my_db_app.MyDbAppApplication",
    "--spring.config.additional-location=optional:file:$ConfigArgument",
    "--app.config-dir=`"$DataArgument`""
)

$Process = Start-Process -FilePath $Java -ArgumentList $Arguments -WorkingDirectory $AppHome `
    -RedirectStandardOutput (Join-Path $Logs "application.log") `
    -RedirectStandardError (Join-Path $Logs "application-error.log") `
    -PassThru -WindowStyle Hidden

Set-Content -Path $PidFile -Value $Process.Id

for ($Attempt = 0; $Attempt -lt 60; $Attempt++) {
    try {
        Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 2 | Out-Null
        Write-Host "My DB App started: $Url"
        Start-Process $Url
        exit 0
    } catch {
        if ($Process.HasExited) {
            Remove-Item $PidFile -Force -ErrorAction SilentlyContinue
            throw "My DB App failed to start. Check logs\application-error.log."
        }
        Start-Sleep -Seconds 1
    }
}

throw "Timed out waiting for My DB App. Check logs\application-error.log."
