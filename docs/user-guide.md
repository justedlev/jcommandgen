# User guide

- [Create a server](#create-a-server)
- [Add a server you already have](#add-a-server-you-already-have)
- [Start and stop](#start-and-stop)
- [Console and players](#console-and-players)
- [World and rules](#world-and-rules)
- [Launch settings](#launch-settings)
- [Backups](#backups)
- [Mods](#mods)
- [Add mods from your client](#add-mods-from-your-client)
- [Application menu](#application-menu)
- [Where your data is](#where-your-data-is)
- [Portable version](#portable-version)
- [Solve problems](#solve-problems)

## Create a server

1. Click **New server**.
2. Enter a name and choose a version. Turn on **Show snapshots and old versions** to see all of them.
3. Choose where to create it. Spawnkeeper makes a new folder there with the name of the server.
4. Click **Download and create**.

The server comes directly from Mojang, and Spawnkeeper checks that the file is not damaged.
If there is no connection or the download stops, click **Try again**.

If the version needs a newer Java than the one Spawnkeeper uses, a message tells you which one to install. Then choose
it in **Launch settings**.

## Add a server you already have

Click **Add existing** and choose the server's `.jar` file. The files stay where they are.

Servers that start from one `.jar` file should work, including Vanilla, Paper, and Fabric. Forge and NeoForge servers
that start from a `run` script are not supported yet.

## Start and stop

- **Start** asks you to accept the [Minecraft EULA](https://aka.ms/MinecraftEULA) the first time.
- **Stop** lets the server save the world and close.
- **Force stop** appears while the server is stopping. Use it only if the server hangs: world changes since the last
  save are lost.

If you close Spawnkeeper while servers are running, it offers to stop them first. Servers do not keep running without
it. If a world is being backed up or restored, Spawnkeeper finishes that before it closes.

## Console and players

Type a command and press Enter. A leading `/` is optional. Press the up and down arrow keys to repeat earlier commands.

The console shows the last 5,000 lines. To copy some, select them and press Ctrl+C. The complete log is in the `logs`
folder of the server.

Right-click a player to kick or ban them, or to make them an operator.

## World and rules

![The World and rules tab with the main server settings](images/properties.png)

This tab edits the `server.properties` file. The main settings are at the top, and all others are below. Use
**Find a setting** to search.

Spawnkeeper checks these settings when you change them and save:

| Setting | Allowed values |
|---|---|
| Port (`server-port`) | 1 to 65535 |
| Maximum players (`max-players`) | 0 to 2147483647 |
| View distance (`view-distance`) | 2 to 32 chunks |

If a value is wrong, Spawnkeeper marks it, explains what is allowed, and saves nothing until you correct it. Other
settings are saved without a check.

Changes apply when the server starts, so restart it if it is running. A new server shows only the main settings until
its first start, because the server creates the rest itself.

## Launch settings

![The Launch settings tab with memory, Java, and restart options](images/settings.png)

| Setting | What it does |
|---|---|
| Starting memory, Maximum memory | How much memory the server gets, in megabytes. Leave some for your system and the game. |
| Server file | The `.jar` file to run. To update a server, back up the world, put the new file in the server's folder, and choose it here. |
| Java program | The Java that runs this server. Leave it empty to use the same one as Spawnkeeper. |
| Java arguments | Additional options for Java, for example `-XX:+UseZGC` or `-Dname=value`. Set the memory with the two settings above, not here. |
| Server arguments | Additional options for the server, for example `--port 25566`. |
| Restart automatically after a crash | Restarts up to 3 times in a row. The count starts again after 10 minutes without a crash. |
| Skip the 20-second wait | Starts an outdated server version without its warning delay. |
| Show the server's own window | Opens the window that Minecraft servers include. |

Separate arguments with spaces. If an argument contains spaces, put double quotes around it: `"-Dname=two words"`. Single
quotes and backslashes have no special meaning, and an argument cannot contain a double quote. No shell is involved, so
variables such as `%PATH%` or `$HOME` are not replaced.

**Create start script** saves a `.cmd` or `.sh` file that starts the server without Spawnkeeper. The script contains
the current settings and folder, so create it again if you change them.

**Remove from list** only removes the server from Spawnkeeper. Its files stay on your computer.

## Backups

![The Backups tab with one backup](images/backups.png)

**Back up now** saves the world as a `.zip` file in the server's `backups` folder. It also works while the server is
running, but if the server stops or crashes meanwhile, no backup is made. A backup contains the Overworld, the Nether,
and the End, but not plugins, mods, or settings.

To restore a backup, stop the server, select the backup, and click **Restore**. The current world is not deleted: it
moves to a `before-restore-...` folder inside `backups`.

The world folder can be a link, for example to another disk, and can contain links:

- A backup contains the files that the links lead to. If a link is broken, or leads to a folder that contains the world
  or its backups, no backup is made, and a message names the link.
- A restore puts a normal folder in the server's folder, not on the other disk. Only the link moves to the
  `before-restore-...` folder, and the files it leads to stay where they are. To return to the previous world, move the
  link back. A link with a relative path does not work until then.

The tab shows the size of each backup and of all of them together. It also lists the `before-restore-...` folders, which
can take up as much space as the world itself. Spawnkeeper cannot restore them. To return to a previous world, stop the
server and move the world folders back in the file manager.

To free up space, select a backup or a `before-restore-...` folder and click **Delete**. This also works while the server
is running. The files are deleted permanently and do not go to the recycle bin or trash, so make sure that you no longer
need the world: a `before-restore-...` folder may contain its only copy.

- **Links are not followed.** A link in the folder is deleted, but not the files it leads to. Their size is not counted.
- **A world in use is kept.** If you made the server use a world inside a `before-restore-...` folder, that folder cannot
  be deleted.
- **If some files cannot be deleted,** a message names one of them. The rest is already gone, so do not use what is left
  as a world. Close the programs that use the files and try again.

Spawnkeeper does not make backups on a schedule and does not delete old ones by itself. Copy important ones to another
disk.

## Mods

The **Mods** tab installs, updates, and removes mods from [Modrinth](https://modrinth.com). It works with Fabric servers
that you have added with **Add existing**. Forge, NeoForge, and Quilt are not supported yet.

Spawnkeeper reads the Minecraft version from the files of the server. If it cannot determine the loader or the version
for certain, it says so and does not install anything.

1. Stop the server and back up its world. Backups do not contain mods.
2. Click **Add mods**, search, and select one or more mods. The list contains only mods that have a version for your
   server.
3. Click **Continue** and check the changes. Mods that the chosen ones require are added.
4. Click **Install**. Spawnkeeper downloads all files and checks that they are not damaged before it changes the server.

Spawnkeeper prefers releases over test versions. If an update is available, the mod shows it, and the button with the
arrow installs it. **Update all** installs all of them. The previous file is deleted.

Spawnkeeper finds required mods in the information on Modrinth, which authors sometimes leave incomplete. If the server
does not start and its console names a missing mod, install that one too. Many mods need **Fabric API**.

You can also copy files to the `mods` folder yourself. To recognize them, Spawnkeeper sends their checksums to
Modrinth, but not the files or their names. Mods that Modrinth does not know are shown with their file name, and are not
updated.

### Copy mods to your client

To join a server with mods, your own game usually needs some of them too, in the same versions.

1. Install Fabric for the same Minecraft version in your launcher, and close the game. Spawnkeeper does not do this for
   you and does not check it.
2. In the **Mods** tab, click **Copy to client** and choose the client. Spawnkeeper suggests clients with mods in the
   usual places. For others, click **Browse** and choose the game folder.
3. Check the list. Nothing changes until you click **Apply**.

| Group | What it means |
|---|---|
| Needed to join the server | Selected for you, together with the mods that they require |
| Optional | Work without the client. Select them if you want them in the game too. |
| Not known if the client needs them | Modrinth does not say it, or does not know the mod. See the page of the mod. |
| Skipped | Only the server needs them |

If the client has another version of a mod, or another file with the same name, it is not selected. If you select it, the
old file moves to a `mods-replaced-...` folder next to `mods`. Spawnkeeper never deletes mods of the client, and does not
remove those that you have removed from the server.

## Add mods from your client

If you already play with mods, Spawnkeeper can copy the ones that the server needs too. The server must have a mod
loader, such as Fabric. An official Mojang server ignores mods.

1. Stop the server, open the application menu, and choose **Server** > **Add mods from a client**.
2. Choose the folder of your Minecraft client. Spawnkeeper suggests the usual places of the official launcher, Prism
   Launcher, MultiMC, the Modrinth App, and CurseForge. For others, click **Browse** and choose the game folder or its
   `mods` folder.
3. Check the selection, and click **Copy to server**.

| Group | What it contains |
|---|---|
| Needed on both client and server | Selected at first, except mods that are in several files or made for another mod loader |
| Server only | Mods that only do something on a server |
| Client only | For example, maps or graphics mods. The server does not need them. |
| Unknown | Mods that do not clearly say where they are needed. This is common for Forge and NeoForge. Look at the description of the mod if you are not sure. |
| Already on the server | These are skipped, also if the version is different |
| Damaged files | Files that Spawnkeeper cannot read |

The groups show what the mods say about themselves, which is not always right. Mods that the selected ones need are added
by themselves, and the window tells you if one is missing. It also warns you if the Minecraft version or mod loader of the
client and the server are different or could not be detected.

Spawnkeeper never changes the client folder, and never replaces mods on the server. It does not copy the settings of the
mods, which are usually in the `config` folder.

## Application menu

The button in the upper-left corner of the window opens the application menu.

| Menu | What it contains |
|---|---|
| File | Create or add a server, save the changes in the open tab, and exit |
| Edit | Undo, redo, cut, copy, paste, and select all, for text fields and the console |
| View | Switch between the tabs, and full screen |
| Server | Start, stop, back up, or remove the selected server, and more |
| Window | Minimize and maximize |
| Language | The available languages |
| Help | This guide, keyboard shortcuts, releases, problem reports, third-party software, and a description of Spawnkeeper with its version |

| Shortcut | Action |
|---|---|
| Ctrl+N | Create a server |
| Ctrl+O | Add an existing server |
| Ctrl+S | Save the changes in the open tab |
| Ctrl+1 to Ctrl+5 | Open a tab |
| F1 | Show and change the shortcuts |
| F11 | Full screen |
| Ctrl+Q | Exit |

To change a shortcut, choose **Help** > **Keyboard shortcuts**, click the shortcut, and press the new keys. You can also
give one to actions that have none, such as **Start**. The shortcuts in the **Edit** menu cannot be changed.

Changing the language does not affect running servers, but save your changes first: unsaved ones are lost.

## Where your data is

| Data | Installed version | Portable version |
|---|---|---|
| List of servers, language, and shortcuts | `.spawnkeeper` in your home folder | `data` in the Spawnkeeper folder |
| New servers, unless you choose another place | `Spawnkeeper` in your home folder | `servers` in the Spawnkeeper folder |
| Backups | `backups` in the folder of each server | `backups` in the folder of each server |

## Portable version

The portable version runs without installation and keeps its data in its own folder.

1. Download the file with `portable` in its name and extract it to a place where you can create files. Do not start it
   from inside the archive.
2. In the `Spawnkeeper` folder, start `Spawnkeeper.exe` on Windows, or `bin/Spawnkeeper` on Linux. Linux also needs
   GTK 3, which most desktop systems include.

**Move it.** Close Spawnkeeper and move the whole `Spawnkeeper` folder. Servers and Java programs inside that folder keep
working, also when the drive letter changes. Those in other places stay where they are. Start scripts contain the full
path, so create them again. The folder works only on the operating system it was made for.

**Update it.** Close Spawnkeeper, extract the new version to another place, and move the `data` and `servers` folders from
the old version to the new one, along with anything else you added.

The portable version does not see the servers of an installed version. Click **Add existing** to add them, but do not run
the same server from both at once.

## Solve problems

**"This server needs a newer version of Java."** Install the version the server needs, then choose its `java` program
(`java.exe` on Windows) in **Launch settings**.

**An old server crashes right after it starts.** Old Minecraft versions may not work with a new Java. Install an older
Java, for example Java 8 for Minecraft 1.16 and earlier, and choose it in **Launch settings**.

**"Failed to bind to port" in the console.** Another program or server already uses this port. Stop it, or change the
port in **World & rules**. Every server that runs at the same time needs its own port.

**Friends cannot connect over the internet.** Your router must forward the server's port to your computer, and your
firewall must allow it. Spawnkeeper does not set this up.

**"The server did not confirm that the world was saved."** The server took longer than 60 seconds to save. Try again
later, or stop the server and back it up then.

**Spawnkeeper could not read its saved data.** One of the files in the `.spawnkeeper` folder, or in `data` for the
portable version, is damaged. Move `servers.json` and `settings.json` out of that folder, start Spawnkeeper, and add
your servers again. Your worlds are not affected.

**Spawnkeeper cannot save its data in this folder.** The portable version is in a protected place, such as
`Program Files` or a read-only drive. Move its folder to a place where you can create files.
