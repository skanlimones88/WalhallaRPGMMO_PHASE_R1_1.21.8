package walhalla.mmo.guilds;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import walhalla.mmo.core.integration.IntegrationBus;
import walhalla.mmo.guilds.db.GuildDatabase;
import walhalla.mmo.guilds.model.Guild;
import walhalla.mmo.guilds.model.GuildTerritory;

import java.util.Collection;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages conquerable territories in Black zones.
 * Territories are defined in DB / loaded at startup.
 * Conquest is only possible during Prime Time.
 */
public class TerritoryManager {

    private static final long ATTACK_COST_ZERO_TERRITORIES = 500L;
    private static final long ATTACK_COST_ONE_TERRITORY = 2_000L;
    private static final long ATTACK_COST_TWO_TERRITORIES = 5_000L;
    private static final long ATTACK_COST_THREE_PLUS_TERRITORIES = 10_000L;
    private static final long SUCCESS_REFUND_PERCENT = 80L;

    private final GuildDatabase db;
    private final GuildManager guildManager;
    private final Plugin plugin;
    private final ConquestConfig conquestConfig;
    private final TerritoryDefaults territoryDefaults;
    /** territoryId → GuildTerritory */
    private final Map<String, GuildTerritory> territories = new ConcurrentHashMap<>();
    /** territoryId → last conquest timestamp ms */
    private final Map<String, Long> territoryLastConquest = new ConcurrentHashMap<>();
    /** memberUUID → zone presence snapshot */
    private final Map<UUID, PresenceState> zonePresence = new ConcurrentHashMap<>();

    private BukkitTask presenceTask;
    private volatile boolean zoneBridgeUnavailable = false;
    private volatile Object zoneManagerBridge;
    private volatile java.lang.reflect.Method zoneGetPlayerZone;
    private volatile java.lang.reflect.Method zoneGetId;

    public TerritoryManager(GuildDatabase db, GuildManager guildManager, Plugin plugin, FileConfiguration config) {
        this.db = db;
        this.guildManager = guildManager;
        this.plugin = plugin;
        this.conquestConfig = new ConquestConfig(
            Math.max(1, config.getInt("conquest.min-members", 3)),
            Math.max(1_000L, config.getLong("conquest.min-presence-ms", 300_000L)),
            Math.max(10_000L, config.getLong("conquest.cooldown-ms", 86_400_000L)),
            Math.max(0L, config.getLong("conquest.gloria-bonus", 500L)),
            Math.max(0L, config.getLong("conquest.wcoin-bonus", 5_000L))
        );
        this.territoryDefaults = new TerritoryDefaults(
            clamp(config.getDouble("territory-bonuses.xp-bonus", 0.10D), 0.0D, 1.0D),
            clamp(config.getDouble("territory-bonuses.wcoin-bonus", 0.05D), 0.0D, 1.0D),
            Math.max(0, Math.min(1000, config.getInt("territory-bonuses.market-tax-reduction-bps", 100)))
        );
        for (GuildTerritory t : db.loadAllTerritories()) {
            // Backfill defaults for legacy rows that had no mechanic bonuses.
            if (t.getXpBonus() == 0.0 && t.getWcoinBonus() == 0.0 && t.getMarketTaxReductionBps() == 0) {
                applyTerritoryDefaults(t);
                db.saveTerritory(t);
            }
            territories.put(t.getId(), t);
        }
        startPresenceTracker();
    }

    // ── Queries ───────────────────────────────────────────────────────────────

    public GuildTerritory getTerritory(String id) { return territories.get(id); }

    public Collection<GuildTerritory> getAllTerritories() {
        return Collections.unmodifiableCollection(territories.values());
    }

    public GuildTerritory getTerritoryOwnedBy(int guildId) {
        for (GuildTerritory t : territories.values())
            if (t.getOwnerGuildId() == guildId) return t;
        return null;
    }

    /**
     * Releases ownership of the territory currently owned by this guild, if any.
     * Returns true when a territory was found and persisted as unowned.
     */
    public boolean releaseTerritoryOwnedBy(int guildId) {
        GuildTerritory territory = getTerritoryOwnedBy(guildId);
        if (territory == null) {
            return false;
        }
        territory.setOwnerGuildId(-1);
        db.saveTerritory(territory);
        return true;
    }

    /**
     * If the member belongs to the guild that owns the given zone territory,
     * returns that territory (used for zone reward bonuses).
     */
    public Optional<GuildTerritory> getOwnedTerritoryForMemberInZone(UUID memberUuid, String zoneId) {
        if (memberUuid == null || zoneId == null || zoneId.isBlank()) return Optional.empty();
        Guild guild = guildManager.getGuildOf(memberUuid);
        if (guild == null) return Optional.empty();
        GuildTerritory territory = territories.get(zoneId);
        if (territory == null) return Optional.empty();
        if (territory.getOwnerGuildId() != guild.getId()) return Optional.empty();
        return Optional.of(territory);
    }

    /**
     * Returns the guild ID that owns the territory the given player is currently in,
     * based on the zone-presence snapshot (updated every 10 s).
     * Returns {@code -1} if the player is not in any owned territory.
     */
    public int getTerritoryOwnerGuildIdAt(UUID playerUuid) {
        if (playerUuid == null) return -1;
        PresenceState state = zonePresence.get(playerUuid);
        if (state == null) return -1;
        GuildTerritory territory = territories.get(state.zoneId());
        if (territory == null) return -1;
        return territory.getOwnerGuildId(); // -1 if unowned
    }

    /**
     * Returns market tax reduction (basis points) granted by the guild territory
     * currently owned by this member's guild.
     */
    public int getMarketTaxReductionBps(UUID memberUuid) {
        Guild guild = guildManager.getGuildOf(memberUuid);
        if (guild == null || guild.getTerritoryId() == null) return 0;
        GuildTerritory territory = territories.get(guild.getTerritoryId());
        if (territory == null || territory.getOwnerGuildId() != guild.getId()) return 0;
        return territory.getMarketTaxReductionBps();
    }

    // ── Admin: register territory ─────────────────────────────────────────────

    public void registerTerritory(String id, String displayName) {
        GuildTerritory t = new GuildTerritory(id, displayName);
        applyTerritoryDefaults(t);
        territories.put(id, t);
        db.saveTerritory(t);
    }

    // ── Conquest ─────────────────────────────────────────────────────────────

    public enum ConquestResult {
        OK,
        TERRITORY_NOT_FOUND,
        NOT_PRIME_TIME,
        ALREADY_OWNED_BY_SELF,
        GUILD_NOT_FOUND,
        NOT_ENOUGH_PRESENT_MEMBERS,
        ON_COOLDOWN,
        INSUFFICIENT_GUILD_BANK
    }

    /**
     * Attempt to conquer a territory.
     * Succeeds only during Prime Time.
     * Previous owner loses the territory reference.
     */
    public ConquestResult conquer(String territoryId, int attackerGuildId) {
        GuildTerritory t = territories.get(territoryId);
        if (t == null) return ConquestResult.TERRITORY_NOT_FOUND;
        if (!t.isInPrimeTime()) return ConquestResult.NOT_PRIME_TIME;
        if (t.getOwnerGuildId() == attackerGuildId) return ConquestResult.ALREADY_OWNED_BY_SELF;
        Guild attackerGuild = guildManager.getGuildById(attackerGuildId);
        if (attackerGuild == null) return ConquestResult.GUILD_NOT_FOUND;

        long now = System.currentTimeMillis();
        long lastConquestAt = territoryLastConquest.getOrDefault(territoryId, 0L);
        if ((now - lastConquestAt) < conquestConfig.cooldownMs()) {
            return ConquestResult.ON_COOLDOWN;
        }

        int present = countEligiblePresence(attackerGuild, territoryId, now);
        if (present < conquestConfig.minMembers()) {
            return ConquestResult.NOT_ENOUGH_PRESENT_MEMBERS;
        }

        int ownedTerritories = countTerritoriesOwnedBy(attackerGuildId);
        long attackCost = attackCostForOwnedTerritories(ownedTerritories);
        if (attackCost > 0 && !guildManager.withdraw(attackerGuildId, attackCost)) {
            return ConquestResult.INSUFFICIENT_GUILD_BANK;
        }

        // Strip previous owner
        int previousOwner = t.getOwnerGuildId();
        if (previousOwner >= 0) {
            Guild prev = guildManager.getGuildById(previousOwner);
            if (prev != null) guildManager.setGuildTerritory(prev.getId(), null);
        }

        // Assign new owner
        t.setOwnerGuildId(attackerGuildId);
        db.saveTerritory(t);
        guildManager.setGuildTerritory(attackerGuildId, territoryId);
        territoryLastConquest.put(territoryId, now);

        long attackRefund = (attackCost * SUCCESS_REFUND_PERCENT) / 100L;
        if (attackRefund > 0) {
            guildManager.deposit(attackerGuildId, attackRefund);
        }
        if (conquestConfig.wcoinBonus() > 0) {
            guildManager.deposit(attackerGuildId, conquestConfig.wcoinBonus());
        }
        if (conquestConfig.gloriaBonus() > 0) {
            for (UUID member : attackerGuild.getMembers().keySet()) {
                IntegrationBus.fireGloriaAward(member, conquestConfig.gloriaBonus(), "guild_conquest");
            }
        }
        // Guild contribution: CANON §10 grants +500 GEXP to the conquering guild (fire once,
        // via any present member — XPManager resolves by member → guild).
        UUID anyMember = attackerGuild.getMembers().keySet().stream().findFirst().orElse(null);
        if (anyMember != null) {
            IntegrationBus.fireGuildContribution(anyMember, "TERRITORY_CONQUEST");
        }

        Bukkit.broadcastMessage(
            "§6[Conquest] §e" + attackerGuild.getName()
                + " §aha conquistado §f" + t.getDisplayName() + "§a."
        );

        return ConquestResult.OK;
    }

    // ── Prime Time setting (leader only) ─────────────────────────────────────

    /** Set the prime time hour for a territory this guild owns. */
    public boolean setPrimeTime(String territoryId, int ownerGuildId, int hour) {
        GuildTerritory t = territories.get(territoryId);
        if (t == null || t.getOwnerGuildId() != ownerGuildId) return false;
        t.setPrimeTimeHour(hour);
        db.saveTerritory(t);
        return true;
    }

    public void shutdown() {
        if (presenceTask != null) {
            presenceTask.cancel();
            presenceTask = null;
        }
        zonePresence.clear();
    }

    private void applyTerritoryDefaults(GuildTerritory territory) {
        territory.setXpBonus(territoryDefaults.xpBonus());
        territory.setWcoinBonus(territoryDefaults.wcoinBonus());
        territory.setMarketTaxReductionBps(territoryDefaults.marketTaxReductionBps());
    }

    private int countEligiblePresence(Guild guild, String territoryId, long now) {
        refreshPresenceSnapshots();
        int present = 0;
        for (UUID member : guild.getMembers().keySet()) {
            PresenceState state = zonePresence.get(member);
            if (state == null) continue;
            if (!territoryId.equalsIgnoreCase(state.zoneId())) continue;
            if ((now - state.sinceMs()) < conquestConfig.minPresenceMs()) continue;
            Player online = Bukkit.getPlayer(member);
            if (online == null || !online.isOnline()) continue;
            present++;
        }
        return present;
    }

    private void startPresenceTracker() {
        presenceTask = plugin.getServer().getScheduler().runTaskTimer(
            plugin,
            this::refreshPresenceSnapshots,
            20L,
            20L * 10
        );
    }

    private void refreshPresenceSnapshots() {
        long now = System.currentTimeMillis();
        Set<UUID> seen = ConcurrentHashMap.newKeySet();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            seen.add(player.getUniqueId());
            String zoneId = resolveCurrentZoneId(player);
            if (zoneId == null || !territories.containsKey(zoneId)) {
                zonePresence.remove(player.getUniqueId());
                continue;
            }
            PresenceState current = zonePresence.get(player.getUniqueId());
            if (current == null || !zoneId.equalsIgnoreCase(current.zoneId())) {
                zonePresence.put(player.getUniqueId(), new PresenceState(zoneId, now));
            }
        }
        zonePresence.keySet().removeIf(uuid -> !seen.contains(uuid));
    }

    private String resolveCurrentZoneId(Player player) {
        if (zoneBridgeUnavailable) return null;
        try {
            if (zoneManagerBridge == null || zoneGetPlayerZone == null || zoneGetId == null) {
                Plugin zonesPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaZones");
                if (zonesPlugin == null || !zonesPlugin.isEnabled()) return null;
                java.lang.reflect.Method getZoneManager = zonesPlugin.getClass().getMethod("getZoneManager");
                Object zoneManager = getZoneManager.invoke(zonesPlugin);
                if (zoneManager == null) return null;
                zoneManagerBridge = zoneManager;
                zoneGetPlayerZone = zoneManager.getClass().getMethod("getPlayerZone", Player.class);
                zoneGetId = Class.forName("walhalla.mmo.zones.api.Zone").getMethod("getId");
            }
            Object zone = zoneGetPlayerZone.invoke(zoneManagerBridge, player);
            if (zone == null) return null;
            Object id = zoneGetId.invoke(zone);
            if (id == null) return null;
            return String.valueOf(id);
        } catch (Exception e) {
            zoneBridgeUnavailable = true;
            plugin.getLogger().warning("[WalhallaGuilds] Zone bridge unavailable: " + e.getMessage());
            return null;
        }
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private int countTerritoriesOwnedBy(int guildId) {
        int count = 0;
        for (GuildTerritory territory : territories.values()) {
            if (territory.getOwnerGuildId() == guildId) {
                count++;
            }
        }
        return count;
    }

    private long attackCostForOwnedTerritories(int ownedTerritories) {
        if (ownedTerritories <= 0) return ATTACK_COST_ZERO_TERRITORIES;
        if (ownedTerritories == 1) return ATTACK_COST_ONE_TERRITORY;
        if (ownedTerritories == 2) return ATTACK_COST_TWO_TERRITORIES;
        return ATTACK_COST_THREE_PLUS_TERRITORIES;
    }

    private record ConquestConfig(
        int minMembers,
        long minPresenceMs,
        long cooldownMs,
        long gloriaBonus,
        long wcoinBonus
    ) {}

    private record TerritoryDefaults(
        double xpBonus,
        double wcoinBonus,
        int marketTaxReductionBps
    ) {}

    private record PresenceState(String zoneId, long sinceMs) {}
}
