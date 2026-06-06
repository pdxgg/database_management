@echo off
set "APP_HOME=%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%APP_HOME%scripts\start.ps1"
if errorlevel 1 pause
