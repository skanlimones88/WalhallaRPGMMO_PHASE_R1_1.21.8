package walhalla.mmo.dungeons.model;

import java.util.List;

/**
 * Blueprint metadata for dungeon map templates (.schem).
 */
public record DungeonBlueprint(
    String id,
    String displayName,
    String category,
    String biome,
    int tier,
    int minPlayers,
    int maxPlayers,
    int sections,
    double bossArenaRadius,
    String schematicPath,
    List<String> tags
) {
    public DungeonBlueprint {
        id = id == null ? "default" : id;
        displayName = displayName == null ? id : displayName;
        category = category == null ? "generic" : category;
        biome = biome == null ? "generic" : biome;
        tier = Math.max(1, tier);
        minPlayers = Math.max(1, minPlayers);
        maxPlayers = Math.max(minPlayers, maxPlayers);
        sections = Math.max(1, sections);
        bossArenaRadius = Math.max(4.0, bossArenaRadius);
        schematicPath = schematicPath == null ? "" : schematicPath;
        tags = tags == null ? List.of() : List.copyOf(tags);
    }
}
