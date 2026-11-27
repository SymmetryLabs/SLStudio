@echo off
:: FLOW watchdog for the Windows show computer.
::
:: Starts SL Studio and, if it ever closes or crashes, waits a few seconds and
:: starts it again. SL Studio reopens the last show (.show) and the last saved
:: project (.lxproject) by itself.
::
:: To stop it for maintenance: close THIS black window first (or press Ctrl+C
:: in it and answer Y), then close SL Studio.
::
:: Restarts are logged to watchdog.log next to this file.

title FLOW watchdog - close this window to stop auto-restart
cd /d "%~dp0"

:loop
echo %date% %time%  starting SL Studio>> watchdog.log
echo [%time%] Starting SL Studio...
call gradlew.bat run --offline
echo %date% %time%  SL Studio exited (code %errorlevel%), restarting in 10 s>> watchdog.log
echo [%time%] SL Studio closed. Restarting in 10 seconds (close this window to stop)...
timeout /t 10 /nobreak >nul
goto loop
