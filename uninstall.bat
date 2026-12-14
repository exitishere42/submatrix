@echo off
setlocal
set "INSTALL_DIR=%LOCALAPPDATA%\submatrix"
set "SHORTCUT=%APPDATA%\Microsoft\Windows\Start Menu\Programs\submatrix.lnk"

echo Uninstalling submatrix...
if exist "%SHORTCUT%" del /f /q "%SHORTCUT%"
if exist "%INSTALL_DIR%" rmdir /s /q "%INSTALL_DIR%"
echo submatrix uninstalled.
