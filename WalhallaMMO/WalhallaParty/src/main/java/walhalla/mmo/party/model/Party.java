package walhalla.mmo.party.model;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * An in-memory party session. Parties are ephemeral — no DB persistence.
 * Max size is enforced by PartyManager.
 *
 * <p>Thread-safe: async chat listener iterates {@link #getMembers()} while
 * main-thread commands ({@code /party leave}, {@code /party kick}, quit handler)
 * mutate membership. All member state uses concurrent collections, and
 * {@link #getMembers()} returns a snapshot.
 */
public class Party {

    public static final int MAX_SIZE = 25;  // matches DungeonType.CORRUPTED.maxPlayers

    private UUID id;
    private volatile UUID leader;
    private final Set<UUID> members = ConcurrentHashMap.newKeySet();
    /** Whether party chat is the default channel for each member. */
    private final Set<UUID> partyChatEnabled = ConcurrentHashMap.newKeySet();

    public Party(UUID leader) {
        this.id = UUID.randomUUID();
        this.leader = leader;
        members.add(leader);
        partyChatEnabled.add(leader);
    }

    /** Hydration constructor — used by {@code PartyManager.loadFromDb()} to rehydrate persisted parties. */
    public Party(UUID id, UUID leader) {
        this.id = id;
        this.leader = leader;
        members.add(leader);
        partyChatEnabled.add(leader);
    }

    // ── Members ───────────────────────────────────────────────────────────────

    public synchronized boolean addMember(UUID uuid) {
        if (members.size() >= MAX_SIZE) return false;
        return members.add(uuid);
    }

    public synchronized void removeMember(UUID uuid) {
        members.remove(uuid);
        partyChatEnabled.remove(uuid);
    }

    public boolean hasMember(UUID uuid)       { return members.contains(uuid); }
    /** Returns an immutable snapshot — safe to iterate without holding any lock. */
    public Set<UUID> getMembers()             { return Set.copyOf(members); }
    public int size()                         { return members.size(); }
    public boolean isFull()                   { return members.size() >= MAX_SIZE; }

    // ── Leadership ────────────────────────────────────────────────────────────

    public UUID getLeader()                   { return leader; }
    public boolean isLeader(UUID uuid)        { return leader.equals(uuid); }

    /** Promotes next member if leader is removed. */
    public synchronized void promoteNextLeader() {
        UUID current = leader;
        for (UUID u : members) {
            if (!u.equals(current)) {
                leader = u;
                return;
            }
        }
    }

    public synchronized void setLeader(UUID uuid) {
        if (uuid == null || !members.contains(uuid)) return;
        this.leader = uuid;
    }

    // ── Party chat ────────────────────────────────────────────────────────────

    public boolean isPartyChatOn(UUID uuid)   { return partyChatEnabled.contains(uuid); }
    public void togglePartyChat(UUID uuid)    {
        if (!partyChatEnabled.remove(uuid)) partyChatEnabled.add(uuid);
    }
    public void setPartyChat(UUID uuid, boolean on) {
        if (on) partyChatEnabled.add(uuid); else partyChatEnabled.remove(uuid);
    }

    public void hydratePartyChat(Set<UUID> enabled) {
        partyChatEnabled.clear();
        if (enabled != null) partyChatEnabled.addAll(enabled);
    }

    // ── Identity ──────────────────────────────────────────────────────────────

    public UUID getId() { return id; }
}
