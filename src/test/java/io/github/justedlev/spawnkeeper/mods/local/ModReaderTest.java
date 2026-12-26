package io.github.justedlev.spawnkeeper.mods.local;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

import static io.github.justedlev.spawnkeeper.mods.local.TestMods.fabric;
import static io.github.justedlev.spawnkeeper.mods.local.TestMods.fabricJson;
import static io.github.justedlev.spawnkeeper.mods.local.TestMods.files;
import static io.github.justedlev.spawnkeeper.mods.local.TestMods.forge;
import static io.github.justedlev.spawnkeeper.mods.local.TestMods.jar;
import static io.github.justedlev.spawnkeeper.mods.local.TestMods.write;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ModReaderTest {

    @TempDir
    Path directory;

    @Test
    void readsFabricMod() throws IOException {
        ModFile mod = read(fabric(
                directory, "a", """
                        "environment": "*", "provides": ["old-a"], "description": "two
                        lines", "depends": {"minecraft": "1.20.1", "java": ">=17", "fabricloader": "*", "lib": [">=1"]}"""
        ));
        assertEquals("a mod", mod.name());
        assertEquals("1.0", mod.version());
        assertEquals(Set.of(Loader.FABRIC), mod.loaders());
        assertEquals(Side.BOTH, mod.side());
        assertEquals(Set.of("a", "old-a"), mod.ids());
        assertEquals(Set.of("lib"), mod.dependencies());
    }

    @Test
    void readsFabricSide() throws IOException {
        assertEquals(Side.CLIENT, read(fabric(directory, "a", "\"environment\": \"client\"")).side());
        assertEquals(Side.SERVER, read(fabric(directory, "a", "\"environment\": \"server\"")).side());
        assertEquals(Side.BOTH, read(fabric(directory, "a", "\"environment\": [\"client\", \"server\"]")).side());
        assertEquals(Side.UNKNOWN, read(fabric(directory, "a", "\"environment\": \"moon\"")).side());
        assertEquals(Side.UNKNOWN, read(fabric(directory, "a", "")).side());
    }

    @Test
    void readsForgeMod() throws IOException {
        Path file = write(
                directory.resolve("a.jar"), jar(files(
                        "META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\nImplementation-Version: 2.5\r\n\r\n",
                        "META-INF/mods.toml", """
                                modLoader="javafml" #mandatory
                                loaderVersion="[47,)"
                                license="MIT"
                                [[mods]]
                                modId="a"
                                version="${file.jarVersion}"
                                displayName="A\\nmod"
                                displayTest="MATCH_VERSION"
                                description='''
                                Many
                                lines'''
                                [[dependencies.a]]
                                    modId="forge"
                                    mandatory=true
                                    versionRange="[47,)"
                                    side="BOTH"
                                [[dependencies.a]]
                                    modId="needed"
                                    mandatory=true
                                [[dependencies.a]]
                                    modId="optional"
                                    mandatory=false
                                [[dependencies.a]]
                                    modId="screen"
                                    mandatory=true
                                    side="CLIENT"
                                """
                ))
        );
        ModFile mod = read(file);
        assertEquals("A mod", mod.name());
        assertEquals("2.5", mod.version());
        assertEquals(Set.of(Loader.FORGE), mod.loaders());
        assertEquals(Side.BOTH, mod.side());
        assertEquals(Set.of("needed"), mod.dependencies());
    }

    @Test
    void readsForgeSideOnlyFromClearHints() throws IOException {
        assertEquals(Side.UNKNOWN, forgeSide("", "", "BOTH"));
        assertEquals(Side.UNKNOWN, forgeSide("", "displayTest=\"NONE\"", "BOTH"));
        assertEquals(Side.BOTH, forgeSide("", "displayTest=\"MATCH_VERSION\"", "BOTH"));
        assertEquals(Side.CLIENT, forgeSide("", "displayTest=\"IGNORE_ALL_VERSION\"", "BOTH"));
        assertEquals(Side.SERVER, forgeSide("", "displayTest=\"IGNORE_SERVER_VERSION\"", "BOTH"));
        assertEquals(Side.CLIENT, forgeSide("", "", "CLIENT"));
        assertEquals(Side.CLIENT, forgeSide("clientSideOnly=true", "", "BOTH"));
        // The two hints contradict each other.
        assertEquals(Side.UNKNOWN, forgeSide("", "displayTest=\"MATCH_VERSION\"", "CLIENT"));
    }

    private Side forgeSide(String root, String mod, String minecraftSide) throws IOException {
        return read(forge(
                directory, "a", """
                        modLoader="javafml"
                        %s
                        [[mods]]
                        modId="a"
                        %s
                        [[dependencies.a]]
                        modId="minecraft"
                        mandatory=true
                        side="%s"
                        """.formatted(root, mod, minecraftSide)
        )).side();
    }

    @Test
    void readsNeoForgeMods() throws IOException {
        String toml = """
                modLoader="kotlinforforge"
                [[mods]]
                modId="a"
                [[dependencies.a]]
                modId="neoforge"
                type="required"
                [[dependencies.a]]
                modId="needed"
                [[dependencies.a]]
                modId="optional"
                type="optional"
                [[dependencies.a]]
                modId="enemy"
                type="incompatible"
                """;
        ModFile current = read(write(directory.resolve("a.jar"), jar(Map.of("META-INF/neoforge.mods.toml", toml))));
        assertEquals(Set.of(Loader.NEOFORGE), current.loaders());
        assertEquals(Set.of("needed", "kotlinforforge"), current.dependencies());
        assertEquals("a.jar", current.name());
        assertEquals(Side.UNKNOWN, current.side());
        // The first versions of NeoForge used the file name of Forge.
        assertEquals(Set.of(Loader.NEOFORGE), read(forge(directory, "b", toml)).loaders());
    }

    @Test
    void choosesDescriptionForLoader() throws IOException {
        Path file = write(
                directory.resolve("a.jar"), jar(files(
                        "fabric.mod.json",
                        fabricJson("a", "1-fabric", "\"environment\": \"*\", \"depends\": {\"lib\": \"*\"}"),
                        "META-INF/mods.toml",
                        "modLoader=\"javafml\"\n[[mods]]\nmodId=\"a\"\nversion=\"1-forge\"\n"
                ))
        );
        assertEquals("1-fabric", ModReader.read(file, Loader.FABRIC).version());
        ModFile forge = ModReader.read(file, Loader.FORGE);
        assertEquals("1-forge", forge.version());
        assertEquals(Set.of(), forge.dependencies());
        assertEquals(Set.of(Loader.FABRIC, Loader.FORGE), forge.loaders());
    }

    @Test
    void findsBundledLibraries() throws IOException {
        byte[] inner = jar(files("fabric.mod.json", fabricJson("inner", "1", "")));
        byte[] library = jar(files(
                "big.class", new byte[100_000],
                "META-INF/jars/inner.jar", inner,
                "fabric.mod.json", fabricJson("library", "1", "\"depends\": {\"other\": \"*\"}")
        ));
        ModFile mod = read(write(
                directory.resolve("a.jar"), jar(files(
                        "META-INF/jars/broken.jar", "not a zip file", "META-INF/jars/library.jar", library,
                        "META-INF/jars/not-listed.jar", jar(files("fabric.mod.json", fabricJson("hidden", "1", ""))),
                        "fabric.mod.json", fabricJson(
                                "a", "1", """
                                        "jars": [{"file": "META-INF/jars/broken.jar"}, {"file": "META-INF/jars/library.jar"}],
                                        "depends": {"library": "*", "inner": "*", "other": "*"}"""
                        )
                ))
        ));
        assertEquals(Set.of("a"), mod.ids());
        assertEquals(Set.of("a", "library", "inner"), mod.provided());
        assertEquals(Set.of("other"), mod.dependencies());
    }

    @Test
    void readsWrapperOfLibraries() throws IOException {
        byte[] library = jar(files(
                "META-INF/mods.toml",
                "modLoader=\"javafml\"\n[[mods]]\nmodId=\"kotlinforforge\"\n"
        ));
        ModFile mod = read(write(directory.resolve("kff.jar"), jar(Map.of("META-INF/jarjar/lib.jar", library))));
        assertEquals("kff.jar", mod.name());
        assertEquals(Set.of("kotlinforforge"), mod.ids());
        assertEquals(Set.of(Loader.FORGE), mod.loaders());
    }

    @Test
    void unusableDescriptionsAreUnknown() throws IOException {
        for (String json : new String[]{"", "{", "[]", "null", "{\"id\": 5}", "{\"id\": \"../x\", \"depends\": 1}",
                "[".repeat(100_000)}) {
            ModFile mod = read(write(directory.resolve("a.jar"), jar(Map.of("fabric.mod.json", json))));
            assertEquals(Side.UNKNOWN, mod.side(), json);
        }
        for (String toml : new String[]{"", "=", "mods=1", "[[mods]]\nmodId=[[1]]", "[[dependencies]]",
                "a=" + "[".repeat(100_000), "a" + ".a".repeat(100_000) + "=1"}) {
            assertEquals(Side.UNKNOWN, read(forge(directory, "a", toml)).side());
        }
        assertEquals(Set.of(), read(write(directory.resolve("a.jar"), jar(Map.of("a.txt", "")))).loaders());
    }

    @Test
    void limitsWhatIsUnpacked() throws IOException {
        // Both compress to almost nothing.
        String huge = fabricJson("a", "1", "\"x\": \"" + " ".repeat(Archives.MAX_FILE_SIZE) + "\"");
        assertEquals(Set.of(), read(write(directory.resolve("a.jar"), jar(Map.of("fabric.mod.json", huge)))).loaders());

        byte[] bomb = jar(files(
                "bomb", new byte[200 * 1024 * 1024],
                "fabric.mod.json", fabricJson("library", "1", "")
        ));
        ModFile mod = read(write(
                directory.resolve("b.jar"), jar(files(
                        "META-INF/jars/bomb.jar", bomb,
                        "fabric.mod.json", fabricJson("b", "1", "\"jars\": [{\"file\": \"META-INF/jars/bomb.jar\"}]")
                ))
        ));
        assertEquals(Set.of("b"), mod.provided());
    }

    @Test
    void refusesDamagedArchives() throws IOException {
        Path file = fabric(directory, "a", "");
        byte[] content = Files.readAllBytes(file);
        Files.write(file, java.util.Arrays.copyOf(content, content.length / 2));
        assertThrows(IOException.class, () -> read(file));
        Files.write(file, new byte[0]);
        assertThrows(IOException.class, () -> read(file));
    }

    @Test
    void readsQuiltMod() throws Exception {
        byte[] library = jar(files("quilt.mod.json", "{\"quilt_loader\": {\"id\": \"packed\", \"version\": \"1\"}}"));
        ModFile mod = read(write(
                directory.resolve("a.jar"), jar(files(
                        "libs/packed.jar", library,
                        "quilt.mod.json", """
                                {"schema_version": 1, "quilt_loader": {"group": "org.example", "id": "a", "version": "2.0",
                                 "metadata": {"name": "A mod"}, "provides": ["old_a", {"id": "other_a", "version": "1"}],
                                 "depends": ["packed", "org.example:lib", {"id": "api", "versions": ">=1"},
                                  {"id": "extra", "optional": true}, [{"id": "one"}, {"id": "two"}],
                                  "minecraft", "java", {"id": "quilt_loader", "versions": ">=0.19"}],
                                 "jars": ["libs/packed.jar"]}, "minecraft": {"environment": "dedicated_server"}}"""
                ))
        ));
        assertEquals("A mod", mod.name());
        assertEquals("2.0", mod.version());
        assertEquals(Set.of(Loader.QUILT), mod.loaders());
        assertEquals(Side.SERVER, mod.side());
        assertEquals(Set.of("a", "old_a", "other_a"), mod.ids());
        assertEquals(Set.of("a", "old_a", "other_a", "packed"), mod.provided());
        assertEquals(Set.of("lib", "api"), mod.dependencies());
    }

    @Test
    void readsUnusualQuiltMods() throws Exception {
        for (String json : new String[]{"{}", "[]", "{\"quilt_loader\": {\"depends\": {\"a\": 1}, \"jars\": 3}}"}) {
            ModFile mod = read(write(directory.resolve("a.jar"), jar(files("quilt.mod.json", json))));
            assertEquals("a.jar", mod.name());
            assertEquals(Side.UNKNOWN, mod.side());
            assertEquals(Set.of(), mod.ids());
        }
    }

    @Test
    void usesDescriptionForFabricOnQuilt() throws Exception {
        Path file = write(
                directory.resolve("a.jar"), jar(files(
                        "fabric.mod.json", fabricJson("a", "1-fabric", ""),
                        "META-INF/mods.toml", "modLoader=\"javafml\"\n[[mods]]\nmodId=\"a\"\nversion=\"1-forge\"\n"
                ))
        );
        assertEquals("1-fabric", ModReader.read(file, Loader.QUILT).version());
    }

    private static ModFile read(Path file) throws IOException {
        return ModReader.read(file, Loader.UNKNOWN);
    }
}
