# Changelog

## [1.0.0](https://github.com/justedlev/spawnkeeper/compare/v0.11.0...v1.0.0) (2026-12-25)


### ⚠ BREAKING CHANGES

* Running the .jar file or building from source needs Java 25 or later. The installers and portable versions already include it.

### 🚀 Features

* add and start Forge and NeoForge servers ([#85](https://github.com/justedlev/spawnkeeper/issues/85)) ([ef3d706](https://github.com/justedlev/spawnkeeper/commit/ef3d706822e7e4ab9f2de21a84b6ff1d415a4fbf))
* add mods to a server from a Minecraft client ([#80](https://github.com/justedlev/spawnkeeper/issues/80)) ([303d3b8](https://github.com/justedlev/spawnkeeper/commit/303d3b89b0cdc967f73043f2386a145f99e376ce))
* back up running servers automatically ([#83](https://github.com/justedlev/spawnkeeper/issues/83)) ([02d3015](https://github.com/justedlev/spawnkeeper/commit/02d30159a090cf805ff9fd98ca0690b025e0b5dc))
* change technical settings in a properties file ([9a801f4](https://github.com/justedlev/spawnkeeper/commit/9a801f48abc982fdba0f7434e498799a348f3826))
* check the port, player limit, and view distance before saving ([#74](https://github.com/justedlev/spawnkeeper/issues/74)) ([4785c74](https://github.com/justedlev/spawnkeeper/commit/4785c7427679bf6fc71dfc10650e1bdb20d32b07))
* create Paper and Fabric servers ([#84](https://github.com/justedlev/spawnkeeper/issues/84)) ([a0d023a](https://github.com/justedlev/spawnkeeper/commit/a0d023a7b990d21a9ff105bff16ddb03d6a37c04))
* delete a server together with its files ([#64](https://github.com/justedlev/spawnkeeper/issues/64)) ([f314206](https://github.com/justedlev/spawnkeeper/commit/f3142065355a9e5f2526e0e6895c5334ff685785))
* install mods from Modrinth and copy them to a client ([#86](https://github.com/justedlev/spawnkeeper/issues/86)) ([dc317fb](https://github.com/justedlev/spawnkeeper/commit/dc317fb3ad2290e0f86d1c2e4354d4eeeb1d7282))
* set custom Java and server arguments ([#76](https://github.com/justedlev/spawnkeeper/issues/76)) ([8924412](https://github.com/justedlev/spawnkeeper/commit/89244128d642cf75c23085df063a3aa1d1863972)), refs [#30](https://github.com/justedlev/spawnkeeper/issues/30)
* show only icons on the server control buttons ([#68](https://github.com/justedlev/spawnkeeper/issues/68)) ([5ce2e8c](https://github.com/justedlev/spawnkeeper/commit/5ce2e8c36bdf9c201c9e84d0d0bbab212b698e7a)), refs [#58](https://github.com/justedlev/spawnkeeper/issues/58)
* show the CPU, memory, and network usage of a running server ([#66](https://github.com/justedlev/spawnkeeper/issues/66)) ([64e9db5](https://github.com/justedlev/spawnkeeper/commit/64e9db54e015adb588b8dc5f462212828f729b5b)), refs [#60](https://github.com/justedlev/spawnkeeper/issues/60)
* show the size of backups and delete them ([#79](https://github.com/justedlev/spawnkeeper/issues/79)) ([70545e4](https://github.com/justedlev/spawnkeeper/commit/70545e43277c1089aa60a6611ef1e6c4153a36f6))
* show when a newer version of Spawnkeeper is available ([#78](https://github.com/justedlev/spawnkeeper/issues/78)) ([4b4f6e4](https://github.com/justedlev/spawnkeeper/commit/4b4f6e46495a54eca235475ee71e719c72e7d480)), refs [#33](https://github.com/justedlev/spawnkeeper/issues/33)
* use a dark title bar with the application menu ([#90](https://github.com/justedlev/spawnkeeper/issues/90)) ([6b434f7](https://github.com/justedlev/spawnkeeper/commit/6b434f744921099d4285d5797fe5fe0b7fc4c359))
* warn when two servers use the same port ([#77](https://github.com/justedlev/spawnkeeper/issues/77)) ([4a27b58](https://github.com/justedlev/spawnkeeper/commit/4a27b5898b04ea045430c8c87af16ca351dcb90c))
* write unexpected errors to a log file ([#75](https://github.com/justedlev/spawnkeeper/issues/75)) ([7b50c19](https://github.com/justedlev/spawnkeeper/commit/7b50c193b806f443c13615b4679eb03f86ae0f13))


### 🐛 Bug Fixes

* ask before unsaved changes are lost ([#82](https://github.com/justedlev/spawnkeeper/issues/82)) ([d9e67f4](https://github.com/justedlev/spawnkeeper/commit/d9e67f4cdadebe81496600be3fd8145cfdb5fc6c))
* back up worlds that are links or contain links ([#70](https://github.com/justedlev/spawnkeeper/issues/70)) ([b220fe0](https://github.com/justedlev/spawnkeeper/commit/b220fe0fcea7cbedcc8ce5829df858cab99e7a2f)), refs [#21](https://github.com/justedlev/spawnkeeper/issues/21)
* close the new server dialog without an error when it is canceled ([#92](https://github.com/justedlev/spawnkeeper/issues/92)) ([89c35f9](https://github.com/justedlev/spawnkeeper/commit/89c35f99298264379ea8d62395cadbfa83fda552))
* detect the version of updated Forge and NeoForge servers when adding mods ([#88](https://github.com/justedlev/spawnkeeper/issues/88)) ([5e21028](https://github.com/justedlev/spawnkeeper/commit/5e210287be8b19e1d3101170fa27d2926fc14cdb))
* let servers under another account read mods from Modrinth ([#93](https://github.com/justedlev/spawnkeeper/issues/93)) ([bd67968](https://github.com/justedlev/spawnkeeper/commit/bd67968a691e5568029bb228972e48c265edb001))
* list players who joined after changing their name ([#71](https://github.com/justedlev/spawnkeeper/issues/71)) ([4a3b7a0](https://github.com/justedlev/spawnkeeper/commit/4a3b7a09d9df3bcece3abc0ca5c8c5c415f052f0)), refs [#24](https://github.com/justedlev/spawnkeeper/issues/24)
* open server folders in the file manager instead of the browser ([#67](https://github.com/justedlev/spawnkeeper/issues/67)) ([aec8e4d](https://github.com/justedlev/spawnkeeper/commit/aec8e4d1d6decf2aa9cfa84e87327426b27c5405))
* open the new server dialog when there are no servers ([#91](https://github.com/justedlev/spawnkeeper/issues/91)) ([193dd30](https://github.com/justedlev/spawnkeeper/commit/193dd30fdaf692cc094d2e86615dac34706306d1))
* recognize the state, players, and saves of old Minecraft servers ([#81](https://github.com/justedlev/spawnkeeper/issues/81)) ([b18200e](https://github.com/justedlev/spawnkeeper/commit/b18200e8df09b6a941e1ab290668a963a04a6149))
* stop a second copy of Spawnkeeper from overwriting the server list ([#72](https://github.com/justedlev/spawnkeeper/issues/72)) ([f0d71b1](https://github.com/justedlev/spawnkeeper/commit/f0d71b118e23adfba3bc69f0fc1e49d1ed8027d2)), refs [#22](https://github.com/justedlev/spawnkeeper/issues/22)
* stop stalled downloads and explain connection problems ([#73](https://github.com/justedlev/spawnkeeper/issues/73)) ([30ed7eb](https://github.com/justedlev/spawnkeeper/commit/30ed7ebfe49ef652241d6311f0ce76e76e750b01)), refs [#38](https://github.com/justedlev/spawnkeeper/issues/38)
* stop waiting when Modrinth stops sending data ([9a801f4](https://github.com/justedlev/spawnkeeper/commit/9a801f48abc982fdba0f7434e498799a348f3826))


### ♻️ Refactoring

* split MainController into smaller classes ([#98](https://github.com/justedlev/spawnkeeper/issues/98)) ([53314b1](https://github.com/justedlev/spawnkeeper/commit/53314b156a0f78b86537ced68d793731433f13d5))
* use the package io.github.justedlev.spawnkeeper ([#99](https://github.com/justedlev/spawnkeeper/issues/99)) ([41b9843](https://github.com/justedlev/spawnkeeper/commit/41b9843ffe9ec0fda77d44bd52004db353070470))


### 🧹 Chores

* end the beta and release 1.0.0 ([e6311fb](https://github.com/justedlev/spawnkeeper/commit/e6311fb28eb33473570afbeebbaa1c4360057f6f))


### ⚙️ Build

* **deps:** Bump javafx.version from 27.0.1 to 27.0.1.1 ([#97](https://github.com/justedlev/spawnkeeper/issues/97)) ([4e0c3d4](https://github.com/justedlev/spawnkeeper/commit/4e0c3d48b8beae03f9c02fc104d798c5454cef12))
* **deps:** Bump org.apache.maven.wrapper:maven-wrapper from 3.3.4 to 3.4.0 ([#96](https://github.com/justedlev/spawnkeeper/issues/96)) ([1084176](https://github.com/justedlev/spawnkeeper/commit/1084176d8b64a8d0298054cc54459db19fa855d7))

## [0.11.0](https://github.com/justedlev/spawnkeeper/compare/v0.10.1...v0.11.0) (2026-12-25)


### 🚀 Features

* add an application menu with editable shortcuts and more information ([#52](https://github.com/justedlev/spawnkeeper/issues/52)) ([ea25b66](https://github.com/justedlev/spawnkeeper/commit/ea25b665266f1a9de8dbe73bcad647a74925d4f3))

## [0.10.1](https://github.com/justedlev/spawnkeeper/compare/v0.10.0...v0.10.1) (2026-12-24)


### 🐛 Bug Fixes

* include third-party license texts in the installers ([144d527](https://github.com/justedlev/spawnkeeper/commit/144d527134b5cd4e3e7c8f1b8ad9ce3bcf8a942b))
* include third-party license texts in the installers ([f8f6c10](https://github.com/justedlev/spawnkeeper/commit/f8f6c10a57de2ba3496bc0d5113b5b0b2913ca9d))

## [0.10.0](https://github.com/justedlev/spawnkeeper/compare/v0.9.0...v0.10.0) (2026-12-24)


### 🚀 Features

* add a new application icon ([dd67de9](https://github.com/justedlev/spawnkeeper/commit/dd67de9634d7c59d042fbae69284b794c1df3e57))
* add a new application icon ([06b7369](https://github.com/justedlev/spawnkeeper/commit/06b7369493287b5b48fe3093e7a5bbb469fc6833))
* add a portable version for Windows and Linux ([551008e](https://github.com/justedlev/spawnkeeper/commit/551008e071d508119fc09a22061d00fbea4fa35a))
* add a portable version for Windows and Linux ([7b9930b](https://github.com/justedlev/spawnkeeper/commit/7b9930b5ad56d64791e3655c7773ef01a91ad984))


### 🐛 Bug Fixes

* protect worlds while they are backed up or restored ([5e7219d](https://github.com/justedlev/spawnkeeper/commit/5e7219dc63779b6f18022bf46727052b4ef1063e))
* protect worlds while they are backed up or restored ([36d3aa6](https://github.com/justedlev/spawnkeeper/commit/36d3aa6fafe5dbdf08bc57c1423e00a5e139264f)), refs [#18](https://github.com/justedlev/spawnkeeper/issues/18) [#19](https://github.com/justedlev/spawnkeeper/issues/19) [#20](https://github.com/justedlev/spawnkeeper/issues/20)

## 0.9.0 (2026-12-24)


### 🚀 Features

* back up and restore worlds ([50711f5](https://github.com/justedlev/spawnkeeper/commit/50711f54c0c0ad1363f86c2435dceae32e71f27e))
* create start scripts for Windows and Linux ([50711f5](https://github.com/justedlev/spawnkeeper/commit/50711f54c0c0ad1363f86c2435dceae32e71f27e))
* download official servers from Mojang ([50711f5](https://github.com/justedlev/spawnkeeper/commit/50711f54c0c0ad1363f86c2435dceae32e71f27e))
* edit server properties, memory limits, and the Java version ([50711f5](https://github.com/justedlev/spawnkeeper/commit/50711f54c0c0ad1363f86c2435dceae32e71f27e))
* manage several Minecraft servers in one window ([50711f5](https://github.com/justedlev/spawnkeeper/commit/50711f54c0c0ad1363f86c2435dceae32e71f27e))
* publish Windows and Linux installers with each release ([50711f5](https://github.com/justedlev/spawnkeeper/commit/50711f54c0c0ad1363f86c2435dceae32e71f27e))
* restart servers automatically after a crash ([50711f5](https://github.com/justedlev/spawnkeeper/commit/50711f54c0c0ad1363f86c2435dceae32e71f27e))
* start, stop, and restart servers with a live console and player list ([50711f5](https://github.com/justedlev/spawnkeeper/commit/50711f54c0c0ad1363f86c2435dceae32e71f27e))
* use the application in English or Russian ([50711f5](https://github.com/justedlev/spawnkeeper/commit/50711f54c0c0ad1363f86c2435dceae32e71f27e))


### ⚙️ Build

* add the Maven Wrapper ([50711f5](https://github.com/justedlev/spawnkeeper/commit/50711f54c0c0ad1363f86c2435dceae32e71f27e))
* **deps-dev:** update JUnit to 6.1.3 and the Maven plugins ([50711f5](https://github.com/justedlev/spawnkeeper/commit/50711f54c0c0ad1363f86c2435dceae32e71f27e))
* **deps:** update JavaFX to 21.0.13.1 ([50711f5](https://github.com/justedlev/spawnkeeper/commit/50711f54c0c0ad1363f86c2435dceae32e71f27e))
