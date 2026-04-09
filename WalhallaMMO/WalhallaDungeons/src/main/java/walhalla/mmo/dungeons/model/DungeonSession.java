package walhalla.mmo.dungeons.model;

import org.bukkit.Location;

import java.util.*;

/**
 * An active dungeon run — tracks who is inside and when it started.
 */
public class DungeonSession {

    private final UUID sessionId = UUID.randomUUID();
    private final DungeonDefinition definition;
    private final Set<UUID> expectedPlayers = new LinkedHashSet<>();
    private final Set<UUID> players = new LinkedHashSet<>();
    private final Set<UUID> encounterMobs = new LinkedHashSet<>();
    private final Map<UUID, Location> returnLocations = new HashMap<>();
    private final long startedAt = System.currentTimeMillis();
    private boolean completed = false;
    private boolean failed = false;
    private boolean encounterCleared = false;
    private boolean encounterStarted = false;
    private boolean manualExitOnly = false;
    private double spawnRadius = 8.0;
    private UUID bossEntityId;
    private long lastProgressAt = startedAt;

    public DungeonSession(DungeonDefinition definition, Collection<UUID> initialPlayers) {
        this(definition, initialPlayers, true);
    }

    public DungeonSession(DungeonDefinition definition, Collection<UUID> initialPlayers, boolean joinImmediately) {
        this.definition = definition;
        this.expectedPlayers.addAll(initialPlayers);
        if (joinImmediately) {
            this.players.addAll(initialPlayers);
        }
    }

    /**
     * Backward-compatible constructor for older manager callsites.
     * Uses the first player as leader and no explicit session anchor.
     */
    public DungeonSession(DungeonDefinition definition, Collection<UUID> initialPlayers) {
        this(
            definition,
            initialPlayers == null || initialPlayers.isEmpty() ? UUID.randomUUID() : initialPlayers.iterator().next(),
            null,
            initialPlayers == null ? List.of() : initialPlayers
        );
    }

    public UUID getSessionId()          { return sessionId; }
    public DungeonDefinition getDef()   { return definition; }
    public Set<UUID> getExpectedPlayers() { return Collections.unmodifiableSet(expectedPlayers); }
    public Set<UUID> getPlayers()       { return Collections.unmodifiableSet(players); }
    public long getStartedAt()          { return startedAt; }
    public boolean isCompleted()        { return completed; }
    public boolean isFailed()           { return failed; }
    public boolean isEncounterCleared() { return encounterCleared; }
    public boolean isEncounterStarted() { return encounterStarted; }
    public boolean isManualExitOnly()   { return manualExitOnly; }
    public double getSpawnRadius()      { return spawnRadius; }
    public UUID getBossEntityId()       { return bossEntityId; }
    public long getLastProgressAt()     { return lastProgressAt; }

    public void markCompleted()         { completed = true; }
    public void markFailed()            { failed = true; }
    public void markEncounterStarted()  { encounterStarted = true; touchProgress(); }
    public void setManualExitOnly(boolean manualExitOnly) { this.manualExitOnly = manualExitOnly; }
    public void setSpawnRadius(double spawnRadius) { this.spawnRadius = Math.max(6.0, Math.min(96.0, spawnRadius)); }
    public void addPlayer(UUID uuid)    { players.add(uuid); }
    public boolean isExpectedPlayer(UUID uuid) { return expectedPlayers.contains(uuid); }
    public boolean allExpectedPlayersInside()  { return players.containsAll(expectedPlayers); }
    public void removePlayer(UUID uuid) {
        players.remove(uuid);
        returnLocations.remove(uuid);
    }
    public boolean isEmpty()            { return players.isEmpty(); }
    public Set<UUID> getEncounterMobs() { return Collections.unmodifiableSet(encounterMobs); }
    public int getRemainingEncounterMobs() { return encounterMobs.size(); }

    public void addEncounterMob(UUID uuid) {
        if (uuid == null) return;
        encounterMobs.add(uuid);
        touchProgress();
    }

    public void removeEncounterMob(UUID uuid) {
        if (uuid == null) return;
        if (encounterMobs.remove(uuid)) {
            touchProgress();
        }
    }

    public void setReturnLocation(UUID uuid, Location location) {
        if (location == null) return;
        returnLocations.put(uuid, location.clone());
    }

    public Location getReturnLocation(UUID uuid) {
        Location location = returnLocations.get(uuid);
        return location == null ? null : location.clone();
    }

    public void markEncounterCleared() {
        this.encounterCleared = true;
        touchProgress();
    }

    public void setBossEntityId(UUID bossEntityId) {
        this.bossEntityId = bossEntityId;
        touchProgress();
    }

    public void clearBossEntityId() {
        this.bossEntityId = null;
        touchProgress();
    }

    public void touchProgress() {
        this.lastProgressAt = System.currentTimeMillis();
    }
}
