package walhalla.mmo.combat.status;

import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import walhalla.mmo.combat.api.StatusEffect;
import walhalla.mmo.combat.service.CombatService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class StatusEffectManager {

    // entity UUID → active effects
    private final Map<UUID, Map<StatusEffect, ActiveEffect>> activeEffects = new ConcurrentHashMap<>();
    private final JavaPlugin plugin;
    private CombatService combatService;
    private BukkitTask tickTask;

    // DoT damage per tick (every 20t = 1s)
    private static final double BLEED_DPS    = 2.0;
    private static final double BURNING_DPS  = 1.5;
    private static final double POISON_DPS   = 1.0;  // per stack
    private static final double GAS_DPS      = 1.2;  // per stack

    public StatusEffectManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void startTicker() {
        tickTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    public void stopTicker() {
        if (tickTask != null) { tickTask.cancel(); tickTask = null; }
    }

    public void setCombatService(CombatService combatService) {
        this.combatService = combatService;
    }

    // ── Apply ─────────────────────────────────────────────────────────────────

    public void apply(Entity target, StatusEffect effect, int stacks) {
        if (target == null || effect == null) return;
        UUID id = target.getUniqueId();
        Map<StatusEffect, ActiveEffect> effects = activeEffects.computeIfAbsent(
            id, _k -> Collections.synchronizedMap(new EnumMap<>(StatusEffect.class)));

        boolean added;
        synchronized (effects) {
            ActiveEffect existing = effects.get(effect);
            if (existing != null) {
                existing.refresh(stacks);
                added = false;
            } else {
                effects.put(effect, new ActiveEffect(effect, stacks));
                added = true;
            }
        }
        if (added) applyVisualEffect(target, effect);
    }

    public void remove(Entity target, StatusEffect effect) {
        if (target == null || effect == null) return;
        Map<StatusEffect, ActiveEffect> effects = activeEffects.get(target.getUniqueId());
        if (effects == null) return;
        boolean removed;
        synchronized (effects) {
            removed = effects.remove(effect) != null;
        }
        if (removed) removeVisualEffect(target, effect);
    }

    public boolean hasEffect(Entity target, StatusEffect effect) {
        Map<StatusEffect, ActiveEffect> effects = activeEffects.get(target.getUniqueId());
        if (effects == null) return false;
        synchronized (effects) {
            ActiveEffect ae = effects.get(effect);
            return ae != null && !ae.isExpired();
        }
    }

    public int getStacks(Entity target, StatusEffect effect) {
        Map<StatusEffect, ActiveEffect> effects = activeEffects.get(target.getUniqueId());
        if (effects == null) return 0;
        synchronized (effects) {
            ActiveEffect ae = effects.get(effect);
            return (ae != null && !ae.isExpired()) ? ae.getStacks() : 0;
        }
    }

    public void clearAll(Entity target) {
        activeEffects.remove(target.getUniqueId());
    }

    // ── Tick ─────────────────────────────────────────────────────────────────

    private void tick() {
        if (activeEffects.isEmpty()) return;

        // Build a UUID→Entity lookup table ONCE per tick instead of calling
        // Bukkit.getEntity(UUID) (O(n) across all worlds) for every afflicted mob.
        Set<UUID> targetUuids = new HashSet<>(activeEffects.keySet());
        Map<UUID, Entity> entityLookup = new HashMap<>(targetUuids.size());
        for (org.bukkit.World w : plugin.getServer().getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (targetUuids.contains(e.getUniqueId())) {
                    entityLookup.put(e.getUniqueId(), e);
                }
            }
        }

        activeEffects.entrySet().removeIf(entry -> {
            Entity entity = entityLookup.get(entry.getKey());
            if (entity == null || !entity.isValid() || entity.isDead()) return true;

            Map<StatusEffect, ActiveEffect> effects = entry.getValue();
            List<Map.Entry<StatusEffect, ActiveEffect>> snapshot;
            synchronized (effects) {
                snapshot = new ArrayList<>(effects.entrySet());
            }
            for (Map.Entry<StatusEffect, ActiveEffect> e : snapshot) {
                ActiveEffect ae = e.getValue();
                if (ae.isExpired()) {
                    synchronized (effects) { effects.remove(e.getKey()); }
                    removeVisualEffect(entity, e.getKey());
                } else {
                    tickEffect(entity, e.getKey(), ae);
                }
            }

            boolean empty;
            synchronized (effects) { empty = effects.isEmpty(); }
            return empty;
        });
    }

    private void tickEffect(Entity entity, StatusEffect effect, ActiveEffect ae) {
        if (!(entity instanceof LivingEntity living)) return;
        double dotDamage = switch (effect) {
            case BLEED    -> BLEED_DPS;
            case BURNING  -> BURNING_DPS;
            case POISON   -> POISON_DPS * ae.getStacks();
            case GAS      -> GAS_DPS * ae.getStacks();
            default -> 0;
        };
        if (dotDamage > 0 && combatService != null) {
            combatService.applyStatusDamage(living, dotDamage);
        }
    }

    // ── Visual (Potion effects as proxy) ─────────────────────────────────────

    private void applyVisualEffect(Entity entity, StatusEffect effect) {
        if (!(entity instanceof LivingEntity living)) return;
        int ticks = effect.getDurationMs() / 50; // ms → ticks (approx)
        switch (effect) {
            case FROZEN   -> living.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, Math.max(ticks, 60), 2, false, true, true));
            case WEAKNESS -> living.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, Math.max(ticks, 120), 1, false, true, true));
            case BURNING  -> living.setFireTicks(ticks);
            case POISON   -> living.addPotionEffect(new PotionEffect(PotionEffectType.POISON, Math.max(ticks, 160), 0, false, true, true));
            case VIRAL    -> living.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, Math.max(ticks, 240), 0, false, true, true));
            default -> {}
        }
    }

    private void removeVisualEffect(Entity entity, StatusEffect effect) {
        if (!(entity instanceof LivingEntity living)) return;
        switch (effect) {
            case FROZEN   -> living.removePotionEffect(PotionEffectType.SLOWNESS);
            case WEAKNESS -> living.removePotionEffect(PotionEffectType.WEAKNESS);
            case POISON   -> living.removePotionEffect(PotionEffectType.POISON);
            case VIRAL    -> living.removePotionEffect(PotionEffectType.GLOWING);
            default -> {}
        }
    }

    // ── WEAKNESS stat modifier ───────────────────────────────────────────────

    /** Returns the outgoing damage multiplier for the attacker (e.g. VIRAL doubles intake). */
    public double getIncomingDamageMultiplier(Entity victim) {
        return hasEffect(victim, StatusEffect.VIRAL) ? 2.0 : 1.0;
    }

    /** Returns outgoing damage multiplier for WEAKNESS debuff on attacker. */
    public double getOutgoingDamageMultiplier(Entity attacker) {
        return hasEffect(attacker, StatusEffect.WEAKNESS) ? 0.7 : 1.0;
    }
}
