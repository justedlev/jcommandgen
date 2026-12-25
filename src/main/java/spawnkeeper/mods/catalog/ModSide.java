package spawnkeeper.mods.catalog;

import java.util.Locale;

/** Where a mod runs, as Modrinth describes it in the {@code environment} field. */
public enum ModSide {

    CLIENT_AND_SERVER(true, ClientNeed.REQUIRED),
    CLIENT_ONLY(false, ClientNeed.OPTIONAL),
    CLIENT_ONLY_SERVER_OPTIONAL(true, ClientNeed.REQUIRED),
    SINGLEPLAYER_ONLY(false, ClientNeed.OPTIONAL),
    SERVER_ONLY(true, ClientNeed.NONE),
    SERVER_ONLY_CLIENT_OPTIONAL(true, ClientNeed.OPTIONAL),
    DEDICATED_SERVER_ONLY(true, ClientNeed.NONE),
    CLIENT_OR_SERVER(true, ClientNeed.OPTIONAL),
    CLIENT_OR_SERVER_PREFERS_BOTH(true, ClientNeed.OPTIONAL),
    UNKNOWN(true, ClientNeed.UNKNOWN);

    /** Whether players need a mod of the server in their own game. */
    public enum ClientNeed {
        REQUIRED, OPTIONAL, UNKNOWN, NONE
    }

    private final boolean server;
    private final ClientNeed clientNeed;

    ModSide(boolean server, ClientNeed clientNeed) {
        this.server = server;
        this.clientNeed = clientNeed;
    }

    static ModSide of(String name) {
        for (ModSide side : values()) {
            if (side.id().equals(name)) {
                return side;
            }
        }
        return UNKNOWN;
    }

    String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Whether the mod can run on a dedicated server. Also true if this is not known. */
    public boolean worksOnServer() {
        return server;
    }

    public ClientNeed clientNeed() {
        return clientNeed;
    }

}
