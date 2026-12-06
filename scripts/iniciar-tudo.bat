@echo off
REM Atalho para o sprint mais recente (Sprint 4). Para outro sprint use sprint-1.bat ... sprint-3.bat.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0iniciar-tudo.ps1" -Sprint 4
pause
