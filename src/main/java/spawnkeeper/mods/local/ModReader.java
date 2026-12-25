package spawnkeeper.mods.local;

import com.fasterxml.jackson.core.JsonProcessingException;
import spawnkeeper.mods.local.Archives.Budget;
import spawnkeeper.mods.local.Archives.LimitedStream;
import spawnkeeper.mods.local.Archives.TooLargeException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/** Reads the descriptions in mod files. Mods are untrusted, so none of their code is loaded. */
final class ModReader {

    private static final long MAX_UNPACKED = 128L * 1024 * 1024;
    private static final int MAX_DEPTH = 3;
    /** Where Forge and NeoForge keep the libraries packed inside a mod. */
    private static final String FORGE_LIBRARIES = "META-INF/jarjar/";

    private ModReader() {
    }

    /**
     * Reads one mod.
     *
     * @param loader the loader whose description is used if the file has several
     * @throws IOException if the archive is damaged
     */
    static ModFile read(Path file, Loader loader) throws IOException {
        try (ZipFile archive = new ZipFile(file.toFile())) {
            String jarVersion = Archives.manifestValue(archive, Attributes.Name.IMPLEMENTATION_VERSION);
            Map<Loader, ModMetadata> descriptions = new EnumMap<>(Loader.class);
            for (String name : List.of(ModMetadata.FABRIC_FILE, ModMetadata.FORGE_FILE, ModMetadata.NEOFORGE_FILE)) {
                ModMetadata metadata = parse(name, () -> Archives.read(archive, name), jarVersion);
                if (metadata != null) {
                    descriptions.put(metadata.loader(), metadata);
                }
            }
            Set<ModMetadata> bundled = readBundled(archive, descriptions.get(Loader.FABRIC));
            return describe(file, descriptions, bundled, loader);
        } catch (IllegalArgumentException e) {
            // Thrown for entry names that are not valid text.
            throw new IOException(e);
        }
    }

    private static ModFile describe(Path file, Map<Loader, ModMetadata> descriptions, Set<ModMetadata> bundled,
                                    Loader loader) {
        Set<String> provided = new LinkedHashSet<>();
        bundled.forEach(library -> provided.addAll(library.ids()));
        String fileName = file.getFileName().toString();
        if (descriptions.isEmpty()) {
            // Some libraries, such as Kotlin for Forge, are only a wrapper around the real mods.
            Set<Loader> loaders = new HashSet<>();
            bundled.forEach(library -> loaders.add(library.loader()));
            return new ModFile(file, fileName, "", loaders, Side.UNKNOWN, provided, provided, Set.of());
        }
        ModMetadata chosen = descriptions.getOrDefault(loader, descriptions.values().iterator().next());
        provided.addAll(chosen.ids());
        // What the packed libraries need is left out: the loader ignores a library it cannot use.
        Set<String> dependencies = new LinkedHashSet<>(chosen.dependencies());
        dependencies.removeAll(provided);
        return new ModFile(file, chosen.name().isEmpty() ? fileName : chosen.name(), chosen.version(),
                Set.copyOf(descriptions.keySet()), chosen.side(), chosen.ids(), provided, dependencies);
    }

    /** Returns null if there is no such description, or it is not usable. */
    private static ModMetadata parse(String name, Content content, String jarVersion) throws IOException {
        try {
            byte[] bytes = content.read();
            if (bytes == null) {
                return null;
            }
            return name.equals(ModMetadata.FABRIC_FILE) ? ModMetadata.fabric(bytes)
                    : ModMetadata.forge(bytes, name.equals(ModMetadata.NEOFORGE_FILE), jarVersion);
        } catch (JsonProcessingException | TooLargeException e) {
            return null;
        }
    }

    private static Set<ModMetadata> readBundled(ZipFile archive, ModMetadata fabric) {
        Set<ModMetadata> found = new LinkedHashSet<>();
        Budget budget = new Budget(MAX_UNPACKED);
        List<? extends ZipEntry> libraries = archive.stream()
                .filter(entry -> isLibrary(entry.getName(), fabric)).toList();
        for (ZipEntry library : libraries) {
            try (InputStream input = archive.getInputStream(library)) {
                readLibrary(input, budget, 1, found);
            } catch (TooLargeException e) {
                break;
            } catch (IOException | IllegalArgumentException e) {
                // The mod itself is readable. At worst, a library is reported as missing.
            }
        }
        return found;
    }

    private static boolean isLibrary(String name, ModMetadata fabric) {
        return name.endsWith(".jar")
                && (name.startsWith(FORGE_LIBRARIES) || fabric != null && fabric.bundled().contains(name));
    }

    private static void readLibrary(InputStream input, Budget budget, int depth, Set<ModMetadata> found)
            throws IOException {
        // Not closed, because that would also close the archive around it.
        ZipInputStream archive = new ZipInputStream(new LimitedStream(input, budget));
        ZipEntry entry;
        while ((entry = archive.getNextEntry()) != null) {
            InputStream content = new LimitedStream(archive, budget);
            String name = entry.getName();
            if (name.equals(ModMetadata.FABRIC_FILE) || name.equals(ModMetadata.FORGE_FILE)
                    || name.equals(ModMetadata.NEOFORGE_FILE)) {
                ModMetadata metadata = parse(name, () -> Archives.read(content), "");
                if (metadata != null) {
                    found.add(metadata);
                }
            } else if (depth < MAX_DEPTH && name.endsWith(".jar") && name.startsWith("META-INF/")) {
                readLibrary(content, budget, depth + 1, found);
            }
            // Skipping an entry also unpacks it, so this has to count against the limit too.
            content.transferTo(OutputStream.nullOutputStream());
        }
    }

    private interface Content {

        byte[] read() throws IOException;

    }

}
