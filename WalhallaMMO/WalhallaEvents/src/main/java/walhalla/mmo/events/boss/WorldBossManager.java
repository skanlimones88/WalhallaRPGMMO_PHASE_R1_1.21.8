package walhalla.mmo.events.boss;

import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.integration.IntegrationBus;
import walhalla.mmo.events.gloria.GloriaManager;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.*;

/**
 * Spawns, tracks and concludes World Boss encounters.
 */
public class WorldBossManager {

    /** Namespace for entity metadata to identify boss. */
    public static final String BOSS_META_KEY = "walhalla_world_boss";

    private final GloriaManager gloriaManager;
    private final Plugin plugin;

    /** bossEntityId → session */
    private final Map<UUID, WorldBossSession> activeSessions = new LinkedHashMap<>();

    public WorldBossManager(GloriaManager gloriaManager, Plugin plugin) {
        this.gloriaManager = gloriaManager;
        this.plugin = plugin;
    }

    // ── Spawn ─────────────────────────────────────────────────────────────────

    public WorldBossSession spawnBoss(WorldBossType type, Location location) {
        // Announce 10 min before spawn is handled by caller (scheduler).
        // Here we just do the actual spawn.
        LivingEntity entity = (LivingEntity) location.getWorld().spawnEntity(location, type.entityType);

        // Max HP
        var maxHpAttr = entity.getAttribute(Attribute.MAX_HEALTH);
        if (maxHpAttr != null) {
            maxHpAttr.setBaseValue(type.maxHp);
            entity.setHealth(type.maxHp);
        }

        // Custom name
        entity.customName(net.kyori.adventure.text.Component.text("§4§l[World Boss] §c" + type.displayName));
        entity.setCustomNameVisible(true);
        entity.setRemoveWhenFarAway(false);

        WorldBossSession session = new WorldBossSession(type, entity);
        activeSessions.put(entity.getUniqueId(), session);

        Bukkit.broadcastMessage("§c§l[World Boss] §e" + type.displayName
            + " §chas emerged! Find it in the §e"
            + (type == WorldBossType.DANGEROUS ? "Dangerous" : "Black") + " §czone!");

        // Schedule enrage if applicable
        if (type.enrageSeconds > 0) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!session.isConcluded() && !session.isEnraged()) {
                    session.setEnraged(true);
                    Bukkit.broadcastMessage("§c§l[World Boss] " + type.displayName + " has ENRAGED! Flee or die!");
                }
            }, (long) type.enrageSeconds * 20L);
        }

        return session;
    }

    // ── Damage recording ──────────────────────────────────────────────────────

    public void recordDamage(UUID entityId, Player attacker, double amount) {
        WorldBossSession session = activeSessions.get(entityId);
        if (session == null) return;

        // Guild key: use guildId from WalhallaAPI if the plugin is available
        String guildKey = resolveGuildKey(attacker);
        session.recordDamage(attacker.getUniqueId(), guildKey, amount);
    }

    public boolean isWorldBoss(UUID entityId) { return activeSessions.containsKey(entityId); }

    public WorldBossSession getSession(UUID entityId) { return activeSessions.get(entityId); }

    // ── Conclude (boss death) ─────────────────────────────────────────────────

    public void concludeBoss(UUID entityId) {
        WorldBossSession session = activeSessions.remove(entityId);
        if (session == null || session.isConcluded()) return;
        session.conclude();

        WorldBossType type = session.getType();
        double totalDamage  = session.getTotalDamage();

        Bukkit.broadcastMessage("§6§l[World Boss] §e" + type.displayName + " §6has been defeated!");

        if (totalDamage == 0) return;

        Map<String, Double> contributions = session.getGuildContributions();
        UUID topPlayer = session.getTopPlayer();

        // Reward guilds that met minimum contribution threshold
        for (Map.Entry<String, Double> e : contributions.entrySet()) {
            if (e.getValue() < type.minContribPercent) continue;
            long wcoinShare = Math.round(type.baseWcoinReward * e.getValue());

            // Distribute share equally among online guild members who participated
            giveWcoinToGuildParticipants(e.getKey(), session, wcoinShare);
        }

        // Gloria rewards: everyone who dealt ≥ minContrib % gets GLORIA_WORLD_BOSS
        Set<UUID> rewardedPlayers = new HashSet<>();
        for (Map.Entry<UUID, Double> e : session.getPlayerDamage().entrySet()) {
            double frac = totalDamage > 0 ? e.getValue() / totalDamage : 0;
            if (frac >= type.minContribPercent) {
                UUID uuid = e.getKey();
                gloriaManager.award(uuid, GloriaManager.GLORIA_WORLD_BOSS, "World Boss kill");
                rewardedPlayers.add(uuid);
                IntegrationBus.fireDailyObjectiveIncrement(uuid, "WORLD_EVENT", 1);
                IntegrationBus.fireQuestProgress(uuid, "KILL_BOSS", type.name(), 1);
            }
        }

        // Top damage player bonus
        if (topPlayer != null && rewardedPlayers.contains(topPlayer)) {
            gloriaManager.award(topPlayer, GloriaManager.GLORIA_WORLD_BOSS_TOP, "Top World Boss damage");
            Player topOnline = Bukkit.getPlayer(topPlayer);
            if (topOnline != null) {
                Bukkit.broadcastMessage("§6[World Boss] §e" + topOnline.getName()
                    + " §6dealt the most damage to " + type.displayName + "!");
            }
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String resolveGuildKey(Player player) {
        try {
            // Try to get guild from WalhallaAPI (guilds module might not be loaded)
            var guildsPlugin = Bukkit.getPluginManager().getPlugin("WalhallaGuilds");
            if (guildsPlugin instanceof walhalla.mmo.guilds.WalhallaGuildsPlugin wgp) {
                var guild = wgp.getGuildManager().getGuildOf(player.getUniqueId());
                if (guild != null) return "guild:" + guild.getId();
            }
        } catch (Exception ignored) {}
        return "solo:" + player.getUniqueId();
    }

    private void giveWcoinToGuildParticipants(String guildKey, WorldBossSession session, long totalWcoin) {
        // Collect participants that belong to this guild key
        List<UUID> participants = new ArrayList<>();
        for (Map.Entry<UUID, Double> e : session.getPlayerDamage().entrySet()) {
            UUID uuid = e.getKey();
            Player online = Bukkit.getPlayer(uuid);
            if (online == null) continue;
            if (resolveGuildKey(online).equals(guildKey)) participants.add(uuid);
        }
        if (participants.isEmpty()) return;
        long perPlayer = Math.max(1, totalWcoin / participants.size());
        for (UUID uuid : participants) {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null) {
                WalhallaAPI.get().getEconomy().awardWcoin(
                    online,
                    perPlayer,
                    "world_boss:" + session.getType().name().toLowerCase(Locale.ROOT)
                );
            }
        }
    }
}
