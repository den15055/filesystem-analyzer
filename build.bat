@echo off
setlocal
cd /d "%~dp0"
where javac >nul 2>&1 || (echo Install JDK 17+ and add it to PATH. & exit /b 1)
if not exist build mkdir build
if not exist dist mkdir dist
if not exist build\jna.jar curl.exe -fL "https://repo.maven.apache.org/maven2/net/java/dev/jna/jna/5.17.0/jna-5.17.0.jar" -o build\jna.jar || exit /b 1
if exist build\stage rmdir /s /q build\stage
mkdir build\stage
pushd build\stage
jar xf ..\jna.jar
if errorlevel 1 (popd & exit /b 1)
if exist META-INF\MANIFEST.MF del META-INF\MANIFEST.MF
if exist META-INF\versions rmdir /s /q META-INF\versions
if exist module-info.class del module-info.class
popd
javac --release 17 -encoding UTF-8 -cp build\jna.jar -d build\stage src\ru\sut\filesystem\*.java || exit /b 1
jar cfe dist\FileSystemAnalyzer.jar ru.sut.filesystem.App -C build\stage . || exit /b 1
echo Built dist\FileSystemAnalyzer.jar
