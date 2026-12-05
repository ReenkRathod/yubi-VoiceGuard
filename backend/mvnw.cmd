@ECHO OFF
SETLOCAL
SET MAVEN_PROJECTBASEDIR=%~dp0.
SET WRAPPER_JAR=%~dp0.mvn\wrapper\maven-wrapper.jar
SET WRAPPER_LAUNCHER=org.apache.maven.wrapper.MavenWrapperMain
SET DOWNLOAD_URL=https://repo.maven.apache.org/maven2/org/apache/maven/wrapper/maven-wrapper/3.3.2/maven-wrapper-3.3.2.jar
IF NOT EXIST "%WRAPPER_JAR%" (
  powershell -Command "[Net.ServicePointManager]::SecurityProtocol=[Net.SecurityProtocolType]::Tls12; (New-Object Net.WebClient).DownloadFile('%DOWNLOAD_URL%','%WRAPPER_JAR%')"
)
SET JAVA_EXE=java.exe
WHERE java >NUL 2>&1
IF ERRORLEVEL 1 (
  ECHO Java not found. Please install JDK 21+.
  EXIT /B 1
)
"%JAVA_EXE%" -classpath "%WRAPPER_JAR%" "-Dmaven.multiModuleProjectDirectory=%MAVEN_PROJECTBASEDIR%" %WRAPPER_LAUNCHER% %*
EXIT /B %ERRORLEVEL%
