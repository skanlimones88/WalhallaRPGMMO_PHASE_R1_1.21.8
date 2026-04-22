package walhalla.mmo.party;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import walhalla.mmo.party.db.PartyDatabase;
import walhalla.mmo.party.model.Party;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Central in-memory store for active parties and pending invites.
 */
public class PartyManager {

    private final PartyDatabase db;
    private final Plugin plugin;

    public PartyManager(PartyDatabase db, Plugin plugin) {
        this.db = db;
        this.plugin = plugin;
    }

    private static final String TEAM_PREFIX = "pt_";

    private static final long TP_REQUEST_TTL_MS = 30_000L;
    private record TpRequest(UUID requester, long expiresAt) {
        boolean isExpired() { return System.currentTimeMillis() > expiresAt; }
    }

    private static final long INVITE_TTL_MS = 60_000L;

    private record PendingInvite(UUID inviter, long expiresAt) {
        boolean isExpired() { return System.currentTimeMillis() > expiresAt; }
    }

    /** playerUUID -> Party */
    private final Map<UUID, Party> playerParty = new ConcurrentHashMap<>();
    /** inviteeUUID -> pending invite (inviter + expiry) */
    private final Map<UUID, PendingInvite> pendingInvites = new ConcurrentHashMap<>();
    /** targetUUID -> pending TP request (BUG-022: consent-based teleport) */
    private final Map<UUID, TpRequest> pendingTpRequests = new ConcurrentHashMap<>();

    // ── Persistence helpers ───────────────────────────────────────────────────

    /**
     * Snapshot on the calling (main) thread, then write async.
     * NEVER iterate party state inside the async lambda.
     */
    private void persistAsync(Party party) {
        if (db == null || plugin == null) return;
        // Snapshot on calling thread (main) before going async
        UUID id = party.getId();
        UUID leader = party.getLeader();
        Set<UUID> members = party.getMembers(); // immutable snapshot
        Map<UUID, Boolean> chat = new HashMap<>();
        for (UUID u : members) chat.put(u, party.isPartyChatOn(u));
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () ->
            db.saveParty(new PartyDatabase.PartySnapshot(id, leader, chat)));
    }

    private void deleteAsync(UUID partyId) {
        if (db == null || plugin == null) return;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () ->
            db.deleteParty(partyId));
    }

    /**
     * Rehydrate all persisted parties from DB. Called synchronously on startup
     * before any player is online, so the tiny data set is acceptable.
     *
     * @return number of parties loaded
     */
    public int loadFromDb() {
        if (db == null) return 0;
        int count = 0;
        for (PartyDatabase.PartySnapshot snap : db.loadAllParties()) {
            if (snap.members().isEmpty()) {
                db.deleteParty(snap.partyId()); // orphan row, clean up
                continue;
            }
            if (!snap.members().containsKey(snap.leader())) continue; // corrupt row, skip

            Party party = new Party(snap.partyId(), snap.leader());
            for (Map.Entry<UUID, Boolean> entry : snap.members().entrySet()) {
                if (!entry.getKey().equals(snap.leader())) party.addMember(entry.getKey());
                party.setPartyChat(entry.getKey(), Boolean.TRUE.equals(entry.getValue()));
            }
            for (UUID m : party.getMembers()) playerParty.put(m, party);
            count++;
        }
        return count;
    }

    // Lookup

    public Party getParty(UUID uuid)          { return playerParty.get(uuid); }
    public boolean isInParty(UUID uuid)       { return playerParty.containsKey(uuid); }
    public boolean hasInvite(UUID uuid)       { return pendingInvites.containsKey(uuid); }

    public boolean areInSameParty(UUID first, UUID second) {
        if (first == null || second == null) return false;
        Party a = playerParty.get(first);
        Party b = playerParty.get(second);
        return a != null && a == b;
    }

    /** Returns all members of the given player's party, or just the player if solo. */
    public List<UUID> getPartyMembers(UUID uuid) {
        Party p = playerParty.get(uuid);
        return p == null ? List.of(uuid) : new ArrayList<>(p.getMembers());
    }

    // Invite flow

    public enum InviteResult { OK, ALREADY_IN_PARTY, TARGET_IN_PARTY, PARTY_FULL, SELF }

    public InviteResult invite(Player inviter, Player target) {
        if (inviter.getUniqueId().equals(target.getUniqueId())) return InviteResult.SELF;
        if (isInParty(target.getUniqueId()))                    return InviteResult.TARGET_IN_PARTY;
        Party p = playerParty.get(inviter.getUniqueId());
        if (p != null && !p.isLeader(inviter.getUniqueId()))
            return InviteResult.ALREADY_IN_PARTY; // only leader invites
        if (p != null && p.isFull())                            return InviteResult.PARTY_FULL;

        // Overwrite any stale invite intentionally — the newest invite wins.
        pendingInvites.put(target.getUniqueId(),
            new PendingInvite(inviter.getUniqueId(),
                System.currentTimeMillis() + INVITE_TTL_MS));
        return InviteResult.OK;
    }

    public enum AcceptResult { OK, NO_INVITE, PARTY_FULL, ALREADY_IN_PARTY, INVITER_UNAVAILABLE }

    public AcceptResult accept(Player acceptor) {
        if (isInParty(acceptor.getUniqueId())) {
            pendingInvites.remove(acceptor.getUniqueId());
            return AcceptResult.ALREADY_IN_PARTY;
        }

        PendingInvite invite = pendingInvites.remove(acceptor.getUniqueId());
        if (invite == null || invite.isExpired()) return AcceptResult.NO_INVITE;
        UUID inviterUuid = invite.inviter();

        Player inviter = Bukkit.getPlayer(inviterUuid);
        if (inviter == null || !inviter.isOnline()) return AcceptResult.INVITER_UNAVAILABLE;

        Party party = playerParty.get(inviterUuid);
        if (party != null && !party.isLeader(inviterUuid)) {
            // Inviter is no longer leader of the party they invited from.
            // Reject rather than silently adding acceptor to a different leader's party.
            return AcceptResult.INVITER_UNAVAILABLE;
        }
        if (party == null) {
            party = new Party(inviterUuid);
            playerParty.put(inviterUuid, party);
            syncPartyTeam(party);
        }

        if (party.isFull()) return AcceptResult.PARTY_FULL;
        if (!party.addMember(acceptor.getUniqueId())) return AcceptResult.PARTY_FULL;
        playerParty.put(acceptor.getUniqueId(), party);
        syncPartyTeam(party);
        persistAsync(party);
        return AcceptResult.OK;
    }

    public void denyInvite(UUID uuid) {
        pendingInvites.remove(uuid);
    }

    // Leave / disband

    /**
     * Remove a player from their party. If they were the leader, promote next member.
     * If party drops to 1, disband it.
     *
     * @return the party that was modified (for broadcast), or null if not in party
     */
    public Party leave(UUID uuid) {
        Party party = playerParty.get(uuid);
        if (party == null) return null;

        playerParty.remove(uuid);
        boolean wasLeader = party.isLeader(uuid);
        party.removeMember(uuid);

        if (party.size() <= 1) {
            UUID id = party.getId();
            new HashSet<>(party.getMembers()).forEach(playerParty::remove);
            deletePartyTeam(party);
            deleteAsync(id);
            return party;
        }

        if (wasLeader) {
            party.promoteNextLeader();
        }
        syncPartyTeam(party);
        persistAsync(party);
        return party;
    }

    /** Disband entire party (leader only action). */
    public Party disband(UUID leaderUuid) {
        Party party = playerParty.get(leaderUuid);
        if (party == null || !party.isLeader(leaderUuid)) return null;
        UUID id = party.getId();
        new HashSet<>(party.getMembers()).forEach(playerParty::remove);
        deletePartyTeam(party);
        deleteAsync(id);
        return party;
    }

    public boolean kick(UUID leaderUuid, UUID targetUuid) {
        Party party = playerParty.get(leaderUuid);
        if (party == null || !party.isLeader(leaderUuid)) return false;
        if (!party.hasMember(targetUuid)) return false;

        party.removeMember(targetUuid);
        playerParty.remove(targetUuid);

        if (party.size() <= 1) {
            UUID id = party.getId();
            new HashSet<>(party.getMembers()).forEach(playerParty::remove);
            deletePartyTeam(party);
            deleteAsync(id);
        } else {
            syncPartyTeam(party);
            persistAsync(party);
        }
        return true;
    }

    // Teleport consent (BUG-022)

    public void requestTp(UUID requester, UUID target) {
        pendingTpRequests.put(target, new TpRequest(requester, System.currentTimeMillis() + TP_REQUEST_TTL_MS));
    }

    /** @return requester UUID, or null if no valid non-expired request */
    public UUID acceptTp(UUID target) {
        TpRequest req = pendingTpRequests.remove(target);
        if (req == null || req.isExpired()) return null;
        return req.requester();
    }

    /** @return requester UUID for notification, or null */
    public UUID denyTp(UUID target) {
        TpRequest req = pendingTpRequests.remove(target);
        return (req != null && !req.isExpired()) ? req.requester() : null;
    }

    // Lifecycle hooks

    public Party onPlayerQuit(UUID uuid) {
        pendingInvites.remove(uuid);
        pendingTpRequests.remove(uuid);
        return leave(uuid);
    }

    public void onPlayerJoin(UUID uuid) {
        Party party = playerParty.get(uuid);
        if (party != null) {
            syncPartyTeam(party);
        }
    }

    // Chat toggle

    /**
     * Toggle party chat for a player and persist the party state.
     * Callers should use this instead of calling {@link walhalla.mmo.party.model.Party#togglePartyChat(UUID)} directly.
     */
    public void togglePartyChat(UUID playerUuid) {
        Party party = playerParty.get(playerUuid);
        if (party == null) return;
        party.togglePartyChat(playerUuid);
        persistAsync(party);
    }

    // Broadcast helpers

    public void broadcast(Party party, String message) {
        for (UUID uuid : party.getMembers()) {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null) online.sendMessage(message);
        }
    }

    public void broadcastExcept(Party party, UUID exclude, String message) {
        for (UUID uuid : party.getMembers()) {
            if (uuid.equals(exclude)) continue;
            Player online = Bukkit.getPlayer(uuid);
            if (online != null) online.sendMessage(message);
        }
    }

    private void syncPartyTeam(Party party) {
        Scoreboard board = getMainScoreboard();
        if (board == null || party == null) return;

        String teamId = teamName(party);
        Team team = board.getTeam(teamId);
        if (team == null) {
            team = board.registerNewTeam(teamId);
            team.setAllowFriendlyFire(false);
            team.setCanSeeFriendlyInvisibles(true);
        }

        Set<String> onlineNames = party.getMembers().stream()
            .map(Bukkit::getPlayer)
            .filter(Objects::nonNull)
            .map(Player::getName)
            .collect(Collectors.toSet());

        for (String existing : new HashSet<>(team.getEntries())) {
            if (!onlineNames.contains(existing)) {
                team.removeEntry(existing);
            }
        }
        for (String name : onlineNames) {
            if (!team.hasEntry(name)) {
                team.addEntry(name);
            }
        }
    }

    private void deletePartyTeam(Party party) {
        Scoreboard board = getMainScoreboard();
        if (board == null || party == null) return;
        Team team = board.getTeam(teamName(party));
        if (team != null) {
            team.unregister();
        }
    }

    private Scoreboard getMainScoreboard() {
        var manager = Bukkit.getScoreboardManager();
        return manager == null ? null : manager.getMainScoreboard();
    }

    private String teamName(Party party) {
        String compact = party.getId().toString().replace("-", "");
        String suffix = compact.length() > 12 ? compact.substring(0, 12) : compact;
        return TEAM_PREFIX + suffix;
    }
}
