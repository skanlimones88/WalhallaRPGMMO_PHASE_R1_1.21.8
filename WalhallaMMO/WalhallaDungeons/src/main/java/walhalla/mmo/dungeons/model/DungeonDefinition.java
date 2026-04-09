package walhalla.mmo.dungeons.model;

import org.bukkit.Location;
import org.bukkit.World;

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
    /** World name where the dungeon entrance/instance resides. */
    private final String worldName;
    /** Entry location used when a session starts. */
    private final double entryX;
    private final double entryY;
    private final double entryZ;
    private final float entryYaw;
    private final float entryPitch;
    /** Encounter composition spawned on session start. */
    private final List<DungeonMobSpawn> encounterMobs;
    /** Optional boss id to spawn after encounter clear. */
    private final String bossId;

    public DungeonDefinition(String id, String displayName, DungeonType type, String worldName) {
        this(id, displayName, type, worldName, 0.5, 72.0, 0.5, 0f, 0f, List.of(), null);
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
        String worldName,
        double entryX,
        double entryY,
        double entryZ,
        float entryYaw,
        float entryPitch
    ) {
        this(id, displayName, type, worldName, entryX, entryY, entryZ, entryYaw, entryPitch, List.of(), null);
    }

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
        this(id, displayName, type, worldName, entryX, entryY, entryZ, entryYaw, entryPitch, encounterMobs, null);
    }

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
        List<DungeonMobSpawn> encounterMobs,
        String bossId
    ) {
        this.id          = id;
        this.displayName = displayName;
        this.type        = type;
        this.worldName   = worldName;
        this.entryX      = entryX;
        this.entryY      = entryY;
        this.entryZ      = entryZ;
        this.entryYaw    = entryYaw;
        this.entryPitch  = entryPitch;
        this.encounterMobs = List.copyOf(encounterMobs == null ? List.of() : encounterMobs);
        this.bossId = (bossId == null || bossId.isBlank()) ? null : bossId;
    }

    public String getId()          { return id; }
    public String getDisplayName() { return displayName; }
    public DungeonType getType()   { return type; }
    public String getWorldName()   { return worldName; }
    public double getEntryX()      { return entryX; }
    public double getEntryY()      { return entryY; }
    public double getEntryZ()      { return entryZ; }
    public float getEntryYaw()     { return entryYaw; }
    public float getEntryPitch()   { return entryPitch; }
    public List<DungeonMobSpawn> getEncounterMobs() { return Collections.unmodifiableList(encounterMobs); }
    public int getEncounterMobCount() { return encounterMobs.stream().mapToInt(DungeonMobSpawn::count).sum(); }
    public String getBossId()      { return bossId; }

    public Location createEntryLocation(World world) {
        return new Location(world, entryX, entryY, entryZ, entryYaw, entryPitch);
    }

    @Override
    public String toString() {
        return id + " [" + type.name() + "] in " + worldName + " @ (" + entryX + ", " + entryY + ", " + entryZ
            + "), boss=" + (bossId == null ? "-" : bossId);
    }
}
