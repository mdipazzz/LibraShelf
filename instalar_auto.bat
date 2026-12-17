@echo off
rem Quita la tarea antigua (build local) y crea la nueva: subir cambios a GitHub cada 15 minutos.
schtasks /delete /tn "LibraShelf Nightly" /f >nul 2>&1
schtasks /create /tn "LibraShelf AutoPush" /sc minute /mo 15 /tr "powershell -NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File \"%~dp0autopush.ps1\"" /f
if %errorlevel% neq 0 ( echo No se pudo crear la tarea. ) else ( echo Listo: cada 15 min se suben los cambios y GitHub construye y publica solo. )
pause
