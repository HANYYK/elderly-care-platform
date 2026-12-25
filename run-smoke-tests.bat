@echo off
cd /d "%~dp0"
python tools/dev/browser_suite.py --smoke
exit /b %errorlevel%
