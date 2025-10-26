@echo off
setlocal
set "JAVA_HOME=c:\Langs\jdk\jdk17"
"%JAVA_HOME%\bin\java.exe" -jar "%~dp0target\class-fields-exporter-1.0.0.jar" %*
endlocal