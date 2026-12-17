@echo off
chcp 65001 >nul
cd /d "%~dp0"

if not exist ".venv\Scripts\python.exe" (
    echo [ERROR] Python virtual environment not found in .venv
    pause
    exit /b 1
)

echo ============================================================
echo   Starting Wedding Crowd Remover AI Studio...
echo ============================================================
".venv\Scripts\python.exe" launch.py
pause
