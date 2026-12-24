#!/usr/bin/env bash
# Builds an installer for the current operating system with the Java runtime included.
# Usage: packaging/build-installer.sh deb|rpm|exe
set -euo pipefail

type="${1:?Usage: $0 deb|rpm|exe}"
cd "$(dirname "$0")/.."

./mvnw -B clean package
version="$(sed -n 's:^    <version>\(.*\)</version>.*:\1:p' pom.xml | head -n 1 | tr -d '\r')"

input=target/installer-input
mkdir -p "$input"
cp "target/spawnkeeper-$version.jar" LICENSE NOTICE "$input"
cp -r target/lib "$input/lib"

# The runtime also starts the Minecraft servers. It therefore contains more modules than Spawnkeeper needs, and
# keeps the "java" program, which jpackage removes unless --jlink-options is set.
modules=java.se,jdk.accessibility,jdk.attach,jdk.charsets,jdk.crypto.cryptoki,jdk.dynalink,jdk.httpserver
modules+=,jdk.incubator.vector,jdk.jfr,jdk.localedata,jdk.management,jdk.management.agent,jdk.naming.dns,jdk.net
modules+=,jdk.nio.mapmode,jdk.security.auth,jdk.unsupported,jdk.unsupported.desktop,jdk.xml.dom,jdk.zipfs

options=(
    --type "$type"
    --name Spawnkeeper
    --app-version "$version"
    --description "Minecraft server manager"
    --vendor justedlev
    --license-file LICENSE
    --input "$input"
    --main-jar "spawnkeeper-$version.jar"
    --main-class spawnkeeper.SpawnkeeperLauncher
    --java-options --enable-native-access=ALL-UNNAMED
    --add-modules "$modules"
    --jlink-options "--strip-java-debug-attributes --no-man-pages --no-header-files"
    --dest target/installer
)
if [ "$type" = exe ]; then
    # The upgrade UUID must never change: Windows uses it to replace the previous version.
    options+=(
        --icon packaging/icon.ico
        --win-per-user-install
        --win-dir-chooser
        --win-menu
        --win-shortcut
        --win-upgrade-uuid 9fd666f0-7cad-4c17-86ef-6852fea565d0
    )
else
    # JavaFX loads GTK at run time from inside its jar files, where jpackage does not look for dependencies.
    [ "$type" = rpm ] && gtk=gtk3 || gtk=libgtk-3-0
    options+=(
        --icon src/main/resources/gui/assets/icon.png
        --linux-package-name spawnkeeper
        --linux-package-deps "$gtk"
        --linux-menu-group Game
        --linux-shortcut
    )
fi

"${JAVA_HOME:?Set JAVA_HOME to a JDK 25}/bin/jpackage" "${options[@]}"
ls -l target/installer
