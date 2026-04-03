package walhalla.mmo.dungeons.model;

import org.bukkit.entity.EntityType;

/**
 * Encounter spawn definition for a dungeon run.
 */
public record DungeonMobSpawn(EntityType type, int count) {

    public DungeonMobSpawn {
        if (type == null) throw new IllegalArgumentException("type cannot be null");
        if (count <= 0) throw new IllegalArgumentException("count must be > 0");
    }
}
