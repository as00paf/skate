@echo off
rem Puts this folder (the Skate install's bin) on the user's PATH, so skate, skate-mcp and skate-editor run from
rem any folder and a game's .mcp.json starts skate-mcp by name. Run it again after moving the install.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0add-to-path.ps1" -Bin "%~dp0."
exit /b %ERRORLEVEL%
