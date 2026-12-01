@echo off
setlocal enabledelayedexpansion
rem ============================================================================
rem  Deploy the newest built ColorfulBlocks jar into a mods folder.
rem
rem  Usage:
rem     update_mods.bat                      -> %APPDATA%\.minecraft\mods
rem     update_mods.bat "D:\...\server\mods" -> any other mods folder (e.g. server)
rem
rem  The target can also be set once with the CBMC_MODS environment variable, which is handy
rem  for a launcher-specific instance such as a PCL profile:
rem     setx CBMC_MODS "D:\...\versions\Minecraft\mods"
rem
rem  It always takes the newest colorfulblocks-*.jar from build\libs, deletes every
rem  other ColorfulBlocks jar (old names included, they had a build timestamp), and
rem  refuses to leave two copies: two jars with the same mod id crash the game.
rem ============================================================================

set "PROJECT=%~dp0"
set "LIBS=%PROJECT%build\libs"
rem Target folder, in order of precedence: first argument, CBMC_MODS environment variable, then the
rem standard .minecraft location. No machine-specific path is hard-coded, so this script works for
rem anyone who clones the repository.
set "MODS=%~1"
if "%MODS%"=="" set "MODS=%CBMC_MODS%"
if "%MODS%"=="" set "MODS=%APPDATA%\.minecraft\mods"

if not exist "%LIBS%" (
    echo [ERROR] no build output folder: "%LIBS%"
    echo         run "gradlew build" first
    pause
    exit /b 1
)
if not exist "%MODS%" (
    echo [ERROR] mods folder not found: "%MODS%"
    pause
    exit /b 1
)

rem --- newest real jar from build\libs ---------------------------------------
rem "dir /o-d" lists newest first, so the first name that passes the sources
rem filter is the newest deployable jar. The filter is a plain substring match
rem on purpose: matching the literal "-sources.jar" with "/e" treated the dot as
rem a wildcard and happily picked the sources jar instead of the real one.
set "NEWEST="
for /f "delims=" %%F in ('dir /b /a-d /o-d "%LIBS%\colorfulblocks-*.jar" 2^>nul') do (
    if not defined NEWEST (
        echo %%F | findstr /i /c:"sources" >nul || set "NEWEST=%%F"
    )
)
if not defined NEWEST (
    echo [ERROR] no colorfulblocks-*.jar in "%LIBS%"
    pause
    exit /b 1
)
rem Hard guard: never install a sources jar, whatever the name filter did.
echo %NEWEST% | findstr /i /c:"sources" >nul && (
    echo [ERROR] refusing to deploy a sources jar: %NEWEST%
    pause
    exit /b 1
)
echo Source     : %NEWEST%
echo Target dir : %MODS%

rem --- remove older copies first; if one is locked, stop and tell the user ----
set "LOCKED="
for %%F in ("%MODS%\colorfulblocks-*.jar") do (
    if /i not "%%~nxF"=="%NEWEST%" (
        del /f /q "%%F" >nul 2>&1
        if exist "%%F" (
            echo [ERROR] cannot delete "%%~nxF" - it is in use.
            set "LOCKED=1"
        ) else (
            echo Removed old : %%~nxF
        )
    )
)
rem --- legacy names from before the rename -----------------------------------
for %%F in ("%MODS%\Colorful Blocks-*.jar") do (
    del /f /q "%%F" >nul 2>&1
    if exist "%%F" (
        echo [ERROR] cannot delete legacy "%%~nxF" - it is in use.
        set "LOCKED=1"
    ) else (
        echo Removed old : %%~nxF
    )
)
if defined LOCKED (
    echo.
    echo Could not remove every old jar - one of them is still in use.
    echo Close Minecraft or stop the server completely, then run this again.
    echo Leaving two ColorfulBlocks jars in place would crash the game on startup.
    pause
    exit /b 1
)

copy /y "%LIBS%\%NEWEST%" "%MODS%\" >nul
if errorlevel 1 (
    echo [ERROR] copy failed
    pause
    exit /b 1
)

echo.
echo Deployed   : %NEWEST%
echo --- ColorfulBlocks jars now in mods (must be exactly one) ---
dir /b "%MODS%\colorfulblocks-*.jar" "%MODS%\Colorful Blocks-*.jar" 2>nul
endlocal
