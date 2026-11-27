@echo off
cd /d "%~dp0"
set "CONFIG_PATH=%~1"
if "%CONFIG_PATH%"=="" set "CONFIG_PATH=config.yml"
java -Djava.awt.headless=true -Xmx512m -jar kami-qqbot.jar "%CONFIG_PATH%"
exit /b %errorlevel%
