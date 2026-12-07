@echo off
REM Build BFL Warehouse and publish bflwh_<ver>.apk + version.json to D:\Publish.
REM Usage: publish-update.bat ["release notes"] [-Mandatory] [-NoBuild]
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0publish-update.ps1" %*
pause
