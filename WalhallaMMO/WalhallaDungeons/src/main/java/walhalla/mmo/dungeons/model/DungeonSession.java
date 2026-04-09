package walhalla.mmo.dungeons.model;

import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/**
 * An active dungeon run — tracks who is inside and when it started.
 */
public class DungeonSession {

    private final UUID sessionId = UUID.randomUUID();
    private final DungeonDefinition definition;
    private final UUID leader;
    private final Set<UUID> players = new LinkedHashSet<>();
    private final Set<UUID> encounterMobs = new LinkedHashSet<>();
    private final Map<UUID, Location> returnLocations = new HashMap<>();
    private final Map<UUID, Integer> pendingWcoin = new HashMap<>();
    private final Map<UUID, Integer> pendingTokens = new HashMap<>();
    private final Map<UUID, List<ItemStack>> pendingItems = new HashMap<>();
    private final long startedAt = System.currentTimeMillis();
    private Location sessionAnchor;
    private int currentWave = 1;
    private int currentSection = 1;
    private int bossPhase = 1;
    private boolean bossSpawned = false;
    private boolean waitingTowerDecision = false;
    private boolean completed = false;

    public DungeonSession(DungeonDefinition definition, UUID leader, Location sessionAnchor, Collection<UUID> initialPlayers) {
        this.definition = definition;
        this.leader = leader;
        this.sessionAnchor = sessionAnchor == null ? null : sessionAnchor.clone();
        this.players.addAll(initialPlayers);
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
    public UUID getLeader()             { return leader; }
    public Set<UUID> getPlayers()       { return Collections.unmodifiableSet(players); }
    public long getStartedAt()          { return startedAt; }
    public Location getSessionAnchor()  { return sessionAnchor == null ? null : sessionAnchor.clone(); }
    public int getCurrentWave()         { return currentWave; }
    public int getCurrentSection()      { return currentSection; }
    public int getBossPhase()           { return bossPhase; }
    public boolean isBossSpawned()      { return bossSpawned; }
    public boolean isWaitingTowerDecision() { return waitingTowerDecision; }
    public boolean isCompleted()        { return completed; }

    public void markCompleted()         { completed = true; }
    public void markBossSpawned()       { bossSpawned = true; }
    public void nextWave()              { currentWave++; }
    public void nextSection()           { currentSection++; }
    public void resetSections()         { currentSection = 1; }
    public void nextBossPhase()         { bossPhase++; }
    public void resetBossPhase()        { bossPhase = 1; }
    public void setWaitingTowerDecision(boolean waiting) { waitingTowerDecision = waiting; }
    public void addPlayer(UUID uuid)    { players.add(uuid); }
    public void setSessionAnchor(Location anchor) { this.sessionAnchor = anchor == null ? null : anchor.clone(); }
    public void removePlayer(UUID uuid) {
        players.remove(uuid);
        returnLocations.remove(uuid);
        pendingWcoin.remove(uuid);
        pendingTokens.remove(uuid);
        pendingItems.remove(uuid);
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

    public void addPendingReward(UUID uuid, int wcoin, int tokens) {
        if (uuid == null) return;
        if (wcoin > 0) pendingWcoin.merge(uuid, wcoin, Integer::sum);
        if (tokens > 0) pendingTokens.merge(uuid, tokens, Integer::sum);
    }

    public int getPendingWcoin(UUID uuid) {
        return pendingWcoin.getOrDefault(uuid, 0);
    }

    public int getPendingTokens(UUID uuid) {
        return pendingTokens.getOrDefault(uuid, 0);
    }

    public Map<UUID, Integer> snapshotPendingWcoin() {
        return new HashMap<>(pendingWcoin);
    }

    public Map<UUID, Integer> snapshotPendingTokens() {
        return new HashMap<>(pendingTokens);
    }

    public void clearPending() {
        pendingWcoin.clear();
        pendingTokens.clear();
        pendingItems.clear();
    }

    public void addPendingItem(UUID uuid, ItemStack stack) {
        if (uuid == null || stack == null) return;
        pendingItems.computeIfAbsent(uuid, ignored -> new ArrayList<>()).add(stack.clone());
    }

    public List<ItemStack> consumePendingItems(UUID uuid) {
        List<ItemStack> items = pendingItems.remove(uuid);
        return items == null ? List.of() : List.copyOf(items);
    }
}
