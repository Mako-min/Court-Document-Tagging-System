@echo off
setlocal
pushd "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0scripts\local.ps1"
if errorlevel 1 pause
popd
endlocal
