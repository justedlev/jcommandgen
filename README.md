# Spawnkeeper

A desktop manager for Minecraft servers, in English and Russian.

- Keep several servers in one list. Download an official server from Mojang, or add one you already have.
- Start, stop, and restart servers, with a live console and automatic restart after a crash.
- See who is online, and kick, ban, or promote players.
- Edit `server.properties`, memory limits, and the Java version of each server.
- Back up and restore worlds, even while the server is running.
- Create a start script (`.cmd` or `.sh`) that runs a server without Spawnkeeper.

Servers that start from a single `.jar` file are supported, such as Vanilla, Paper, and Fabric. Forge and NeoForge
servers that start from a `run` script are not supported yet.

Чтобы изменить язык на русский, выберите его в списке в левом нижнем углу окна.

## Install

Download the installer for your system from the
[releases page](https://github.com/justedlev/spawnkeeper/releases): `.exe` for Windows, `.deb` for Ubuntu and
Debian, or `.rpm` for Fedora and similar systems. Java is included.

The Windows installer is not signed, so Windows may show a warning before it starts.

## Build and run

Requires JDK 17 or later and Maven.

```bash
mvn package
java -jar target/spawnkeeper-1.0.0.jar
```

To move the application elsewhere, keep `target/lib` next to the jar file as `lib`.

Servers run with the same Java as Spawnkeeper by default. The installers include Java 25, which Minecraft 26.4
needs. If a server needs another version, choose the Java program in its launch settings.

## Release

1. Set the new version in `pom.xml`, for example `1.1.0`, and commit it.
2. Push a tag with the same version: `git tag v1.1.0 && git push origin v1.1.0`.
3. The `Release` workflow builds the installers and adds them to a draft release. Check it, then publish it.

To build an installer for your own system, use JDK 25 and run `packaging/build-installer.sh deb` (or `rpm`, or `exe`
in Git Bash on Windows). The result is saved in `target/installer`. Building needs `fakeroot` for `deb`,
`rpm-build` for `rpm`, and WiX Toolset 3 for `exe`.

## Data

The server list and settings are saved in the `.spawnkeeper` folder in your home folder. Backups are saved in the
`backups` folder of each server.
