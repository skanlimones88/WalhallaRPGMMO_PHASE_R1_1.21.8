package walhalla.mmo.dungeons;

import walhalla.mmo.dungeons.model.DungeonKey;
import walhalla.mmo.dungeons.model.DungeonType;
import walhalla.mmo.dungeons.model.DungeonDefinition;

import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.MetadataValue;

import java.util.*;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Handles chance-based dungeon key drops from elite mobs.
 * Elite mobs are identified by a custom name prefix "§c[Elite]".
 */
public class KeyDropManager {

    private static final String ELITE_PREFIX = "§c[Elite]";
    private static final List<String> ELITE_METADATA_KEYS = List.of(
        "EliteMobs", "elite_mob", "elite", "EliteMobLevel", "elitemobs_level"
    );

    /** Drop chance per tier (0.0–1.0). */
    private static final double CHANCE_CONTESTED = 0.05;
    private static final double CHANCE_DANGEROUS = 0.08;
    private static final double CHANCE_BLACK = 0.12;
    private static final double CHANCE_CORRUPTED = 0.15;

    private final DungeonManager dungeonManager;

    public KeyDropManager(DungeonManager dungeonManager) {
        this.dungeonManager = dungeonManager;
    }

    /**
     * Returns a key ItemStack to drop, or null if no drop this kill.
     * @param entity the dying entity
     */
    public ItemStack tryDropKey(LivingEntity entity) {
        if (!isElite(entity)) return null;

        // Pick a dungeon definition that matches the entity's tier (zone-based heuristic)
        DungeonType tier = guessTier(entity);
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        if (rng.nextDouble() > chanceForTier(tier)) return null;
        List<DungeonDefinition> candidates = dungeonManager.getDefinitionsByType(tier);
        if (candidates.isEmpty()) return null;

        DungeonDefinition def = candidates.get(rng.nextInt(candidates.size()));
        return DungeonKey.create(tier, def.getId());
    }

    private boolean isElite(LivingEntity entity) {
        for (String key : ELITE_METADATA_KEYS) {
            if (entity.hasMetadata(key)) return true;
        }
        for (String tag : entity.getScoreboardTags()) {
            if (tag == null) continue;
            String lower = tag.toLowerCase(Locale.ROOT);
            if (lower.contains("elite") || lower.contains("elitemob")) return true;
        }
        if (entity.customName() == null) return false;
        String plain = net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
            .legacySection().serialize(entity.customName());
        String lower = plain.toLowerCase(Locale.ROOT);
        return plain.startsWith(ELITE_PREFIX) || lower.contains("[elite]") || lower.contains("elite");
    }

    /**
     * Tier heuristic:
     * 1) EliteMobs level metadata if available.
     * 2) Entity type fallback.
     */
    private DungeonType guessTier(LivingEntity entity) {
        Integer eliteLevel = readEliteLevel(entity);
        if (eliteLevel != null) {
            if (eliteLevel >= 120) return DungeonType.CORRUPTED;
            if (eliteLevel >= 80) return DungeonType.BLACK;
            if (eliteLevel >= 40) return DungeonType.DANGEROUS;
            return DungeonType.CONTESTED;
        }

        EntityType et = entity.getType();
        if (et == EntityType.WITHER || et == EntityType.ELDER_GUARDIAN || et == EntityType.WARDEN) {
            return DungeonType.BLACK;
        }
        if (et == EntityType.RAVAGER || et == EntityType.PIGLIN_BRUTE)  return DungeonType.DANGEROUS;
        return DungeonType.CONTESTED;
    }

    private double chanceForTier(DungeonType tier) {
        return switch (tier) {
            case CONTESTED -> CHANCE_CONTESTED;
            case DANGEROUS -> CHANCE_DANGEROUS;
            case BLACK -> CHANCE_BLACK;
            case CORRUPTED -> CHANCE_CORRUPTED;
        };
    }

    private Integer readEliteLevel(LivingEntity entity) {
        for (String key : List.of("EliteMobLevel", "elitemobs_level", "elite_level")) {
            if (!entity.hasMetadata(key)) continue;
            for (MetadataValue value : entity.getMetadata(key)) {
                try {
                    return value.asInt();
                } catch (Exception ignored) {
                    String raw = value.asString();
                    if (raw == null) continue;
                    try {
                        return Integer.parseInt(raw.replaceAll("[^0-9-]", ""));
                    } catch (Exception ignoredToo) {
                        // keep scanning
                    }
                }
            }
        }
        return null;
    }
}
