@echo off
chcp 936 >nul 2>&1
setlocal
title 颐邻云 - 一键启动本地开发环境

set "PS1=%~dp0tools\dev\Start-All.ps1"

if not exist "%PS1%" (
    echo.
    echo [错误] 找不到启动脚本: %PS1%
    echo        请确认 tools\dev\Start-All.ps1 存在，且本文件放在项目根目录。
    echo.
    pause
    exit /b 1
)

powershell -NoProfile -ExecutionPolicy Bypass -File "%PS1%" %*
set "RC=%ERRORLEVEL%"

echo.
if not "%RC%"=="0" (
    echo [提示] 启动过程返回错误码 %RC%，请查看上方输出。
) else (
    echo [提示] 服务在后台运行，日志见 logs\dev\
    echo        要关闭全部服务，请双击 stop-all.bat
)
echo.
pause
