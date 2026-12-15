@echo off
:: FLOW Guardian: starts SL Studio, checks the show is really lit, and alerts
:: James (Pushover) when it is not. Replaces the old restart-only watchdog.
::
:: Settings: tools\flow_guardian\guardian.properties (copy the .example file).
:: Status page: http://localhost:8787/
:: Maintenance: create GUARDIAN-PAUSED.txt in this folder, or close THIS
:: window first and then SL Studio.

title FLOW Guardian - close this window to stop auto-restart
cd /d "%~dp0tools\flow_guardian"

if "%FLOW_JAVA%"=="" set "FLOW_JAVA=C:\Program Files\Java\jdk-17.0.19\bin\java.exe"
if not exist "%FLOW_JAVA%" set "FLOW_JAVA=java"
if not exist guardian.properties copy guardian.example.properties guardian.properties >nul

:loop
"%FLOW_JAVA%" FlowGuardian.java guardian.properties
echo %date% %time%  Guardian exited (code %errorlevel%), restarting in 10 s>> guardian-restarts.log
timeout /t 10 /nobreak >nul
goto loop
