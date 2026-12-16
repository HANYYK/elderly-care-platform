@echo off
chcp 936 >nul 2>&1
setlocal
title 颐邻云 - 停止本地开发服务

set "PS1=%~dp0tools\dev\Stop-All.ps1"

if not exist "%PS1%" (
    echo.
    echo [错误] 找不到停止脚本: %PS1%
    echo.
    pause
    exit /b 1
)

powershell -NoProfile -ExecutionPolicy Bypass -File "%PS1%" %*

echo.
pause
