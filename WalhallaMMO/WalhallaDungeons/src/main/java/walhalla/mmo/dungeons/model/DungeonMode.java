package walhalla.mmo.dungeons.model;

import java.util.Locale;

/**
 * High-level dungeon content mode.
 *
 * WORLD_RIFT: random world portal that appears by zone risk.
 * KEY_INSTANCE: key-based instant instance (existing system).
 * CITY_TOWER: city portal tower with progressive rounds.
 * ADMIN_CAVE: admin-placed cave portal dungeons.
 */
public enum DungeonMode {
    WORLD_RIFT,
    KEY_INSTANCE,
    CITY_TOWER,
    ADMIN_CAVE;

    public static DungeonMode fromConfig(String raw, DungeonMode fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return DungeonMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    public boolean isPortalDriven() {
        // KEY_INSTANCE also needs visual portals + dedicated instanced arenas
        // for the Albion-like flow used in Walhalla.
        return true;
    }
}
