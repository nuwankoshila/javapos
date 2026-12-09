@echo off
:: ============================================================
:: SmartPOS – Launch Script for Windows
:: Requires Zulu JDK 21 at the path below
:: ============================================================

set JAVA_HOME=C:\zulu21.50.19-ca-jdk21.0.11-win_x64
set PATH=%JAVA_HOME%\bin;%PATH%

:: Create required directories
if not exist "config"  mkdir config
if not exist "logs"    mkdir logs
if not exist "data"    mkdir data

:: Launch SmartPOS
echo Starting SmartPOS...
"%JAVA_HOME%\bin\java" ^
    -Xms256m ^
    -Xmx1024m ^
    -Dfile.encoding=UTF-8 ^
    --module-path "%JAVA_HOME%\lib" ^
    -jar SmartPOS-1.0.0.jar

if errorlevel 1 (
    echo.
    echo SmartPOS exited with an error. Check logs\smartpos.log
    pause
)
