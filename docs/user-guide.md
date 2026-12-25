# User guide

- [Create a server](#create-a-server)
- [Add a server you already have](#add-a-server-you-already-have)
- [Start and stop](#start-and-stop)
- [Console and players](#console-and-players)
- [World and rules](#world-and-rules)
- [Launch settings](#launch-settings)
- [Backups](#backups)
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

Changes apply when the server starts, so restart it if it is running. A new server shows only the main settings until
its first start, because the server creates the rest itself.

## Launch settings

![The Launch settings tab with memory, Java, and restart options](images/settings.png)

| Setting | What it does |
|---|---|
| Starting memory, Maximum memory | How much memory the server gets, in megabytes. Leave some for your system and the game. |
| Server file | The `.jar` file to run. To update a server, back up the world, put the new file in the server's folder, and choose it here. |
| Java program | The Java that runs this server. Leave it empty to use the same one as Spawnkeeper. |
| Restart automatically after a crash | Restarts up to 3 times in a row. The count starts again after 10 minutes without a crash. |
| Skip the 20-second wait | Starts an outdated server version without its warning delay. |
| Show the server's own window | Opens the window that Minecraft servers include. |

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

All backups are on the same disk as the server, so copy important ones to another disk.

### Automatic backups

Automatic backups are off until you choose an **Automatic backup interval** for a server. **Automatic backups to keep**
sets how many of them stay. Both settings apply at once.

- **When they are made.** Spawnkeeper must be open and the server must be running. The first backup is made soon after
  you choose the interval. If the server is starting, stopping, or busy with other backup work, the backup waits.
- **Stopped servers are skipped,** because their world does not change. If a backup became due while the server was
  stopped or Spawnkeeper was closed, one backup is made soon after the server runs again. Backups that were missed are
  not made up for.
- **Old ones are deleted** permanently, but only after a new backup has succeeded, so there must be space for one more.
  Only automatic backups are deleted, never those you made yourself or `before-restore-...` folders. If you turn
  automatic backups off, the existing ones stay.
- **To keep an automatic backup for good,** rename its file, for example to `before the update.zip`. Automatic backups
  are the files named `auto-`, the date, and the time, so do not give such a name to your own files.
- **If a backup fails,** the list of servers shows "backup problem", and the **Backups** tab shows the reason until a
  backup succeeds. Spawnkeeper tries again after an hour.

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
| Ctrl+1 to Ctrl+4 | Open a tab |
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
| Settings of automatic backups | `.spawnkeeper` in your home folder | `data` in the Spawnkeeper folder |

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
portable version, is damaged. Move `servers.json`, `backups.json`, and `settings.json` out of that folder, start Spawnkeeper, and add
your servers again. Your worlds are not affected.

**Spawnkeeper cannot save its data in this folder.** The portable version is in a protected place, such as
`Program Files` or a read-only drive. Move its folder to a place where you can create files.
