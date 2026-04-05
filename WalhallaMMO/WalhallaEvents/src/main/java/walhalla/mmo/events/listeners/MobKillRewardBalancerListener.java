package walhalla.mmo.events.listeners;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.metadata.MetadataValue;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Applies MMO-style reward tuning to mob kills:
 * - kill-streak reward scaling
 * - elite kill bonus
 * - anti-farm penalty for repetitive same-type kills in one chunk
 */
public class MobKillRewardBalancerListener implements Listener {

    private static final List<String> ELITE_METADATA_KEYS = List.of(
        "EliteMobs", "elite_mob", "elite", "EliteMobLevel", "elitemobs_level"
    );

    private final Plugin plugin;
    private final Map<UUID, RewardState> states = new HashMap<>();

    private final boolean streakEnabled;
    private final long streakWindowMs;
    private final int streakMaxSteps;
    private final double streakBonusPerKill;
    private final double streakCapMultiplier;

    private final boolean eliteEnabled;
    private final double eliteMultiplier;

    private final boolean antiFarmEnabled;
    private final long antiFarmWindowMs;
    private final int antiFarmThreshold;
    private final double antiFarmPenaltyMultiplier;
    private final double maxRewardMultiplier;

    public MobKillRewardBalancerListener(Plugin plugin) {
        this.plugin = plugin;

        var cfg = plugin.getConfig();
        this.streakEnabled = cfg.getBoolean("mob-kill-rewards.streak.enabled", true);
        this.streakWindowMs = Math.max(500L, cfg.getLong("mob-kill-rewards.streak.window-ms", 7000L));
        this.streakMaxSteps = Math.max(1, cfg.getInt("mob-kill-rewards.streak.max-steps", 20));
        this.streakBonusPerKill = clamp(
            cfg.getDouble("mob-kill-rewards.streak.bonus-per-kill", 0.03D),
            0.0D,
            1.0D
        );
        this.streakCapMultiplier = Math.max(1.0D,
            cfg.getDouble("mob-kill-rewards.streak.cap-multiplier", 1.75D));

        this.eliteEnabled = cfg.getBoolean("mob-kill-rewards.elite.enabled", true);
        this.eliteMultiplier = Math.max(1.0D,
            cfg.getDouble("mob-kill-rewards.elite.multiplier", 1.75D));

        this.antiFarmEnabled = cfg.getBoolean("mob-kill-rewards.anti-farm.enabled", true);
        this.antiFarmWindowMs = Math.max(500L,
            cfg.getLong("mob-kill-rewards.anti-farm.window-ms", 10_000L));
        this.antiFarmThreshold = Math.max(1,
            cfg.getInt("mob-kill-rewards.anti-farm.same-chunk-threshold", 5));
        this.antiFarmPenaltyMultiplier = clamp(
            cfg.getDouble("mob-kill-rewards.anti-farm.penalty-multiplier", 0.55D),
            0.05D,
            1.0D
        );
        this.maxRewardMultiplier = Math.max(1.0D,
            cfg.getDouble("integration.mob-kill.max-reward-multiplier", 3.0D));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMobKill(WalhallaMobKillEvent event) {
        Player killer = event.getKiller();
        UUID uuid = killer.getUniqueId();
        RewardState state = states.computeIfAbsent(uuid, _k -> new RewardState());

        long now = System.currentTimeMillis();

        double streakMult = 1.0D;
        if (streakEnabled) {
            if ((now - state.lastKillAt) <= streakWindowMs) {
                state.streak = Math.min(state.streak + 1, streakMaxSteps + 1);
            } else {
                state.streak = 1;
            }
            int effectiveSteps = Math.max(0, Math.min(streakMaxSteps, state.streak - 1));
            streakMult = Math.min(
                streakCapMultiplier,
                1.0D + (effectiveSteps * streakBonusPerKill)
            );
        } else {
            state.streak = 1;
        }
        state.lastKillAt = now;

        double eliteMult = 1.0D;
        if (eliteEnabled && isLikelyElite(event.getVictim())) {
            eliteMult = eliteMultiplier;
        }

        double antiFarmMult = 1.0D;
        if (antiFarmEnabled) {
            String chunkKey = chunkKey(event.getDeathLocation(), event.getVictimType());
            if ((now - state.lastFarmAt) <= antiFarmWindowMs
                && event.getVictimType() == state.lastVictimType
                && chunkKey.equals(state.lastChunkKey)) {
                state.sameChunkSameTypeKills++;
            } else {
                state.sameChunkSameTypeKills = 1;
            }
            state.lastFarmAt = now;
            state.lastVictimType = event.getVictimType();
            state.lastChunkKey = chunkKey;

            if (state.sameChunkSameTypeKills > antiFarmThreshold) {
                antiFarmMult = antiFarmPenaltyMultiplier;
            }
        }

        double localMult = streakMult * eliteMult * antiFarmMult;

        long xp = event.getBranchXpReward();
        if (xp > 0) {
            double effectiveMult = capLocalMultiplier(
                localMult,
                xp,
                event.getBaseBranchXpReward()
            );
            if (Math.abs(effectiveMult - 1.0D) > 0.0001D) {
                event.setBranchXpReward(Math.max(1L, Math.round(xp * effectiveMult)));
            }
        }

        long wcoin = event.getWcoinReward();
        if (wcoin > 0) {
            double effectiveMult = capLocalMultiplier(
                localMult,
                wcoin,
                event.getBaseWcoinReward()
            );
            if (Math.abs(effectiveMult - 1.0D) > 0.0001D) {
                event.setWcoinReward(Math.max(1L, Math.round(wcoin * effectiveMult)));
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private boolean isLikelyElite(LivingEntity entity) {
        for (String key : ELITE_METADATA_KEYS) {
            if (entity.hasMetadata(key)) return true;
        }
        for (MetadataValue metadata : entity.getMetadata("EliteMobs")) {
            if (metadata.asBoolean()) return true;
        }
        for (String tag : entity.getScoreboardTags()) {
            if (tag == null) continue;
            String lower = tag.toLowerCase(Locale.ROOT);
            if (lower.contains("elite") || lower.contains("elitemob")) return true;
        }
        if (entity.customName() == null) return false;
        String plain = LegacyComponentSerializer.legacySection().serialize(entity.customName());
        String lower = plain.toLowerCase(Locale.ROOT);
        return lower.contains("[elite]") || lower.contains("elite");
    }

    private String chunkKey(Location location, EntityType type) {
        Chunk chunk = location.getChunk();
        String world = location.getWorld() == null ? "world" : location.getWorld().getName();
        return world + ":" + chunk.getX() + ":" + chunk.getZ() + ":" + type.name();
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private double capLocalMultiplier(double localMultiplier, long currentReward, long baseReward) {
        if (localMultiplier <= 0.0D) return 0.0D;
        if (baseReward <= 0L) return Math.min(localMultiplier, maxRewardMultiplier);

        double preExistingMultiplier = Math.max(0.0001D, (double) currentReward / (double) baseReward);
        double composedMultiplier = preExistingMultiplier * localMultiplier;
        if (composedMultiplier <= maxRewardMultiplier) return localMultiplier;

        return Math.max(0.0D, maxRewardMultiplier / preExistingMultiplier);
    }

    private static final class RewardState {
        private long lastKillAt = 0L;
        private int streak = 0;
        private long lastFarmAt = 0L;
        private String lastChunkKey = "";
        private EntityType lastVictimType = EntityType.PIG;
        private int sameChunkSameTypeKills = 0;
    }
}
