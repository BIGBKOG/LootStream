@echo off
setlocal
echo ========================================================================
echo   Building LootStreamHost-Setup.exe (All-in-One Windows Self-Installer)
echo ========================================================================

set "CSC=%WINDIR%\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
if not exist "%CSC%" set "CSC=%WINDIR%\Microsoft.NET\Framework\v4.0.30319\csc.exe"

if not exist "%CSC%" (
    echo [ERROR] Could not find .NET Framework 4.x csc.exe on this PC.
    pause
    exit /b 1
)

set "FXDIR=%WINDIR%\Microsoft.NET\Framework64\v4.0.30319"
if not exist "%FXDIR%\System.Windows.Forms.dll" set "FXDIR=%WINDIR%\Microsoft.NET\Framework\v4.0.30319"

set "XAML_DLL=%FXDIR%\System.Xaml.dll"
if not exist "%XAML_DLL%" set "XAML_DLL=%FXDIR%\WPF\System.Xaml.dll"

"%CSC%" /nologo /target:winexe /optimize+ /utf8output /codepage:65001 /win32icon:"%~dp0lootstream-host.ico" /out:"%~dp0LootStreamHost-Setup.exe" /reference:System.dll /reference:System.Core.dll /reference:System.Xml.dll /reference:System.Web.Extensions.dll /reference:System.Windows.Forms.dll /reference:System.Drawing.dll /reference:"%XAML_DLL%" /reference:"%FXDIR%\WPF\WindowsBase.dll" /reference:"%FXDIR%\WPF\PresentationCore.dll" /reference:"%FXDIR%\WPF\PresentationFramework.dll" /reference:"%FXDIR%\WPF\WindowsFormsIntegration.dll" /resource:"%~dp0..\linux-host\web\index.html,index.html" /resource:"%~dp0..\linux-host\web\styles.css,styles.css" /resource:"%~dp0..\linux-host\web\app.js,app.js" /resource:"%~dp0..\linux-host\web\d3.v7.min.js,d3.v7.min.js" /resource:"%~dp0..\linux-host\web\emulator\emulator.min.js,emulator.min.js" /resource:"%~dp0..\linux-host\web\emulator\emulator.min.css,emulator.min.css" /resource:"%~dp0..\linux-host\web\emulator\version.json,emulator.version.json" /resource:"%~dp0..\linux-host\web\emulator\compression\extract7z.js,emulator.extract7z.js" /resource:"%~dp0..\linux-host\web\emulator\compression\extractzip.js,emulator.extractzip.js" /resource:"%~dp0..\linux-host\web\emulator\cores\reports\fceumm.json,emulator.fceumm.json" /resource:"%~dp0..\linux-host\web\emulator\cores\reports\nestopia.json,emulator.nestopia.json" /resource:"%~dp0..\linux-host\web\emulator\cores\reports\snes9x.json,emulator.snes9x.json" /resource:"%~dp0..\linux-host\web\emulator\cores\fceumm-legacy-wasm.data,emulator.fceumm-legacy-wasm.data" /resource:"%~dp0..\linux-host\web\emulator\cores\nestopia-legacy-wasm.data,emulator.nestopia-legacy-wasm.data" /resource:"%~dp0..\linux-host\web\emulator\cores\snes9x-legacy-wasm.data,emulator.snes9x-legacy-wasm.data" "%~dp0LootStreamHost.cs"

if %ERRORLEVEL% NEQ 0 (
    echo [ERROR] Compilation failed.
    pause
    exit /b 1
)

echo.
echo [SUCCESS] Built single-file Windows installer: %~dp0LootStreamHost-Setup.exe
echo Distribute ONLY LootStreamHost-Setup.exe - users double-click it to install and run!
pause
