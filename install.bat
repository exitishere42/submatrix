@echo off
setlocal enabledelayedexpansion
set "APP_NAME=submatrix"
set "INSTALL_DIR=%LOCALAPPDATA%\submatrix"
set "REPO=exitishere42/submatrix"

echo Installing %APP_NAME%...
if not exist "%INSTALL_DIR%" mkdir "%INSTALL_DIR%"

powershell -NoProfile -Command "$rel = Invoke-RestMethod 'https://api.github.com/repos/%REPO%/releases/latest'; $asset = $rel.assets | Where-Object { $_.name -like '*-all.jar' } | Select-Object -First 1; if (-not $asset) { throw 'No JAR asset found in latest release' }; Invoke-WebRequest -Uri $asset.browser_download_url -OutFile '%INSTALL_DIR%\submatrix.jar'"
if errorlevel 1 (
    echo Failed to download %APP_NAME%.
    exit /b 1
)

(
echo @echo off
echo start "" javaw -jar "%INSTALL_DIR%\submatrix.jar" %%*
) > "%INSTALL_DIR%\submatrix.bat"

set "SHORTCUT=%APPDATA%\Microsoft\Windows\Start Menu\Programs\submatrix.lnk"
powershell -NoProfile -Command "$ws = New-Object -ComObject WScript.Shell; $s = $ws.CreateShortcut('%SHORTCUT%'); $s.TargetPath = '%INSTALL_DIR%\submatrix.bat'; $s.WorkingDirectory = '%INSTALL_DIR%'; $s.WindowStyle = 7; $s.Save()"

echo %APP_NAME% installed to %INSTALL_DIR%
echo Launch via Start Menu ("submatrix") or "%INSTALL_DIR%\submatrix.bat"
