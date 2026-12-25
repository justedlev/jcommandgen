package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.UserException;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Deletes a server from the disk. An added server can be in a folder with other things, so only files that a server is
 * known to use are deleted. Symbolic links are deleted themselves, but never followed.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ServerFiles {

    private static final String QUILT_STARTER = "quilt-server-launch.jar";

    /** Files that belong to a server wherever they are. */
    private static final Set<String> OWN = Set.of(ServerLayout.PROPERTIES, "eula.txt");

    /** Names that other programs use too, so they only count next to {@code server.properties}. */
    private static final Set<String> COMMON = Set.of(
            Backups.DIRECTORY, "logs", "crash-reports", "debug", "libraries", "versions", "bundler", "cache",
            "config", "defaultconfigs", "mods", "plugins", ".fabric",
            "ops.json", "whitelist.json", "banned-players.json", "banned-ips.json", "usercache.json",
            "usernamecache.json", "ops.txt", "white-list.txt", "banned-players.txt", "banned-ips.txt",
            "server.log", "server-icon.png", "start.cmd", "start.sh", "fabric-server-launcher.properties",
            QUILT_STARTER, "quilt-server-launcher.properties",
            "bukkit.yml", "spigot.yml", "paper.yml", "purpur.yml", "commands.yml", "help.yml", "permissions.yml",
            "wepif.yml", "version_history.json", ".console_history", "user_jvm_args.txt");

    /** The small file with which current versions of Forge start. */
    private static final Pattern FORGE_STARTER = Pattern.compile("forge-.+-shim\\.jar");

    /** Shows that Forge or NeoForge created a run script. Users also give their own scripts such names. */
    private static final Pattern FORGE_ARGUMENTS =
            Pattern.compile("@\"?libraries[/\\\\]net[/\\\\](?:minecraftforge|neoforged)[/\\\\]");
    private static final int MAX_SCRIPT_SIZE = 64 * 1024;

    /** Files of the game itself, whose folder has the same names as a server but different worlds and mods. */
    private static final List<String> GAME = List.of("options.txt", "launcher_profiles.json");

    /**
     * What a deletion does.
     *
     * @param folder  the real path of the server's folder. It is deleted too if nothing is kept.
     * @param deleted files and folders of the server, worlds and backups first
     * @param kept    everything else in the folder
     */
    public record Contents(Path folder, List<Path> deleted, List<Path> kept) {

        public Contents {
            deleted = List.copyOf(deleted);
            kept = List.copyOf(kept);
        }

    }

    /** Finds out what would be deleted, without changing anything. */
    public static Contents inspect(Path directory, String jarName) throws IOException, UserException {
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new UserException("error.delete.missing", directory);
        }
        if (!FileTree.isRealDirectory(directory)) {
            throw new UserException("error.delete.link", directory);
        }
        Path folder = directory.toRealPath();
        for (String name : GAME) {
            if (Files.exists(folder.resolve(name), LinkOption.NOFOLLOW_LINKS)) {
                throw new UserException("error.delete.folder", folder);
            }
        }
        boolean used = Files.isRegularFile(ServerLayout.properties(folder));
        String world = ServerLayout.worldName(folder);
        Set<String> worldNames = Set.of(world, world + "_nether", world + "_the_end");

        List<Path> worlds = new ArrayList<>();
        List<Path> others = new ArrayList<>();
        List<Path> kept = new ArrayList<>();
        for (Path entry : FileTree.children(folder)) {
            String name = entry.getFileName().toString();
            // Servers with plugins can have more worlds than the ones named in server.properties.
            if (used && (worldNames.contains(name)
                    || FileTree.isRealDirectory(entry) && Files.exists(entry.resolve("level.dat")))) {
                checkUnused(entry);
                worlds.add(entry);
            } else if (used && name.equals(Backups.DIRECTORY)) {
                others.add(0, entry);
            } else if (OWN.contains(name) || entry.getFileName().equals(Path.of(jarName))
                    || used && (COMMON.contains(name) || isForgeFile(entry, name)
                    || isQuiltFile(entry, name, jarName))) {
                others.add(entry);
            } else {
                kept.add(entry);
            }
        }
        worlds.addAll(others);
        if (worlds.isEmpty() && !kept.isEmpty()) {
            throw new UserException("error.delete.nothing", folder);
        }
        return new Contents(folder, worlds, kept);
    }

    /** Scripts are recognized by their content, so this still works after a deletion that was not completed. */
    private static boolean isForgeFile(Path file, String name) throws IOException {
        if (!ForgeFiles.isRunScript(name)) {
            return FORGE_STARTER.matcher(name).matches();
        }
        // ISO 8859-1 accepts every byte, so the encoding of the script does not matter.
        return Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.size(file) <= MAX_SCRIPT_SIZE
                && FORGE_ARGUMENTS.matcher(Files.readString(file, StandardCharsets.ISO_8859_1)).find();
    }

    /** Quilt starts the official server from another file. The folder with its changed copies has a common name. */
    private static boolean isQuiltFile(Path file, String name, String jarName) throws IOException {
        return switch (name) {
            case "server.jar" -> jarName.equals(QUILT_STARTER);
            case ".cache" -> FileTree.isRealDirectory(file) && FileTree.children(file).stream()
                    .allMatch(child -> child.getFileName().toString().equals("quilt_loader"));
            default -> false;
        };
    }

    /** Deletes as much as possible, and fails if something is left that should have been deleted. */
    public static void delete(Contents contents) throws UserException {
        List<Path> failed = new ArrayList<>();
        Path properties = ServerLayout.properties(contents.folder());
        for (Path entry : contents.deleted()) {
            if (!entry.equals(properties)) {
                FileTree.delete(entry, failed);
            }
        }
        // The other files are recognized by this one, so it has to remain for another attempt.
        if (failed.isEmpty() && contents.deleted().contains(properties)) {
            FileTree.delete(properties, failed);
        }
        if (failed.isEmpty() && contents.kept().isEmpty()) {
            try {
                // Not recursive, so a file that has just been created here is not lost.
                Files.deleteIfExists(contents.folder());
            } catch (IOException e) {
                failed.add(contents.folder());
            }
        }
        if (!failed.isEmpty()) {
            throw new UserException("error.delete.incomplete", failed.size(), failed.get(0));
        }
    }

    /** Deletes everything in a folder. Only for one that contains nothing but the files of an installation. */
    public static void discard(Path directory) throws IOException {
        List<Path> failed = new ArrayList<>();
        for (Path entry : FileTree.children(directory)) {
            FileTree.delete(entry, failed);
        }
        if (!failed.isEmpty()) {
            throw new IOException("Files that could not be deleted: " + failed.size());
        }
    }

    /** Fails if a server holds the lock of this world, for example one that was started with a script. */
    private static void checkUnused(Path world) throws IOException, UserException {
        Path file = world.resolve("session.lock");
        if (!FileTree.isRealDirectory(world) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
             FileLock lock = channel.tryLock()) {
            if (lock == null) {
                throw new UserException("error.delete.in-use", world);
            }
        } catch (OverlappingFileLockException e) {
            throw new UserException("error.delete.in-use", world);
        } catch (IOException e) {
            // The lock cannot be checked. If the file cannot be deleted either, the deletion reports it.
        }
    }

}
