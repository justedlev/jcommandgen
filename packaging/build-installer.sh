#!/usr/bin/env bash
# Builds an installer or a portable archive for the current operating system with the Java runtime included.
# Usage: packaging/build-installer.sh deb|rpm|exe|zip|tar.gz
# The portable archives are zip for Windows and tar.gz for Linux.
set -euo pipefail

type="${1:?Usage: $0 deb|rpm|exe|zip|tar.gz}"
case "$type" in
    deb | rpm | exe | zip | tar.gz) ;;
    *) echo "Unknown type: $type" >&2; exit 1 ;;
esac
cd "$(dirname "$0")/.."

./mvnw -B clean package
version="$(sed -n 's:^    <version>\(.*\)</version>.*:\1:p' pom.xml | head -n 1 | tr -d '\r')"

input=target/installer-input
mkdir -p "$input"
cp "target/spawnkeeper-$version.jar" LICENSE NOTICE "$input"
cp -r licenses "$input/licenses"
cp -r target/lib "$input/lib"

# The runtime also starts the Minecraft servers. It therefore contains more modules than Spawnkeeper needs, and
# keeps the "java" program, which jpackage removes unless --jlink-options is set.
modules=java.se,jdk.accessibility,jdk.attach,jdk.charsets,jdk.crypto.cryptoki,jdk.dynalink,jdk.httpserver
modules+=,jdk.incubator.vector,jdk.jfr,jdk.localedata,jdk.management,jdk.management.agent,jdk.naming.dns,jdk.net
modules+=,jdk.nio.mapmode,jdk.security.auth,jdk.unsupported,jdk.unsupported.desktop,jdk.xml.dom,jdk.zipfs

options=(
    --name Spawnkeeper
    --app-version "$version"
    --description "Minecraft server manager"
    --vendor justedlev
    --input "$input"
    --main-jar "spawnkeeper-$version.jar"
    --main-class io.github.justedlev.spawnkeeper.SpawnkeeperLauncher
    --java-options --enable-native-access=ALL-UNNAMED
    --add-modules "$modules"
    --jlink-options "--strip-java-debug-attributes --no-man-pages --no-header-files"
)
case "$type" in
    exe | zip) options+=(--icon packaging/icon.ico) ;;
    *) options+=(--icon src/main/resources/gui/assets/icon.png) ;;
esac

if [ "$type" = zip ] || [ "$type" = tar.gz ]; then
    # The launcher replaces $ROOTDIR with the folder it is in. Without the other options, JavaFX and
    # JNA unpack their native libraries outside this folder.
    # shellcheck disable=SC2016
    options+=(
        --type app-image
        --dest target/portable
        --java-options '-Dspawnkeeper.portable=$ROOTDIR'
        --java-options '-Djavafx.cachedir=$ROOTDIR/cache'
        --java-options '-Djna.tmpdir=$ROOTDIR/cache'
    )
elif [ "$type" = exe ]; then
    # The upgrade UUID must never change: Windows uses it to replace the previous version.
    options+=(
        --type exe
        --dest target/installer
        --license-file LICENSE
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
        --type "$type"
        --dest target/installer
        --license-file LICENSE
        --linux-package-name spawnkeeper
        --linux-package-deps "$gtk"
        --linux-menu-group Game
        --linux-shortcut
    )
fi

"${JAVA_HOME:?Set JAVA_HOME to a JDK 25}/bin/jpackage" "${options[@]}"

mkdir -p target/installer
case "$type" in
    # The jar program creates zip files, and Git Bash has no zip program.
    zip) "$JAVA_HOME/bin/jar" --create --no-manifest \
        --file "target/installer/Spawnkeeper-$version-portable-windows.zip" -C target/portable Spawnkeeper ;;
    # USB drives often have a file system without links, so tar replaces the links in the runtime with copies.
    tar.gz) tar -czhf "target/installer/Spawnkeeper-$version-portable-linux.tar.gz" --owner=0 --group=0 \
        -C target/portable Spawnkeeper ;;
esac
ls -l target/installer
