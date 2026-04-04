package walhalla.mmo.dungeons.model;

import org.bukkit.Location;

import java.util.*;

/**
 * An active dungeon run — tracks who is inside and when it started.
 */
public class DungeonSession {

    private final UUID sessionId = UUID.randomUUID();
    private final DungeonDefinition definition;
    private final Set<UUID> players = new LinkedHashSet<>();
    private final Set<UUID> encounterMobs = new LinkedHashSet<>();
    private final Map<UUID, Location> returnLocations = new HashMap<>();
    private final long startedAt = System.currentTimeMillis();
    private boolean completed = false;

    public DungeonSession(DungeonDefinition definition, Collection<UUID> initialPlayers) {
        this.definition = definition;
        this.players.addAll(initialPlayers);
    }

    public UUID getSessionId()          { return sessionId; }
    public DungeonDefinition getDef()   { return definition; }
    public Set<UUID> getPlayers()       { return Collections.unmodifiableSet(players); }
    public long getStartedAt()          { return startedAt; }
    public boolean isCompleted()        { return completed; }

    public void markCompleted()         { completed = true; }
    public void addPlayer(UUID uuid)    { players.add(uuid); }
    public void removePlayer(UUID uuid) {
        players.remove(uuid);
        returnLocations.remove(uuid);
    }
    public boolean isEmpty()            { return players.isEmpty(); }
    public Set<UUID> getEncounterMobs() { return Collections.unmodifiableSet(encounterMobs); }
    public int getRemainingEncounterMobs() { return encounterMobs.size(); }

    public void addEncounterMob(UUID uuid) {
        if (uuid != null) encounterMobs.add(uuid);
    }

    public void removeEncounterMob(UUID uuid) {
        if (uuid != null) encounterMobs.remove(uuid);
    }

    public void setReturnLocation(UUID uuid, Location location) {
        if (location == null) return;
        returnLocations.put(uuid, location.clone());
    }

    public Location getReturnLocation(UUID uuid) {
        Location location = returnLocations.get(uuid);
        return location == null ? null : location.clone();
    }
}
