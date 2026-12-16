@echo off
:: Checks the FLOW Guardian setup and sends a test push. Launches nothing.
cd /d "%~dp0tools\flow_guardian"
if "%FLOW_JAVA%"=="" set "FLOW_JAVA=C:\Program Files\Java\jdk-17.0.19\bin\java.exe"
if not exist "%FLOW_JAVA%" set "FLOW_JAVA=java"
if not exist guardian.properties copy guardian.example.properties guardian.properties >nul
"%FLOW_JAVA%" FlowGuardian.java guardian.properties --check
pause
