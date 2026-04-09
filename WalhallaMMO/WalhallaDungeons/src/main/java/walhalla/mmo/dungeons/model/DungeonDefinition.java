package walhalla.mmo.dungeons.model;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.EntityType;

import java.util.Collections;
import java.util.List;

/**
 * Static definition of a dungeon (loaded from config).
 * Instance-based runs are tracked by DungeonSession.
 */
public class DungeonDefinition {

    private final String id;
    private final String displayName;
    private final DungeonType type;
    private final DungeonMode mode;
    /** World name where the dungeon entrance/instance resides. */
    private final String worldName;
    /** Session size bounds. */
    private final int minPlayers;
    private final int maxPlayers;
    /** Key requirement (mostly for KEY_INSTANCE mode). */
    private final boolean keyRequired;
    /** Wave system config. */
    private final int waveCount;
    private final double waveScalingPercent;
    private final EntityType bossType;
    private final int bossCount;
    /** Session boundary and portal lifecycle knobs. */
    private final double sessionRadius;
    private final int portalTtlSeconds;
    private final boolean permanentPortal;
    private final boolean randomRiftEnabled;
    /** Entry location used when a session starts. */
    private final double entryX;
    private final double entryY;
    private final double entryZ;
    private final float entryYaw;
    private final float entryPitch;
    /** Encounter composition spawned on session start. */
    private final List<DungeonMobSpawn> encounterMobs;
    /** Layout metadata for Albion-like instanced caves. */
    private final String blueprintId;
    private final String mapPresetId;
    private final String mapBiome;
    private final int sectionCount;
    private final boolean indestructibleMap;
    private final double bossArenaRadius;
    private final int bossPhases;

    public DungeonDefinition(String id, String displayName, DungeonType type, String worldName) {
        this(id, displayName, type, DungeonMode.KEY_INSTANCE, worldName, type.minPlayers, type.maxPlayers,
            true, 1, 0.18, defaultBoss(type), 1, 72.0, 1200, false, false,
            0.5, 72.0, 0.5, 0f, 0f, List.of());
    }

    /**
     * Backward-compatible constructor kept for legacy manager code paths that still
     * pass explicit entry coordinates + encounter list without full mode metadata.
     */
    public DungeonDefinition(
        String id,
        String displayName,
        DungeonType type,
        String worldName,
        double entryX,
        double entryY,
        double entryZ,
        float entryYaw,
        float entryPitch,
        List<DungeonMobSpawn> encounterMobs
    ) {
        this(id, displayName, type, DungeonMode.KEY_INSTANCE, worldName, type.minPlayers, type.maxPlayers,
            true, 1, 0.18, defaultBoss(type), 1, 72.0, 1200, false, false,
            entryX, entryY, entryZ, entryYaw, entryPitch, encounterMobs);
    }

    public DungeonDefinition(
        String id,
        String displayName,
        DungeonType type,
        DungeonMode mode,
        String worldName,
        int minPlayers,
        int maxPlayers,
        boolean keyRequired,
        int waveCount,
        double waveScalingPercent,
        EntityType bossType,
        int bossCount,
        double sessionRadius,
        int portalTtlSeconds,
        boolean permanentPortal,
        boolean randomRiftEnabled,
        double entryX,
        double entryY,
        double entryZ,
        float entryYaw,
        float entryPitch
    ) {
        this(id, displayName, type, mode, worldName, minPlayers, maxPlayers, keyRequired,
            waveCount, waveScalingPercent, bossType, bossCount, sessionRadius, portalTtlSeconds,
            permanentPortal, randomRiftEnabled, entryX, entryY, entryZ, entryYaw, entryPitch, List.of());
    }

    public DungeonDefinition(
        String id,
        String displayName,
        DungeonType type,
        DungeonMode mode,
        String worldName,
        int minPlayers,
        int maxPlayers,
        boolean keyRequired,
        int waveCount,
        double waveScalingPercent,
        EntityType bossType,
        int bossCount,
        double sessionRadius,
        int portalTtlSeconds,
        boolean permanentPortal,
        boolean randomRiftEnabled,
        double entryX,
        double entryY,
        double entryZ,
        float entryYaw,
        float entryPitch,
        List<DungeonMobSpawn> encounterMobs
    ) {
        this(id, displayName, type, mode, worldName, minPlayers, maxPlayers, keyRequired,
            waveCount, waveScalingPercent, bossType, bossCount, sessionRadius, portalTtlSeconds,
            permanentPortal, randomRiftEnabled, entryX, entryY, entryZ, entryYaw, entryPitch,
            encounterMobs, "default", "generic", Math.max(1, waveCount), mode == DungeonMode.ADMIN_CAVE, 12.0, 1);
    }

    public DungeonDefinition(
        String id,
        String displayName,
        DungeonType type,
        DungeonMode mode,
        String worldName,
        int minPlayers,
        int maxPlayers,
        boolean keyRequired,
        int waveCount,
        double waveScalingPercent,
        EntityType bossType,
        int bossCount,
        double sessionRadius,
        int portalTtlSeconds,
        boolean permanentPortal,
        boolean randomRiftEnabled,
        double entryX,
        double entryY,
        double entryZ,
        float entryYaw,
        float entryPitch,
        List<DungeonMobSpawn> encounterMobs,
        String mapPresetId,
        String mapBiome,
        int sectionCount,
        boolean indestructibleMap,
        double bossArenaRadius,
        int bossPhases
    ) {
        this(id, displayName, type, mode, worldName, minPlayers, maxPlayers, keyRequired, waveCount, waveScalingPercent, bossType,
            bossCount, sessionRadius, portalTtlSeconds, permanentPortal, randomRiftEnabled, entryX, entryY, entryZ, entryYaw,
            entryPitch, encounterMobs, mapPresetId, mapBiome, sectionCount, indestructibleMap, bossArenaRadius, bossPhases, mapPresetId);
    }

    public DungeonDefinition(
        String id,
        String displayName,
        DungeonType type,
        DungeonMode mode,
        String worldName,
        int minPlayers,
        int maxPlayers,
        boolean keyRequired,
        int waveCount,
        double waveScalingPercent,
        EntityType bossType,
        int bossCount,
        double sessionRadius,
        int portalTtlSeconds,
        boolean permanentPortal,
        boolean randomRiftEnabled,
        double entryX,
        double entryY,
        double entryZ,
        float entryYaw,
        float entryPitch,
        List<DungeonMobSpawn> encounterMobs,
        String mapPresetId,
        String mapBiome,
        int sectionCount,
        boolean indestructibleMap,
        double bossArenaRadius,
        int bossPhases,
        String blueprintId
    ) {
        this.id          = id;
        this.displayName = displayName;
        this.type        = type;
        this.mode        = mode == null ? DungeonMode.KEY_INSTANCE : mode;
        this.worldName   = worldName;
        this.minPlayers  = Math.max(1, minPlayers);
        this.maxPlayers  = Math.max(this.minPlayers, maxPlayers);
        this.keyRequired = keyRequired;
        this.waveCount = Math.max(1, waveCount);
        this.waveScalingPercent = Math.max(0.0, waveScalingPercent);
        this.bossType = bossType == null ? defaultBoss(type) : bossType;
        this.bossCount = Math.max(1, bossCount);
        this.sessionRadius = Math.max(16.0, sessionRadius);
        this.portalTtlSeconds = Math.max(60, portalTtlSeconds);
        this.permanentPortal = permanentPortal;
        this.randomRiftEnabled = randomRiftEnabled;
        this.entryX      = entryX;
        this.entryY      = entryY;
        this.entryZ      = entryZ;
        this.entryYaw    = entryYaw;
        this.entryPitch  = entryPitch;
        this.encounterMobs = List.copyOf(encounterMobs == null ? List.of() : encounterMobs);
        this.mapPresetId = (mapPresetId == null || mapPresetId.isBlank()) ? "default" : mapPresetId.trim();
        this.blueprintId = (blueprintId == null || blueprintId.isBlank()) ? this.mapPresetId : blueprintId.trim();
        this.mapBiome = (mapBiome == null || mapBiome.isBlank()) ? "generic" : mapBiome.trim().toLowerCase();
        this.sectionCount = Math.max(1, sectionCount);
        this.indestructibleMap = indestructibleMap;
        this.bossArenaRadius = Math.max(4.0, bossArenaRadius);
        this.bossPhases = Math.max(1, bossPhases);
    }

    public String getId()          { return id; }
    public String getDisplayName() { return displayName; }
    public DungeonType getType()   { return type; }
    public DungeonMode getMode()   { return mode; }
    public String getWorldName()   { return worldName; }
    public int getMinPlayers()     { return minPlayers; }
    public int getMaxPlayers()     { return maxPlayers; }
    public boolean isKeyRequired() { return keyRequired; }
    public int getWaveCount()      { return waveCount; }
    public double getWaveScalingPercent() { return waveScalingPercent; }
    public EntityType getBossType() { return bossType; }
    public int getBossCount()      { return bossCount; }
    public double getSessionRadius() { return sessionRadius; }
    public int getPortalTtlSeconds() { return portalTtlSeconds; }
    public boolean isPermanentPortal() { return permanentPortal; }
    public boolean isRandomRiftEnabled() { return randomRiftEnabled; }
    public double getEntryX()      { return entryX; }
    public double getEntryY()      { return entryY; }
    public double getEntryZ()      { return entryZ; }
    public float getEntryYaw()     { return entryYaw; }
    public float getEntryPitch()   { return entryPitch; }
    public List<DungeonMobSpawn> getEncounterMobs() { return Collections.unmodifiableList(encounterMobs); }
    public int getEncounterMobCount() { return encounterMobs.stream().mapToInt(DungeonMobSpawn::count).sum(); }
    public String getBlueprintId() { return blueprintId; }
    public String getMapPresetId() { return mapPresetId; }
    public String getMapBiome() { return mapBiome; }
    public int getSectionCount() { return sectionCount; }
    public boolean isIndestructibleMap() { return indestructibleMap; }
    public double getBossArenaRadius() { return bossArenaRadius; }
    public int getBossPhases() { return bossPhases; }

    public Location createEntryLocation(World world) {
        return new Location(world, entryX, entryY, entryZ, entryYaw, entryPitch);
    }

    public int requiredPlayers() {
        return minPlayers;
    }

    private static EntityType defaultBoss(DungeonType type) {
        return switch (type) {
            case CONTESTED -> EntityType.ZOMBIE;
            case DANGEROUS -> EntityType.PIGLIN_BRUTE;
            case BLACK -> EntityType.WITHER_SKELETON;
            case CORRUPTED -> EntityType.WARDEN;
        };
    }

    @Override
    public String toString() {
        return id + " [" + type.name() + "/" + mode.name() + "] in " + worldName
            + " @ (" + entryX + ", " + entryY + ", " + entryZ + ")"
            + " blueprint=" + blueprintId;
    }
}
