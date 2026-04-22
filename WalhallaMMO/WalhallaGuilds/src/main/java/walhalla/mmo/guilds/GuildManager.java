package walhalla.mmo.guilds;

import walhalla.mmo.guilds.db.GuildDatabase;
import walhalla.mmo.guilds.model.Guild;
import walhalla.mmo.guilds.model.GuildLevels;
import walhalla.mmo.guilds.model.GuildRole;

import org.bukkit.plugin.Plugin;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory CRUD for guilds. One player can belong to at most one guild.
 */
public class GuildManager {

    private static final int MAX_GUILD_NAME_LENGTH = 20;
    private static final int MIN_GUILD_NAME_LENGTH = 3;

    private final GuildDatabase db;
    private Plugin plugin;
    /** guildId → Guild */
    private final Map<Integer, Guild> guilds = new ConcurrentHashMap<>();
    /** playerUUID → guildId (fast reverse lookup) */
    private final Map<UUID, Integer> playerGuildIndex = new ConcurrentHashMap<>();

    public GuildManager(GuildDatabase db) {
        this.db = db;
        for (Guild g : db.loadAllGuilds()) {
            guilds.put(g.getId(), g);
            g.getMembers().keySet().forEach(uuid -> playerGuildIndex.put(uuid, g.getId()));
        }
    }

    /** Called by WalhallaGuildsPlugin after construction to enable async persistence. */
    public void setPlugin(Plugin plugin) { this.plugin = plugin; }

    /** Schedules an async save of this guild. No-op if plugin reference is not set. */
    public void persistAsync(Guild guild) {
        if (plugin == null) { db.saveGuild(guild); return; }
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> db.saveGuild(guild));
    }

    // ── Queries ───────────────────────────────────────────────────────────────

    public Guild getGuildById(int id) { return guilds.get(id); }

    public Guild getGuildByName(String name) {
        for (Guild g : guilds.values())
            if (g.getName().equalsIgnoreCase(name)) return g;
        return null;
    }

    public Guild getGuildOf(UUID uuid) {
        Integer id = playerGuildIndex.get(uuid);
        return id == null ? null : guilds.get(id);
    }

    public boolean isInGuild(UUID uuid) { return playerGuildIndex.containsKey(uuid); }

    public Collection<Guild> getAllGuilds() { return Collections.unmodifiableCollection(guilds.values()); }

    // ── Mutation ──────────────────────────────────────────────────────────────

    public enum CreateResult { OK, ALREADY_IN_GUILD, NAME_TAKEN, NAME_INVALID, DB_ERROR }

    public CreateResult createGuild(UUID leaderUuid, String name) {
        if (isInGuild(leaderUuid)) return CreateResult.ALREADY_IN_GUILD;
        if (name.length() < MIN_GUILD_NAME_LENGTH || name.length() > MAX_GUILD_NAME_LENGTH
                || !name.matches("[A-Za-z0-9_]+"))
            return CreateResult.NAME_INVALID;
        if (getGuildByName(name) != null) return CreateResult.NAME_TAKEN;

        int id = db.insertGuild(name, leaderUuid);
        if (id < 0) return CreateResult.DB_ERROR;
        Guild g = new Guild(id, name, leaderUuid);
        guilds.put(id, g);
        playerGuildIndex.put(leaderUuid, id);
        db.saveGuild(g);
        return CreateResult.OK;
    }

    public enum InviteResult { OK, ALREADY_IN_GUILD, GUILD_NOT_FOUND, GUILD_FULL }

    public InviteResult addMember(int guildId, UUID uuid) {
        if (isInGuild(uuid)) return InviteResult.ALREADY_IN_GUILD;
        Guild g = guilds.get(guildId);
        if (g == null) return InviteResult.GUILD_NOT_FOUND;
        if (g.size() >= GuildLevels.maxMembersFor(g.getLevel())) return InviteResult.GUILD_FULL;
        g.addMember(uuid, GuildRole.RECLUTA);
        playerGuildIndex.put(uuid, guildId);
        db.saveGuild(g);
        return InviteResult.OK;
    }

    public boolean removeMember(int guildId, UUID uuid) {
        Guild g = guilds.get(guildId);
        if (g == null || !g.hasMember(uuid)) return false;
        g.removeMember(uuid);
        playerGuildIndex.remove(uuid);
        db.saveGuild(g);
        return true;
    }

    public boolean promoteToOfficer(int guildId, UUID uuid) {
        Guild g = guilds.get(guildId);
        if (g == null || !g.hasMember(uuid)) return false;
        GuildRole before = g.getRole(uuid);
        g.promoteToOfficer(uuid);
        GuildRole after = g.getRole(uuid);
        if (before == after) return false;
        db.saveGuild(g);
        return true;
    }

    public boolean transferLeadership(int guildId, UUID newLeader) {
        Guild g = guilds.get(guildId);
        if (g == null || !g.hasMember(newLeader)) return false;
        g.transferLeadership(newLeader);
        db.saveGuild(g);
        return true;
    }

    public boolean disbandGuild(int guildId) {
        Guild g = guilds.remove(guildId);
        if (g == null) return false;
        g.getMembers().keySet().forEach(playerGuildIndex::remove);
        db.deleteGuild(guildId);
        return true;
    }

    // ── Bank ──────────────────────────────────────────────────────────────────

    public boolean deposit(int guildId, long amount) {
        Guild g = guilds.get(guildId);
        if (g == null) return false;
        g.depositWcoin(amount);
        db.saveGuild(g);
        return true;
    }

    /** Returns true and deducts if guild has sufficient funds. */
    public boolean withdraw(int guildId, long amount) {
        Guild g = guilds.get(guildId);
        if (g == null) return false;
        if (!g.withdrawWcoin(amount)) return false;
        db.saveGuild(g);
        return true;
    }

    // ── Territory link ────────────────────────────────────────────────────────

    public void setGuildTerritory(int guildId, String territoryId) {
        Guild g = guilds.get(guildId);
        if (g == null) return;
        g.setTerritoryId(territoryId);
        db.saveGuild(g);
    }
}
