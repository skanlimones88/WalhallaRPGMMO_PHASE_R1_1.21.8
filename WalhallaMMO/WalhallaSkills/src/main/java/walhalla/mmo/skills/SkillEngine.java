package walhalla.mmo.skills;

import walhalla.mmo.core.api.SkillContext;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.skills.model.SkillDefinition;
import walhalla.mmo.skills.model.SkillSlot;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolves and executes active skills.
 * Implements {@link SkillContext} so external skill executors can receive it
 * via the {@link walhalla.mmo.core.api.SkillRegistrationApi}.
 */
public class SkillEngine implements SkillContext {

    // ── Cast state machine ────────────────────────────────────────────────────

    private record CastState(
        SkillDefinition skill,
        String weaponKey,
        org.bukkit.boss.BossBar castBar,
        org.bukkit.scheduler.BukkitTask castTask
    ) {}

    private final Map<UUID, CastState> activeCasts = new ConcurrentHashMap<>();

    // ─────────────────────────────────────────────────────────────────────────

    private final SkillRegistry registry;
    private final CooldownManager cooldowns;
    private final SubramaManager subramaManager;
    private final SkillXPManager skillXPManager;
    private final Plugin plugin;

    /** Soft-dep: may be null if WalhallaCombat not loaded. */
    private walhalla.mmo.combat.status.StatusEffectManager statusEffectManager;
    private walhalla.mmo.combat.service.CombatService combatService;

    public SkillEngine(SkillRegistry registry, CooldownManager cooldowns,
                       SubramaManager subramaManager, SkillXPManager skillXPManager, Plugin plugin) {
        this.registry        = registry;
        this.cooldowns       = cooldowns;
        this.subramaManager  = subramaManager;
        this.skillXPManager  = skillXPManager;
        this.plugin          = plugin;

        var combatPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaCombat");
        if (combatPlugin instanceof walhalla.mmo.combat.WalhallaCombatPlugin cp) {
            this.statusEffectManager = cp.getStatusEffectManager();
            this.combatService = cp.getCombatService();
        }
    }

    // ── Trigger entry points ──────────────────────────────────────────────────

    /** Detect weapon from main hand, then trigger. */
    public void trigger(Player player, SkillSlot slot) {
        String weaponKey = WalhallaAPI.get().getWeaponPath()
            .getWeaponKey(player.getInventory().getItemInMainHand());
        trigger(player, slot, weaponKey);
    }

    /**
     * Core trigger with an explicit weaponKey.
     * Used by SkillListener so the Q key (drop event) can pass the
     * dropped item's weapon key instead of reading from an empty hand.
     *
     * <p><b>Mana &amp; cooldown ordering:</b> cooldown is applied at cast start
     * (to prevent spamming a long cast), but mana is <b>only</b> consumed when
     * the skill actually executes (see {@link #executeSkill(Player, SkillDefinition)}).
     * If the cast is interrupted, the cooldown is cleared so the player isn't
     * punished twice (no mana lost, no CD stuck).</p>
     */
    public void trigger(Player player, SkillSlot slot, String weaponKey) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) return;

        if (!profile.hasBranchesSelected()) {
            player.sendMessage("§c⚠ §7Primero elige tus ramas: §e/branch");
            return;
        }

        if (weaponKey == null) return;
        if (!WalhallaAPI.get().getWeaponPath().canUseWeapon(profile, weaponKey)) {
            player.sendActionBar(Component.text("§cNo puedes usar §e" + weaponKey + " §ccon tus ramas actuales."));
            return;
        }

        int affinityTier = WalhallaAPI.get().getWeaponPath().getAffinityTier(profile, weaponKey);
        if (affinityTier < slot.minAffinityTier) {
            int needed  = affinityPointsForTier(slot.minAffinityTier);
            int current = profile.getWeaponAffinity(weaponKey);
            player.sendActionBar(Component.text(
                "§c⚔ Skill bloqueada §7— §e" + current + "§8/§e" + needed
                + " §7pts de afinidad §8(" + weaponKey + ")"));
            return;
        }

        String subrama = subramaManager.getSubrama(player.getUniqueId(), weaponKey);
        SkillDefinition skill = registry.resolve(weaponKey, slot, subrama);
        if (skill == null) return;

        if (cooldowns.isOnCooldown(player.getUniqueId(), skill.id)) {
            long remaining = cooldowns.remainingTicks(player.getUniqueId(), skill.id);
            player.sendActionBar(Component.text(
                "§c" + skill.displayName + " §7— §e" + (remaining / 20) + "s §8restante"));
            return;
        }

        // Mana pre-check (but do NOT consume here — consumption happens in executeSkill
        // so an interrupted cast doesn't waste mana).
        int manaCost = getSkillManaCost(skill);
        var manaProvider = WalhallaAPI.get().getManaProvider();
        if (manaProvider != null && manaCost > 0) {
            int currentMana = manaProvider.getMana(player.getUniqueId());
            if (currentMana < manaCost) {
                player.sendActionBar(Component.text(
                    "§cManá insuficiente §8(" + currentMana
                        + "§7/§e" + manaCost + " MP§8)"
                ));
                return;
            }
        }

        // Cooldown applied at cast start to prevent spam. If the cast is
        // interrupted, interruptCast() clears it.
        cooldowns.setCooldown(player.getUniqueId(), skill.id, skill.cooldownTicks);

        if (skill.castTimeTicks > 0) {
            startCast(player, skill, weaponKey);
        } else {
            executeSkill(player, skill);
        }
    }

    // ── Cast state machine ────────────────────────────────────────────────────

    private void startCast(Player player, SkillDefinition skill, String weaponKey) {
        // Cancel any existing cast before starting a new one
        interruptCast(player, null);

        var bar = Bukkit.createBossBar(
            "§e✦ §f" + skill.displayName + " §8— §7Cargando...",
            org.bukkit.boss.BarColor.WHITE, org.bukkit.boss.BarStyle.SOLID
        );
        bar.addPlayer(player);
        bar.setProgress(1.0);

        final long[] elapsed = {0};
        int totalTicks = skill.castTimeTicks;
        var task = new org.bukkit.scheduler.BukkitRunnable() {
            @Override public void run() {
                if (!player.isOnline()) {
                    cancel();
                    bar.removeAll();
                    activeCasts.remove(player.getUniqueId());
                    return;
                }
                elapsed[0]++;
                if (elapsed[0] >= totalTicks) {
                    cancel();
                    bar.removeAll();
                    activeCasts.remove(player.getUniqueId());
                    executeSkill(player, skill);
                    return;
                }
                double progress = 1.0 - ((double) elapsed[0] / totalTicks);
                bar.setProgress(Math.max(0.001, progress));
            }
        }.runTaskTimer(plugin, 0L, 1L);

        activeCasts.put(player.getUniqueId(), new CastState(skill, weaponKey, bar, task));
        player.sendActionBar(Component.text("§e✦ §f" + skill.displayName
            + " §8— §7" + (totalTicks / 20) + "s"));
    }

    /**
     * Interrupt a cast in progress.
     * Clears the cooldown that was applied at cast-start so the player can
     * retry (mana was never consumed — it's only consumed on execution).
     *
     * @param reason message suffix shown to the player; null = silent (used when starting a new cast).
     * @return true if a cast was actually interrupted.
     */
    public boolean interruptCast(Player player, String reason) {
        CastState state = activeCasts.remove(player.getUniqueId());
        if (state == null) return false;
        state.castTask().cancel();
        state.castBar().removeAll();
        // Refund the pre-applied cooldown since execution never happened.
        cooldowns.clearCooldown(player.getUniqueId(), state.skill().id);
        if (reason != null) {
            player.sendActionBar(Component.text("§c✗ §f" + state.skill().displayName
                + " §7— §c" + reason));
            player.getWorld().playSound(player.getLocation(),
                Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.8f);
        }
        return true;
    }

    /** @return true if the player is currently in a cast. */
    public boolean isCasting(UUID uuid) {
        return activeCasts.containsKey(uuid);
    }

    private void executeSkill(Player player, SkillDefinition skill) {
        // Consume mana only now — successful execution. An interrupted cast
        // never reaches this method, so no mana is lost.
        int manaCost = getSkillManaCost(skill);
        var manaProvider = WalhallaAPI.get().getManaProvider();
        if (manaProvider != null && manaCost > 0) {
            if (!manaProvider.consume(player.getUniqueId(), manaCost)) {
                // Rare race: mana was drained between trigger check and execution.
                player.sendActionBar(Component.text(
                    "§cManá insuficiente §8(" + manaProvider.getMana(player.getUniqueId())
                        + "§7/§e" + manaCost + " MP§8)"
                ));
                // Refund cooldown — execution never happened.
                cooldowns.clearCooldown(player.getUniqueId(), skill.id);
                return;
            }
        }

        player.sendActionBar(Component.text("§6⚔ §f" + skill.displayName));
        spawnSkillCastEffect(player, skill.slot, skill.displayName);
        skill.executor.accept(player, this);
        skillXPManager.addXP(player, skill.id, SkillXPManager.XP_PER_CAST);
        showCooldownBar(player, skill);
    }

    // ── Cooldown bossbar ──────────────────────────────────────────────────────

    private void showCooldownBar(Player player, SkillDefinition skill) {
        // Only show bar for cooldowns ≥ 8s; shorter ones are shown via ActionBar on retry
        if (skill.cooldownTicks < 160) return;
        var bar = Bukkit.createBossBar(
            "§6⚔ " + skill.displayName + " §8— §e" + (skill.cooldownTicks / 20) + "s",
            BarColor.YELLOW, BarStyle.SOLID);
        bar.addPlayer(player);
        bar.setProgress(1.0);

        final long[] elapsed = {0};
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            elapsed[0]++;
            if (elapsed[0] >= skill.cooldownTicks || !player.isOnline()) {
                bar.removeAll();
                task.cancel();
                return;
            }
            double progress = 1.0 - ((double) elapsed[0] / skill.cooldownTicks);
            bar.setProgress(Math.max(0.001, progress));
            long secsLeft = (skill.cooldownTicks - elapsed[0]) / 20;
            bar.setTitle("§6⚔ " + skill.displayName + " §8— §e" + secsLeft + "s");
        }, 1L, 1L);
    }

    // ── Skill cast feel ───────────────────────────────────────────────────────

    private void spawnSkillCastEffect(Player player, SkillSlot slot, String displayName) {
        Location loc = player.getLocation().add(0, 1, 0);
        var world = player.getWorld();
        switch (slot) {
            case SLOT_1 -> {
                world.spawnParticle(Particle.SWEEP_ATTACK, loc, 5, 0.3, 0.3, 0.3);
                world.playSound(loc, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.8f, 1.2f);
            }
            case SLOT_2 -> {
                world.spawnParticle(Particle.ENCHANT, loc, 15, 0.3, 0.5, 0.3, 0.3f);
                world.playSound(loc, Sound.ENTITY_ENDER_PEARL_THROW, 0.7f, 1.4f);
            }
            case SLOT_3 -> {
                world.spawnParticle(Particle.CRIT, loc, 12, 0.3, 0.4, 0.3, 0.1f);
                world.playSound(loc, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.85f, 1.3f);
            }
            case SLOT_4 -> {
                // Ultimate — dramatic burst
                world.spawnParticle(Particle.FLAME, loc, 20, 0.4, 0.6, 0.4, 0.04f);
                world.spawnParticle(Particle.ENCHANT, loc, 30, 0.5, 0.8, 0.5, 0.4f);
                world.playSound(loc, Sound.ENTITY_ILLUSIONER_PREPARE_BLINDNESS, 0.9f, 0.7f);
                player.sendTitle("", "§6§l" + displayName, 0, 20, 10);
            }
        }
    }

    // ── Utility methods for skill lambdas ─────────────────────────────────────

    public Optional<LivingEntity> getTargetEntity(Player player, double maxDist) {
        int raycastRange = Math.max(1, (int) Math.ceil(maxDist));
        Entity raycastHit = player.getTargetEntity(raycastRange);
        if (raycastHit instanceof LivingEntity le && le != player) {
            return Optional.of(le);
        }

        // Fallback when LOS misses: nearest living entity inside a 3-block cone.
        var eye = player.getEyeLocation();
        Vector facing = eye.getDirection().normalize();
        double coneRadiusSq = 9.0; // 3-block radius cone

        return player.getNearbyEntities(maxDist, maxDist, maxDist).stream()
            .filter(e -> e instanceof LivingEntity && e != player)
            .map(e -> (LivingEntity) e)
            .filter(le -> {
                Vector toTarget = le.getLocation().add(0, le.getHeight() * 0.5, 0)
                    .toVector()
                    .subtract(eye.toVector());
                double forward = toTarget.dot(facing);
                if (forward <= 0 || forward > maxDist) return false;
                double perpendicularSq = toTarget.lengthSquared() - (forward * forward);
                return perpendicularSq <= coneRadiusSq;
            })
            .min(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(player.getLocation())));
    }

    public List<LivingEntity> getEntitiesInRadius(Player player, double radius) {
        List<LivingEntity> list = new ArrayList<>();
        for (Entity e : player.getNearbyEntities(radius, radius, radius))
            if (e instanceof LivingEntity le && e != player) list.add(le);
        return list;
    }

    public void dealDamage(Player attacker, LivingEntity target, double baseDamage) {
        if (attacker == null || target == null || baseDamage <= 0.0) return;
        if (combatService != null) {
            combatService.applySkillDamage(attacker, target, baseDamage);
            return;
        }
        target.damage(baseDamage, attacker);
    }

    public Arrow launchSkillArrow(
        Player shooter,
        Vector direction,
        float speed,
        float spread,
        double baseDamage,
        int pierceLevel,
        String skillId
    ) {
        if (shooter == null || direction == null) return null;
        Arrow arrow = shooter.getWorld().spawnArrow(shooter.getEyeLocation(), direction, speed, spread);
        arrow.setShooter(shooter);
        arrow.setPierceLevel(Math.max(0, pierceLevel));
        arrow.setMetadata("walhalla_skill_projectile", new FixedMetadataValue(plugin, true));
        arrow.setMetadata("walhalla_skill_damage", new FixedMetadataValue(plugin, Math.max(0.1d, baseDamage)));
        if (skillId != null && !skillId.isBlank()) {
            arrow.setMetadata("walhalla_skill_id", new FixedMetadataValue(plugin, skillId));
        }
        return arrow;
    }

    public void applyStatus(LivingEntity target, String effectName, int stacks) {
        if (statusEffectManager == null) return;
        try {
            walhalla.mmo.combat.api.StatusEffect effect =
                walhalla.mmo.combat.api.StatusEffect.valueOf(effectName);
            statusEffectManager.apply(target, effect, stacks);
        } catch (Exception ignored) {}
    }

    public void dash(Player player, double force) {
        var dir = player.getLocation().getDirection().normalize().multiply(force);
        dir.setY(0.3);
        player.setVelocity(dir);
    }

    /** Returns current skill level (1-10) for use inside skill lambdas. */
    public int getSkillLevel(Player player, String skillId) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) return 1;
        return skillXPManager.getLevel(profile, skillId);
    }

    public Plugin getPlugin()                        { return plugin; }
    public CooldownManager getCooldowns()             { return cooldowns; }
    public SubramaManager getSubramaManager()         { return subramaManager; }
    public SkillRegistry getRegistry()                { return registry; }
    public SkillXPManager getSkillXPManager()         { return skillXPManager; }

    private int affinityPointsForTier(int tier) {
        return switch (tier) { case 1 -> 200; case 2 -> 750; case 3 -> 2000; case 4 -> 5000; default -> 0; };
    }

    /**
     * Returns the mana cost for a skill.
     * Regular skills (SLOT_1-3) default to 0 — they are not mana-gated.
     * Mana Abilities (SLOT_4, primarily STAFF ultimates) declare their own cost
     * via {@link SkillDefinition#manaCost}.
     */
    private static int getSkillManaCost(SkillDefinition skill) {
        return skill.manaCost;
    }
}