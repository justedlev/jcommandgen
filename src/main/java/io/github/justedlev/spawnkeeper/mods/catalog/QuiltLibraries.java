package io.github.justedlev.spawnkeeper.mods.catalog;

import io.github.justedlev.spawnkeeper.mods.local.Loader;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * Libraries of Quilt that contain a library of Fabric under the same id. Mods for Fabric work with either of them, but
 * Quilt does not start if both are there. Mods made only for Quilt can need the one of Quilt.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class QuiltLibraries {

    static final String FABRIC_API = "P7dR8mSH";
    static final String QUILTED_FABRIC_API = "qvIfYCYJ";
    static final String FABRIC_KOTLIN = "Ha28R6CL";
    static final String QUILT_KOTLIN = "lwVhp9o5";

    /**
     * The project ids on Modrinth of the libraries of Quilt, with those of the libraries they contain.
     */
    private static final Map<String, String> CONTAINED =
            Map.of(QUILTED_FABRIC_API, FABRIC_API, QUILT_KOTLIN, FABRIC_KOTLIN);

    /**
     * Whether the project takes the place of the other one on this server.
     */
    static boolean replaces(ModTarget target, String project, String other) {
        return target.loader() == Loader.QUILT && other != null && other.equals(CONTAINED.get(project));
    }

    /**
     * Whether the server does not start with both projects.
     */
    static boolean exclude(ModTarget target, String project, String other) {
        return replaces(target, project, other) || replaces(target, other, project);
    }
}
