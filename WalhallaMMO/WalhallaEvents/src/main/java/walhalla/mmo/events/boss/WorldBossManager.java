package walhalla.mmo.events.boss;

import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.integration.IntegrationBus;
import walhalla.mmo.events.gloria.GloriaManager;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Spawns, tracks and concludes World Boss encounters.
 */
public class WorldBossManager {

    /** Namespace for entity metadata to identify boss. */
    public static final String BOSS_META_KEY = "walhalla_world_boss";

    /** PDC key set on the spawned entity so other modules can detect boss entities. */
    public static final org.bukkit.NamespacedKey BOSS_PDC_KEY =
        new org.bukkit.NamespacedKey("walhalla", "world_boss");

    private final GloriaManager gloriaManager;
    private final Plugin plugin;

    /** bossEntityId → session */
    private final ConcurrentMap<UUID, WorldBossSession> activeSessions = new ConcurrentHashMap<>();

    public WorldBossManager(GloriaManager gloriaManager, Plugin plugin) {
        this.gloriaManager = gloriaManager;
        this.plugin = plugin;
    }

    // ── Spawn ─────────────────────────────────────────────────────────────────

    public WorldBossSession spawnBoss(WorldBossType type, Location location) {
        if (location == null || location.getWorld() == null) {
            plugin.getLogger().warning("World Boss spawn aborted: invalid location for type " + type);
            return null;
        }
        location.getChunk().load(true);

        org.bukkit.entity.Entity spawned = location.getWorld().spawnEntity(location, type.entityType);
        if (!(spawned instanceof LivingEntity entity)) {
            plugin.getLogger().warning("World Boss spawn aborted: entityType " + type.entityType + " did not yield a LivingEntity");
            if (spawned != null) spawned.remove();
            return null;
        }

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

        // Tag entity so DamageListener can skip regular mob-kill rewards for bosses.
        entity.getPersistentDataContainer().set(
            BOSS_PDC_KEY,
            org.bukkit.persistence.PersistentDataType.BYTE,
            (byte) 1
        );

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
        if (session == null) return;
        // Atomic single-winner: only the first caller proceeds.
        if (!session.tryConclude()) return;

        WorldBossType type = session.getType();
        double totalDamage  = session.getTotalDamage();

        Bukkit.broadcastMessage("§6§l[World Boss] §e" + type.displayName + " §6has been defeated!");

        if (totalDamage == 0) return;

        Map<String, Double> contributions = session.getGuildContributions();
        UUID topPlayer = session.getTopPlayer();

        // Reward guilds that met minimum contribution threshold
        for (Map.Entry<String, Double> e : contributions.entrySet()) {
            if (e.getValue() < type.minContribPercent) continue;
            long guildShare = Math.round(type.baseWcoinReward * e.getValue());
            if (guildShare <= 0) continue;

            // Distribute share among participating online members (no rounding loss).
            Map<UUID, Long> payouts = buildGuildParticipantPayouts(e.getKey(), session, guildShare);
            payouts.forEach((uuid, basePayout) -> {
                Player participant = Bukkit.getPlayer(uuid);
                if (participant == null || !participant.isOnline()) return;

                String weaponKey = WalhallaAPI.get().getWeaponPath()
                    .getWeaponKey(participant.getInventory().getItemInMainHand());
                Branch branch = weaponKeyToBranch(weaponKey);

                // Route world-boss kills through the shared bus so Zones/Quests/Dailies/Visuals can react.
                var mobKillEvent = IntegrationBus.fireMobKill(
                    participant,
                    session.getEntity(),
                    weaponKey,
                    branch,
                    0L,
                    basePayout
                );
                if (mobKillEvent.isCancelled()) return;

                long finalPayout = mobKillEvent.getWcoinReward();
                if (finalPayout > 0) {
                    WalhallaAPI.get().getEconomy().awardWcoin(
                        participant,
                        finalPayout,
                        "world_boss:" + session.getType().name().toLowerCase(Locale.ROOT)
                    );
                }

                long branchXp = mobKillEvent.getBranchXpReward();
                if (mobKillEvent.getBranch() != null && branchXp > 0) {
                    WalhallaAPI.get().getBranch().grantXP(participant, mobKillEvent.getBranch(), branchXp);
                }
            });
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
                IntegrationBus.fireGuildContribution(uuid, "WORLDBOSS_PARTICIPATE");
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

    private Map<UUID, Long> buildGuildParticipantPayouts(String guildKey, WorldBossSession session, long totalWcoin) {
        if (totalWcoin <= 0) return Map.of();

        // Collect participants that belong to this guild key
        List<UUID> participants = new ArrayList<>();
        for (Map.Entry<UUID, Double> e : session.getPlayerDamage().entrySet()) {
            UUID uuid = e.getKey();
            Player online = Bukkit.getPlayer(uuid);
            if (online == null) continue;
            if (resolveGuildKey(online).equals(guildKey)) participants.add(uuid);
        }
        if (participants.isEmpty()) return Map.of();

        participants.sort(Comparator.comparing(UUID::toString));

        long base = totalWcoin / participants.size();
        long remainder = totalWcoin % participants.size();

        Map<UUID, Long> payouts = new LinkedHashMap<>();
        for (UUID uuid : participants) {
            long payout = base + (remainder > 0 ? 1L : 0L);
            if (remainder > 0) remainder--;
            if (payout > 0) {
                payouts.put(uuid, payout);
            }
        }
        return payouts;
    }

    private Branch weaponKeyToBranch(String key) {
        if (key == null) return null;
        return switch (key) {
            case "SWORD", "AXE", "HAMMER" -> Branch.GUERRERO;
            case "BOW" -> Branch.CAZADOR;
            case "STAFF" -> Branch.MAGO;
            default -> null;
        };
    }
}
