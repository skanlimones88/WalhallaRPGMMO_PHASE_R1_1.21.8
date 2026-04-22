package walhalla.mmo.combat.tracking;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks damage contribution per mob so assists can receive credit/rewards.
 */
public class MobContributionTracker {

    private final Map<UUID, ContributionState> states = new ConcurrentHashMap<>();
    private final long stateTtlMs;

    public MobContributionTracker(long stateTtlMs) {
        this.stateTtlMs = Math.max(5_000L, stateTtlMs);
    }

    public void recordHit(Player attacker, LivingEntity victim, double damage) {
        if (attacker == null || victim == null || damage <= 0.0) return;
        pruneExpired();

        UUID mobId = victim.getUniqueId();
        ContributionState state = states.computeIfAbsent(mobId, _k -> new ContributionState());
        synchronized (state) {
            state.lastUpdatedAt = System.currentTimeMillis();
            state.totalDamage += damage;
            state.byPlayer.merge(attacker.getUniqueId(), damage, Double::sum);
        }
    }

    public List<Contribution> consumeAssists(LivingEntity victim,
                                             UUID killerUuid,
                                             double minDamage,
                                             double minShare,
                                             int maxRecipients) {
        if (victim == null) return List.of();
        ContributionState state = states.remove(victim.getUniqueId());
        if (state == null) return List.of();

        synchronized (state) {
            if (state.totalDamage <= 0.0) return List.of();

            double requiredDamage = Math.max(0.0, minDamage);
            double requiredShare = clamp(minShare, 0.0, 1.0);
            int recipientsLimit = Math.max(1, maxRecipients);

            List<Contribution> out = new ArrayList<>();
            for (Map.Entry<UUID, Double> entry : state.byPlayer.entrySet()) {
                UUID playerUuid = entry.getKey();
                if (killerUuid != null && killerUuid.equals(playerUuid)) continue;

                double damage = entry.getValue();
                if (damage < requiredDamage) continue;

                double share = damage / state.totalDamage;
                if (share < requiredShare) continue;
                out.add(new Contribution(playerUuid, damage, share));
            }

            out.sort(Comparator.comparingDouble(Contribution::damage).reversed());
            if (out.size() > recipientsLimit) {
                return List.copyOf(out.subList(0, recipientsLimit));
            }
            return List.copyOf(out);
        }
    }

    public void clear(LivingEntity victim) {
        if (victim == null) return;
        states.remove(victim.getUniqueId());
    }

    public void clear(UUID victimUuid) {
        if (victimUuid == null) return;
        states.remove(victimUuid);
    }

    private void pruneExpired() {
        long now = System.currentTimeMillis();
        states.entrySet().removeIf(entry -> (now - entry.getValue().lastUpdatedAt) > stateTtlMs);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    public record Contribution(UUID playerUuid, double damage, double share) {}

    private static final class ContributionState {
        private final Map<UUID, Double> byPlayer = new HashMap<>();
        private double totalDamage = 0.0;
        private long lastUpdatedAt = 0L;
    }
}

