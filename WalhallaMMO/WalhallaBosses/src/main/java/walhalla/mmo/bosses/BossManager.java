package walhalla.mmo.bosses;

import walhalla.mmo.bosses.api.events.BossDeathEvent;
import walhalla.mmo.bosses.api.events.BossEnrageEvent;
import walhalla.mmo.bosses.api.events.BossSpawnEvent;
import walhalla.mmo.bosses.model.ActiveBoss;
import walhalla.mmo.bosses.model.BossDefinition;
import walhalla.mmo.bosses.model.BossPhase;
import walhalla.mmo.combat.WalhallaCombatPlugin;
import walhalla.mmo.combat.service.CombatService;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.integration.IntegrationBus;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks all active bosses; handles phase transitions and ability scheduling.
 */
public class BossManager {

    private static final int HP_UPDATE_INTERVAL = 10; // ticks between HP bar updates

    private final Map<UUID, ActiveBoss> activeBosses = new ConcurrentHashMap<>();
    private final BossRegistry  registry;
    private final BossSpawner   spawner;
    private final Plugin        plugin;
    private final CombatService combatService;

    public BossManager(BossRegistry registry, BossSpawner spawner, Plugin plugin) {
        this.registry = registry;
        this.spawner  = spawner;
        this.plugin   = plugin;
        var combatPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaCombat");
        this.combatService = combatPlugin instanceof WalhallaCombatPlugin cp ? cp.getCombatService() : null;
        if (this.combatService == null) {
            plugin.getLogger().warning("[WalhallaBosses] WalhallaCombat not found — boss ability damage will use vanilla formula (no armor scaling).");
        }

        // Periodic HP bar update + phase check
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, HP_UPDATE_INTERVAL);
    }

    // ── Spawn ─────────────────────────────────────────────────────────────────

    public ActiveBoss spawnBoss(String bossId, Location location) {
        BossDefinition def = registry.get(bossId).orElse(null);
        if (def == null) return null;

        // Phases are pre-sorted descending in BossDefinition constructor (BUG-001 fix).
        ActiveBoss boss = spawner.spawn(def, location);
        if (boss == null) return null;
        activeBosses.put(boss.entity.getUniqueId(), boss);

        Bukkit.broadcastMessage("§c§l[BOSS] §r" + def.displayName + " §7ha aparecido!");

        // Notify cross-module listeners (boss intro cinematic, boss bars, telemetry).
        Bukkit.getPluginManager().callEvent(new BossSpawnEvent(boss));
        return boss;
    }

    public ActiveBoss getActiveBoss(UUID entityUuid) {
        return activeBosses.get(entityUuid);
    }

    public Collection<ActiveBoss> getAll() {
        return Collections.unmodifiableCollection(activeBosses.values());
    }

    // ── Record damage ─────────────────────────────────────────────────────────

    public void recordDamage(UUID bossUuid, UUID playerUuid, double amount) {
        ActiveBoss boss = activeBosses.get(bossUuid);
        if (boss != null) boss.recordDamage(playerUuid, amount);
    }

    // ── Phase transition ─────────────────────────────────────────────────────

    public void checkPhase(ActiveBoss boss) {
        List<BossPhase> phases = boss.definition.phases;
        if (phases.isEmpty()) return;

        double hpFrac = boss.getHpFraction();
        int currentIdx = boss.getCurrentPhaseIndex();

        int nextIdx = currentIdx + 1;
        if (nextIdx >= phases.size()) return;
        if (hpFrac > phases.get(nextIdx).hpThreshold()) return;

        int targetIdx = nextIdx;
        for (int i = nextIdx + 1; i < phases.size(); i++) {
            if (hpFrac <= phases.get(i).hpThreshold()) targetIdx = i;
            else break;
        }

        for (int i = nextIdx; i <= targetIdx; i++) {
            activatePhase(boss, phases.get(i), i);
        }
    }

    private void activatePhase(ActiveBoss boss, BossPhase phase, int index) {
        boss.setCurrentPhase(phase, index);
        rescheduleAbilityLoop(boss, phase.abilityCooldownTicks());

        // Speed boost
        if (phase.speedMult() > 0) {
            var speedAttr = boss.entity.getAttribute(org.bukkit.attribute.Attribute.MOVEMENT_SPEED);
            if (speedAttr != null) {
                double newSpeed = speedAttr.getBaseValue() * (1 + phase.speedMult());
                speedAttr.setBaseValue(Math.min(newSpeed, 2.0)); // 2.0 ≈ 10× default mob speed
            }
        }

        // Broadcast
        if (phase.phaseMessage() != null) {
            Bukkit.broadcastMessage(phase.phaseMessage());
            boss.entity.getWorld().strikeLightningEffect(boss.entity.getLocation());
        }
    }

    // ── On death ─────────────────────────────────────────────────────────────

    public void onBossDeath(ActiveBoss boss) {
        cancelAbilityLoop(boss);
        activeBosses.remove(boss.entity.getUniqueId());
        BossDefinition def = boss.definition;

        Bukkit.broadcastMessage("§6§l[BOSS DERROTADO] §r" + def.displayName + " §7fue eliminado!");

        // Reward top 3 contributors — WCOIN split: 50% / 30% / 20%
        var topDamage = boss.getTopDamage(3);
        double[] pcts = {0.50, 0.30, 0.20};
        for (int rank = 0; rank < topDamage.size(); rank++) {
            UUID uuid = topDamage.get(rank).getKey();
            long reward = Math.round(def.wcoinReward * pcts[rank]);
            String reason = "boss_kill:" + def.id + "#rank" + (rank + 1);

            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) {
                WalhallaAPI.get().getEconomy().awardWcoin(p, reward, reason);
                WalhallaAPI.get().getWeaponPath().grantAffinity(p, def.affinityKey, 50 + (2 - rank) * 25);
                p.sendMessage("§6[Boss] §eTú causaste §f"
                    + String.format("%.0f", topDamage.get(rank).getValue()) + " §edaño. Recompensa: §6"
                    + reward + " WCOIN§e!");
            } else {
                // Offline contributor — no cross-module pending-payout writer is exposed yet.
                // Log so the reward is visible in the audit trail and can be reconciled manually.
                plugin.getLogger().warning("[WalhallaBosses] Offline contributor " + uuid
                    + " forfeited boss-kill payout (" + reward + " WCOIN, " + reason
                    + "). Reconcile via admin command if needed.");
            }
        }

        // Gloria for all participants
        for (UUID uuid : boss.getDamageMap().keySet()) {
            IntegrationBus.fireGloriaAward(uuid, def.gloriaReward, "Boss kill: " + def.id);
        }

        // Quest progression for every participant that dealt damage.
        for (UUID uuid : boss.getDamageMap().keySet()) {
            IntegrationBus.fireQuestProgress(uuid, "KILL_BOSS", def.id, 1);
        }

        // Feed the shared mob-kill backbone for all participants (except final killer, already handled by Combat kill).
        UUID finalKiller = boss.entity.getKiller() != null ? boss.entity.getKiller().getUniqueId() : null;
        for (UUID uuid : boss.getDamageMap().keySet()) {
            if (finalKiller != null && finalKiller.equals(uuid)) continue;
            Player participant = Bukkit.getPlayer(uuid);
            if (participant == null || !participant.isOnline()) continue;

            PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(participant);
            String weaponKey = WalhallaAPI.get().getWeaponPath()
                .getWeaponKey(participant.getInventory().getItemInMainHand());
            Branch branch = WalhallaAPI.get().getWeaponPath().resolveCombatBranch(profile, weaponKey);
            IntegrationBus.fireMobKill(participant, boss.entity, weaponKey, branch, 0L, 0L);
        }

        // Fire BossDeathEvent so WalhallaVisuals (and anyone else) can drive the
        // death cinematic without reaching into this module.
        Location deathLoc = boss.entity.getLocation();
        Bukkit.getPluginManager().callEvent(new BossDeathEvent(boss, deathLoc, finalKiller));
    }

    // ── Tick ─────────────────────────────────────────────────────────────────

    private void tick() {
        List<UUID> toRemove = new ArrayList<>();
        for (Map.Entry<UUID, ActiveBoss> entry : activeBosses.entrySet()) {
            ActiveBoss boss = entry.getValue();
            if (!boss.isAlive()) {
                cancelAbilityLoop(boss);
                toRemove.add(entry.getKey());
                continue;
            }
            spawner.updateNameBar(boss);
            checkPhase(boss);
            maybeTriggerEnrage(boss);
        }
        toRemove.forEach(activeBosses::remove);
    }

    private void maybeTriggerEnrage(ActiveBoss boss) {
        if (boss.isEnraged()) return;
        int enrageAfterSeconds = boss.definition.enrageAfterSeconds;
        if (enrageAfterSeconds <= 0) return;
        long aliveSeconds = (System.currentTimeMillis() - boss.spawnedAt) / 1000L;
        if (aliveSeconds < enrageAfterSeconds) return;

        boss.setEnraged(true);
        fireAbility(boss, "ENRAGE");
        BossPhase phase = boss.getCurrentPhase();
        if (phase != null) {
            rescheduleAbilityLoop(boss, phase.abilityCooldownTicks());
        }
        Bukkit.getPluginManager().callEvent(new BossEnrageEvent(boss));
    }

    // ── Ability scheduler ─────────────────────────────────────────────────────

    private void cancelAbilityLoop(ActiveBoss boss) {
        BukkitTask existing = boss.getAbilityTask();
        if (existing != null) {
            existing.cancel();
            boss.setAbilityTask(null);
        }
    }

    private void rescheduleAbilityLoop(ActiveBoss boss, long periodTicks) {
        cancelAbilityLoop(boss);
        if (periodTicks <= 0) return;
        long effectivePeriod = boss.isEnraged()
            ? Math.max(10L, periodTicks / 2L)
            : periodTicks;

        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!boss.isAlive() || !activeBosses.containsKey(boss.entity.getUniqueId())) {
                cancelAbilityLoop(boss);
                return;
            }
            BossPhase phase = boss.getCurrentPhase();
            if (phase == null) return;
            fireAbility(boss, phase.abilityKey());
        }, effectivePeriod, effectivePeriod);
        boss.setAbilityTask(task);
    }

    private void fireAbility(ActiveBoss boss, String abilityKey) {
        Location loc = boss.entity.getLocation();
        telegraphAbility(boss, abilityKey);
        switch (abilityKey) {
            case "GROUND_SLAM" -> loc.getWorld().getNearbyPlayers(loc, 8).forEach(p -> {
                applyBossAbilityDamage(boss.entity, p, 6.0);
                p.setVelocity(p.getLocation().getDirection().multiply(-1).setY(0.8));
            });
            case "RAGE_STOMP" -> loc.getWorld().getNearbyPlayers(loc, 5).forEach(p ->
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1)));
            case "RAGE_BURST" -> loc.getWorld().getNearbyPlayers(loc, 7).forEach(p -> {
                applyBossAbilityDamage(boss.entity, p, 8.0);
                Vector push = p.getLocation().toVector().subtract(loc.toVector());
                if (push.lengthSquared() < 0.0001) {
                    push = p.getLocation().getDirection();
                }
                p.setVelocity(push.normalize().multiply(1.5).setY(0.6));
            });
            case "SONIC_BURST" -> loc.getWorld().getNearbyPlayers(loc, 12).forEach(p -> {
                applyBossAbilityDamage(boss.entity, p, 10.0);
                p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 40, 0));
            });
            case "DARKNESS_WAVE" -> loc.getWorld().getNearbyPlayers(loc, 15).forEach(p ->
                p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 80, 0)));
            case "WITHER_CALL" -> loc.getWorld().getNearbyPlayers(loc, 10).forEach(p ->
                p.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 60, 1)));
            case "SOUL_DRAIN" -> loc.getWorld().getNearbyPlayers(loc, 8).forEach(p -> {
                double drain = Math.min(p.getHealth() * 0.15, p.getHealth() - 0.5);
                double dealt = applyBossAbilityDamage(boss.entity, p, drain);
                boss.entity.heal(Math.min(dealt, boss.entity.getMaxHealth() - boss.entity.getHealth()));
            });
            case "DEATH_NOVA" -> {
                loc.getWorld().createExplosion(loc, 0, false, false, boss.entity);
                loc.getWorld().getNearbyPlayers(loc, 10).forEach(p ->
                    applyBossAbilityDamage(boss.entity, p, 16.0));
            }
            case "MINING_FATIGUE" -> loc.getWorld().getNearbyPlayers(loc, 20).forEach(p ->
                p.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, 200, 2)));
            case "GUARDIAN_BEAM" -> loc.getWorld().getNearbyPlayers(loc, 15).stream()
                .findFirst().ifPresent(p -> applyBossAbilityDamage(boss.entity, p, 14.0));
            case "CORRUPTION_FIELD" -> loc.getWorld().getNearbyPlayers(loc, 10).forEach(p -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 60, 1));
                p.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 60, 1));
            });
            case "ENRAGE" -> {
                if (!boss.isEnrageApplied()) {
                    var damageAttr = boss.entity.getAttribute(org.bukkit.attribute.Attribute.ATTACK_DAMAGE);
                    if (damageAttr != null) {
                        damageAttr.setBaseValue(damageAttr.getBaseValue() * 1.5);
                    }
                    boss.setEnrageApplied(true);
                }
                loc.getWorld().getNearbyPlayers(loc, 20).forEach(p ->
                    p.sendActionBar(Component.text("§c§l⚠ ENRAGE ACTIVO")));
            }
        }
    }

    private void telegraphAbility(ActiveBoss boss, String abilityKey) {
        Location origin = boss.entity.getLocation().add(0, 0.15, 0);
        var world = origin.getWorld();
        if (world == null) return;

        double radius = switch (abilityKey) {
            case "GROUND_SLAM", "SOUL_DRAIN" -> 8.0;
            case "RAGE_STOMP", "DEATH_NOVA" -> 10.0;
            case "SONIC_BURST", "DARKNESS_WAVE" -> 12.0;
            case "WITHER_CALL", "CORRUPTION_FIELD" -> 11.0;
            case "GUARDIAN_BEAM" -> 15.0;
            case "MINING_FATIGUE" -> 20.0;
            default -> 9.0;
        };

        Particle particle = switch (abilityKey) {
            case "GROUND_SLAM", "RAGE_STOMP", "DEATH_NOVA" -> Particle.FLAME;
            case "SONIC_BURST", "GUARDIAN_BEAM" -> Particle.ELECTRIC_SPARK;
            case "DARKNESS_WAVE", "WITHER_CALL", "CORRUPTION_FIELD" -> Particle.SOUL;
            default -> Particle.CRIT;
        };

        Sound cue = switch (abilityKey) {
            case "GROUND_SLAM", "RAGE_STOMP" -> Sound.ENTITY_IRON_GOLEM_ATTACK;
            case "SONIC_BURST", "GUARDIAN_BEAM" -> Sound.BLOCK_RESPAWN_ANCHOR_CHARGE;
            case "DEATH_NOVA", "DARKNESS_WAVE", "WITHER_CALL" -> Sound.ENTITY_WITHER_AMBIENT;
            default -> Sound.BLOCK_BEACON_POWER_SELECT;
        };

        String warning = switch (abilityKey) {
            case "GROUND_SLAM" -> "§cGround Slam incoming";
            case "RAGE_STOMP" -> "§6Rage Stomp — stay mobile";
            case "SONIC_BURST" -> "§bSonic Burst — spread out";
            case "DARKNESS_WAVE" -> "§5Darkness Wave";
            case "WITHER_CALL" -> "§8Wither Call";
            case "SOUL_DRAIN" -> "§dSoul Drain";
            case "DEATH_NOVA" -> "§4Death Nova";
            case "MINING_FATIGUE" -> "§6Crushing Pressure";
            case "GUARDIAN_BEAM" -> "§bGuardian Beam";
            case "CORRUPTION_FIELD" -> "§5Corruption Field";
            default -> "§cBoss ability";
        };

        int points = 24;
        for (int i = 0; i < points; i++) {
            double angle = (Math.PI * 2 * i) / points;
            double x = Math.cos(angle) * radius;
            double z = Math.sin(angle) * radius;
            world.spawnParticle(particle, origin.clone().add(x, 0.1, z), 1, 0.02, 0.04, 0.02, 0.0);
        }
        world.playSound(origin, cue, 0.65f, 1.1f);

        Component actionBar = LegacyComponentSerializer.legacySection()
            .deserialize("§c⚠ " + warning);
        for (Player nearby : world.getNearbyPlayers(origin, radius + 3.0)) {
            nearby.sendActionBar(actionBar);
        }
    }

    private double applyBossAbilityDamage(LivingEntity bossEntity, Player victim, double baseDamage) {
        if (baseDamage <= 0.0) return 0.0;
        if (combatService != null) {
            return combatService.applyAbilityDamage(bossEntity, victim, baseDamage);
        }
        double finalDamage = baseDamage;
        victim.damage(finalDamage, bossEntity);
        return finalDamage;
    }

}
