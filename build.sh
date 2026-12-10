#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p build dist
test -s build/jna.jar || curl -fL 'https://repo.maven.apache.org/maven2/net/java/dev/jna/jna/5.17.0/jna-5.17.0.jar' -o build/jna.jar
rm -rf build/stage
mkdir build/stage
(cd build/stage && jar xf ../jna.jar)
rm -f build/stage/META-INF/MANIFEST.MF build/stage/module-info.class
rm -rf build/stage/META-INF/versions
javac --release 17 -encoding UTF-8 -cp build/jna.jar -d build/stage src/ru/sut/filesystem/*.java
jar cfe dist/FileSystemAnalyzer.jar ru.sut.filesystem.App -C build/stage .
