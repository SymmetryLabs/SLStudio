@echo off
:: Replaced by flow-guardian.bat (Dec 2026): the old loop only restarted SL
:: Studio and could not tell when a relaunch came back dark. Kept so existing
:: startup shortcuts keep working; it simply starts the Guardian.
call "%~dp0flow-guardian.bat"
