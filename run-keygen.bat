@echo off
:: ============================================================
:: SmartPOS KeyGen – VENDOR TOOL ONLY
:: DO NOT DISTRIBUTE THIS SCRIPT TO CUSTOMERS
:: ============================================================

set JAVA_HOME=C:\zulu21.50.19-ca-jdk21.0.11-win_x64
set PATH=%JAVA_HOME%\bin;%PATH%

echo.
echo  ===============================================
echo   SmartPOS License Key Generator - Vendor Tool
echo   DO NOT DISTRIBUTE TO CUSTOMERS
echo  ===============================================
echo.

"%JAVA_HOME%\bin\java" ^
    -Xms128m ^
    -Xmx512m ^
    -Dfile.encoding=UTF-8 ^
    -jar SmartPOS-KeyGen.jar

pause
