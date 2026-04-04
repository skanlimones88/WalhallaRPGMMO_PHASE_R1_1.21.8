package walhalla.mmo.combat.listeners;

import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import walhalla.mmo.core.api.player.Branch;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import walhalla.mmo.combat.ComboTracker;
import walhalla.mmo.combat.UntrackedWeaponPolicy;
import walhalla.mmo.combat.api.DamageType;
import walhalla.mmo.combat.api.Element;
import walhalla.mmo.combat.api.StatusEffect;
import walhalla.mmo.combat.api.events.WalhallaDamageEvent;
import walhalla.mmo.combat.damage.DamageCalculator;
import walhalla.mmo.combat.damage.WeaponDamageProfile;
import walhalla.mmo.combat.status.StatusEffectManager;
import walhalla.mmo.combat.util.FloatingDamageNumber;
import walhalla.mmo.combat.util.HitstopManager;
import walhalla.mmo.combat.service.CombatService;
import walhalla.mmo.core.api.CombatStats;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.integration.IntegrationBus;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class DamageListener implements Listener {

    private static final double CRIT_MULTIPLIER      = 1.75;
    private static final double IPS_STATUS_CHANCE     = 0.30;
    private static final double ELEMENT_STATUS_CHANCE = 0.25;
    private static final long   KILL_CONTEXT_TTL_MS   = 15_000L;
    private static final long   KILL_CONTEXT_SWEEP_MS = 30_000L;
    private static final double DEFAULT_BRANCH_XP_MULTIPLIER = 1.0D;

    private final DamageCalculator    calculator;
    private final WeaponDamageProfile weaponProfile;
    private final StatusEffectManager statusManager;
    private final ComboTracker        comboTracker;
    private final FloatingDamageNumber floatingNumbers;
    private final HitstopManager       hitstop;
    private final CombatService        combatService;
    private final UntrackedWeaponPolicy untrackedWeaponPolicy;
    private final boolean notifyBlockedUntracked;
    private final long baseMobKillXp;
    private final long baseMobKillWcoin;
    private final boolean applyBranchXpMultipliers;
    private final Map<Branch, Double> branchXpMultipliers;
    private final Map<UUID, KillContext> lastKillContextByVictim = new HashMap<>();
    private final Map<UUID, String> projectileWeaponKeyByProjectile = new HashMap<>();
    private long lastKillContextSweepMs = System.currentTimeMillis();

    public DamageListener(DamageCalculator calculator, WeaponDamageProfile weaponProfile,
                          StatusEffectManager statusManager,
                          ComboTracker comboTracker, FloatingDamageNumber floatingNumbers,
                          HitstopManager hitstop, CombatService combatService,
                          UntrackedWeaponPolicy untrackedWeaponPolicy,
                          boolean notifyBlockedUntracked,
                          long baseMobKillXp,
                          long baseMobKillWcoin,
                          boolean applyBranchXpMultipliers,
                          Map<Branch, Double> branchXpMultipliers) {
        this.calculator        = calculator;
        this.weaponProfile     = weaponProfile;
        this.statusManager     = statusManager;
        this.comboTracker      = comboTracker;
        this.floatingNumbers   = floatingNumbers;
        this.hitstop           = hitstop;
        this.combatService     = combatService;
        this.untrackedWeaponPolicy = untrackedWeaponPolicy;
        this.notifyBlockedUntracked = notifyBlockedUntracked;
        this.baseMobKillXp = Math.max(0L, baseMobKillXp);
        this.baseMobKillWcoin = Math.max(0L, baseMobKillWcoin);
        this.applyBranchXpMultipliers = applyBranchXpMultipliers;
        this.branchXpMultipliers = branchXpMultipliers == null ? Map.of() : new HashMap<>(branchXpMultipliers);
    }

    private static final class KillContext {
        private final UUID killerUuid;
        private final String weaponKey;
        private final long timestampMs;

        private KillContext(UUID killerUuid, String weaponKey, long timestampMs) {
            this.killerUuid = killerUuid;
            this.weaponKey = weaponKey;
            this.timestampMs = timestampMs;
        }

        private boolean matches(UUID killerUuid, long nowMs) {
            return this.killerUuid.equals(killerUuid) && nowMs - this.timestampMs <= KILL_CONTEXT_TTL_MS;
        }

        private boolean isExpired(long nowMs) {
            return nowMs - this.timestampMs > KILL_CONTEXT_TTL_MS;
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;
        Entity victim = event.getEntity();

        ItemStack  weapon     = attacker.getInventory().getItemInMainHand();
        DamageType damageType = DamageType.fromMaterial(weapon.getType());
        String     rawWeaponKey  = WalhallaAPI.get().getWeaponPath().getWeaponKey(weapon);
        PlayerProfile attackerProfile = WalhallaAPI.get().getPlayerData().get(attacker);

        if (untrackedWeaponPolicy.shouldBlockDamage(rawWeaponKey)) {
            event.setCancelled(true);
            if (notifyBlockedUntracked) {
                attacker.sendActionBar(Component.text("§cEse item no pertenece a una ruta de combate valida."));
            }
            return;
        }
        String weaponKey = untrackedWeaponPolicy.resolveDamageWeaponKey(rawWeaponKey);

        if (rawWeaponKey != null) {
            if (attackerProfile == null) {
                event.setCancelled(true);
                attacker.sendActionBar(Component.text("§cPerfil cargando... intenta de nuevo en un segundo."));
                return;
            }
            if (!WalhallaAPI.get().getWeaponPath().canUseWeapon(attackerProfile, rawWeaponKey)) {
                event.setCancelled(true);
                attacker.sendActionBar(Component.text(
                    "§cTu rama no puede usar §e" + rawWeaponKey + "§c."
                ));
                return;
            }
        }

        Set<Element> elements = weaponProfile.getElements(weapon);
        StatusEffect combined = weaponProfile.getCombinedStatus(elements);

        // ── Critical hit: falling (always crit) OR DEX chance roll ───────────
        boolean fallCrit = attacker.getFallDistance() > 0.1f
            && !attacker.isOnGround()
            && !attacker.hasPotionEffect(PotionEffectType.BLINDNESS);

        double dexCritChance = 0.0;
        if (attackerProfile != null) {
            CombatStats stats = WalhallaAPI.get().getCombatStats().compute(attackerProfile);
            dexCritChance = stats.critChanceBonus();
        }
        boolean isCrit = fallCrit || (!fallCrit && Math.random() < dexCritChance);

        // ── Combo ─────────────────────────────────────────────────────────────
        int    combo     = comboTracker.recordHit(attacker.getUniqueId());
        double comboMult = comboTracker.getMultiplier(combo);

        // ── Damage calculation ────────────────────────────────────────────────
        double finalDamage = calculator.calculate(
            attacker, victim, event.getDamage(),
            damageType, weaponKey,
            elements, combined
        );
        finalDamage *= comboMult;
        if (isCrit) finalDamage *= CRIT_MULTIPLIER;

        // ── Fire WalhallaDamageEvent ──────────────────────────────────────────
        WalhallaDamageEvent walhallaEvent = new WalhallaDamageEvent(
            attacker, victim, damageType, elements, combined, finalDamage
        );
        attacker.getServer().getPluginManager().callEvent(walhallaEvent);
        if (walhallaEvent.isCancelled()) { event.setCancelled(true); return; }

        event.setDamage(walhallaEvent.getFinalDamage());
        double displayDamage = walhallaEvent.getFinalDamage();

        // ── Hit feedback ──────────────────────────────────────────────────────
        spawnHitEffects(victim, elements, damageType, isCrit);
        showCombatFeedback(attacker, displayDamage, isCrit, combo);

        // ── Floating damage number ─────────────────────────────────────────
        Location numberLoc = victim instanceof LivingEntity le
            ? le.getLocation().add(0, le.getHeight() * 0.75, 0)
            : victim.getLocation().add(0, 1.2, 0);
        floatingNumbers.spawn(attacker, numberLoc, displayDamage, isCrit);

        // ── Hitstop (freeze entity ~80ms for satisfying impact feel) ─────────
        hitstop.apply(victim, displayDamage);

        // ── Status effects ────────────────────────────────────────────────────
        applyStatusEffects(attacker, victim, damageType, elements, combined);
    }

    // ── Visual + Audio Feedback ───────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void captureKillContext(EntityDamageByEntityEvent event) {
        Player attacker = resolvePlayerDamager(event.getDamager());
        if (attacker == null) return;
        if (!(event.getEntity() instanceof LivingEntity victim)) return;
        if (victim instanceof Player) return;

        String weaponKey = resolveWeaponKeyFromDamager(attacker, event.getDamager());
        if (weaponKey == null) return;

        rememberKillContext(victim.getUniqueId(), attacker.getUniqueId(), weaponKey);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void captureProjectileWeaponContext(ProjectileLaunchEvent event) {
        Projectile projectile = event.getEntity();
        if (!(projectile.getShooter() instanceof Player shooter)) return;

        String weaponKey = WalhallaAPI.get().getWeaponPath()
            .getWeaponKey(shooter.getInventory().getItemInMainHand());
        if (weaponKey == null) return;
        projectileWeaponKeyByProjectile.put(projectile.getUniqueId(), weaponKey);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void cleanupProjectileWeaponContext(ProjectileHitEvent event) {
        projectileWeaponKeyByProjectile.remove(event.getEntity().getUniqueId());
    }

    private Player resolvePlayerDamager(Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player player) {
            return player;
        }
        return null;
    }

    private String resolveWeaponKeyFromDamager(Player attacker, Entity damager) {
        if (damager instanceof Projectile projectile) {
            String weaponKey = projectileWeaponKeyByProjectile.get(projectile.getUniqueId());
            if (weaponKey != null) return weaponKey;
        }
        return WalhallaAPI.get().getWeaponPath().getWeaponKey(attacker.getInventory().getItemInMainHand());
    }

    private void rememberKillContext(UUID victimUuid, UUID killerUuid, String weaponKey) {
        long nowMs = System.currentTimeMillis();
        lastKillContextByVictim.put(victimUuid, new KillContext(killerUuid, weaponKey, nowMs));
        sweepKillContextIfNeeded(nowMs);
    }

    private void sweepKillContextIfNeeded(long nowMs) {
        if (nowMs - lastKillContextSweepMs < KILL_CONTEXT_SWEEP_MS) return;
        lastKillContextSweepMs = nowMs;
        lastKillContextByVictim.entrySet().removeIf(entry -> entry.getValue().isExpired(nowMs));
    }

    private void spawnHitEffects(Entity victim, Set<Element> elements,
                                 DamageType damageType, boolean isCrit) {
        Location loc = victim instanceof LivingEntity le
            ? le.getLocation().add(0, le.getHeight() * 0.6, 0)
            : victim.getLocation().add(0, 1, 0);
        var world = victim.getWorld();

        if (isCrit) {
            world.spawnParticle(Particle.CRIT, loc, 20, 0.25, 0.4, 0.25, 0.25);
            world.spawnParticle(Particle.ENCHANT, loc, 12, 0.3, 0.4, 0.3, 0.2);
            world.playSound(loc, Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.9f, 1.35f);
            return; // crit visual overrides element
        }

        if (!elements.isEmpty()) {
            for (Element el : elements) {
                switch (el) {
                    case FUEGO -> {
                        world.spawnParticle(Particle.FLAME, loc, 10, 0.2, 0.25, 0.2, 0.06);
                        world.playSound(loc, Sound.ENTITY_BLAZE_HURT, 0.55f, 1.5f);
                    }
                    case HIELO -> {
                        world.spawnParticle(Particle.SNOWFLAKE, loc, 14, 0.25, 0.3, 0.25);
                        world.playSound(loc, Sound.BLOCK_GLASS_BREAK, 0.65f, 1.7f);
                    }
                    case RAYO -> {
                        world.spawnParticle(Particle.ELECTRIC_SPARK, loc, 14, 0.25, 0.3, 0.25);
                        world.playSound(loc, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.35f, 2.0f);
                    }
                    case VENENO -> {
                        world.spawnParticle(Particle.CRIT, loc, 8, 0.2, 0.3, 0.2, 0.05);
                        world.playSound(loc, Sound.ENTITY_SLIME_HURT, 0.55f, 1.6f);
                    }
                }
            }
            return;
        }

        // Plain physical hit
        switch (damageType) {
            case SLASHING    -> {
                world.spawnParticle(Particle.SWEEP_ATTACK, loc, 4, 0.1, 0.15, 0.1);
                world.playSound(loc, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.8f, 1.1f);
            }
            case BLUDGEONING -> {
                world.spawnParticle(Particle.EXPLOSION, loc, 2);
                world.playSound(loc, Sound.ENTITY_IRON_GOLEM_HURT, 0.55f, 1.2f);
            }
            case PIERCING    -> {
                world.spawnParticle(Particle.CRIT, loc, 6, 0.15, 0.2, 0.15, 0.08);
                world.playSound(loc, Sound.ENTITY_ARROW_HIT_PLAYER, 0.7f, 1.3f);
            }
            case MAGIC       -> {
                world.spawnParticle(Particle.ENCHANT, loc, 16, 0.25, 0.4, 0.25, 0.2);
                world.playSound(loc, Sound.ENTITY_ILLUSIONER_CAST_SPELL, 0.65f, 1.6f);
            }
        }
    }

    private void showCombatFeedback(Player attacker, double damage, boolean isCrit, int combo) {
        String dmgStr = String.format(Locale.US, "%.1f", damage);

        // Crit ActionBar
        if (isCrit) {
            String pct = combo >= 5 ? "  §6x" + combo : "";
            attacker.sendActionBar(Component.text("§6§l✦ CRÍTICO §f" + dmgStr + pct));
        } else if (combo >= 5) {
            int bonus = (int) ((comboTracker.getMultiplier(combo) - 1.0) * 100);
            attacker.sendActionBar(Component.text("§6x" + combo + " §8(+§e" + bonus + "%§8)  §f" + dmgStr));
        }
        // No ActionBar for plain hits — particles carry the feedback

        // Combo milestone title/subtitle
        if (comboTracker.isMilestone(combo)) {
            String title = switch (combo) {
                case 5  -> "§6§lx5 COMBO";
                case 10 -> "§e§lx10 COMBO";
                case 20 -> "§c§lx20 DOMINANTE";
                default -> "";
            };
            if (!title.isEmpty()) {
                attacker.sendTitle("", title, 2, 25, 8);
                attacker.getWorld().playSound(attacker.getLocation(),
                    Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5f, 1.5f + (combo / 20f));
            }
        }
    }

    // ── Status Effects ────────────────────────────────────────────────────────

    private void applyStatusEffects(Player attacker, Entity victim, DamageType damageType,
                                    Set<Element> elements, StatusEffect combined) {
        if (combined != null) {
            if (Math.random() < ELEMENT_STATUS_CHANCE) {
                statusManager.apply(victim, combined, 1);
                applySpecialCombined(attacker, victim, combined);
            }
            return;
        }

        for (Element element : elements) {
            if (Math.random() < ELEMENT_STATUS_CHANCE) {
                statusManager.apply(victim, element.getSingleElementStatus(), 1);
                applySpecialElement(attacker, victim, element);
            }
        }

        StatusEffect ipsEffect = damageType.getOnHitStatus();
        if (ipsEffect != null && Math.random() < IPS_STATUS_CHANCE)
            statusManager.apply(victim, ipsEffect, 1);
    }

    private void applySpecialElement(Player attacker, Entity victim, Element element) {
        if (element == Element.RAYO) applyChain(attacker, victim);
    }

    private void applySpecialCombined(Player attacker, Entity victim, StatusEffect combined) {
        switch (combined) {
            case BLAST     -> applyBlastAoe(attacker, victim);
            case RADIATION -> statusManager.apply(victim, StatusEffect.RADIATION, 1);
            default -> {}
        }
    }

    private void applyChain(Player attacker, Entity origin) {
        origin.getNearbyEntities(5, 5, 5).stream()
            .filter(e -> e instanceof LivingEntity && e != attacker)
            .limit(2)
            .forEach(e -> {
                statusManager.apply(e, StatusEffect.CHAIN, 1);
                if (e instanceof LivingEntity le) {
                    if (combatService != null) combatService.applySkillDamage(attacker, le, 3.0);
                }
            });
    }

    private void applyBlastAoe(Player attacker, Entity origin) {
        origin.getNearbyEntities(4, 4, 4).stream()
            .filter(e -> e instanceof LivingEntity && e != attacker)
            .forEach(e -> statusManager.apply(e, StatusEffect.STAGGER, 1));
        statusManager.apply(origin, StatusEffect.STAGGER, 1);
    }

    // ── XP on kill ────────────────────────────────────────────────────────────

    @EventHandler(ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        LivingEntity dead = event.getEntity();
        Player killer = dead.getKiller();
        long nowMs = System.currentTimeMillis();
        KillContext killContext = lastKillContextByVictim.remove(dead.getUniqueId());
        sweepKillContextIfNeeded(nowMs);

        // Death burst particles at mob location (visible to everyone)
        Location deathLoc = dead.getLocation().add(0, dead.getHeight() * 0.5, 0);
        dead.getWorld().spawnParticle(Particle.EXPLOSION,      deathLoc, 2);
        dead.getWorld().spawnParticle(Particle.LARGE_SMOKE,    deathLoc, 8, 0.3, 0.4, 0.3, 0.02f);
        dead.getWorld().spawnParticle(Particle.CRIT,           deathLoc, 12, 0.4, 0.5, 0.4, 0.15f);
        dead.getWorld().playSound(deathLoc, Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.6f, 0.85f);

        if (killer == null) return;
        if (dead instanceof Player) return;

        PlayerProfile killerProfile = WalhallaAPI.get().getPlayerData().get(killer);
        String weaponKey = killContext != null && killContext.matches(killer.getUniqueId(), nowMs)
            ? killContext.weaponKey
            : WalhallaAPI.get().getWeaponPath().getWeaponKey(killer.getInventory().getItemInMainHand());
        Branch branch = WalhallaAPI.get().getWeaponPath().resolveCombatBranch(killerProfile, weaponKey);
        long baseBranchXpReward = resolveBaseBranchXpReward(branch);

        WalhallaMobKillEvent mobKill = IntegrationBus.fireMobKill(
            killer, dead, weaponKey, branch, baseBranchXpReward, baseMobKillWcoin
        );
        if (mobKill.isCancelled()) return;

        Branch rewardBranch = mobKill.getBranch();
        long branchXpReward = mobKill.getBranchXpReward();
        long wcoinReward = mobKill.getWcoinReward();

        StringBuilder rewardText = new StringBuilder();

        if (rewardBranch != null
            && branchXpReward > 0
            && killerProfile != null
            && killerProfile.hasBranch(rewardBranch)) {
            boolean xpApplied = WalhallaAPI.get().getBranch().grantXP(killer, rewardBranch, branchXpReward);
            if (xpApplied) {
                rewardText.append("§6+").append(branchXpReward).append(" XP §7[§e")
                    .append(rewardBranch.getDisplayName()).append("§7]");
            }
        }

        if (wcoinReward > 0) {
            WalhallaAPI.get().getEconomy().awardWcoin(killer, wcoinReward, "mob_kill");
            if (!rewardText.isEmpty()) rewardText.append(" §8| ");
            rewardText.append("§6+").append(wcoinReward).append(" WCOIN");
        }

        boolean visualsEnabled = killer.getServer().getPluginManager().isPluginEnabled("WalhallaVisuals");
        if (!rewardText.isEmpty() && !visualsEnabled) {
            killer.sendActionBar(Component.text(rewardText.toString()));
        }
    }

    private long resolveBaseBranchXpReward(Branch branch) {
        if (!applyBranchXpMultipliers || branch == null) return baseMobKillXp;
        double multiplier = branchXpMultipliers.getOrDefault(branch, DEFAULT_BRANCH_XP_MULTIPLIER);
        if (multiplier <= 0.0D) return 0L;
        return Math.max(0L, Math.round(baseMobKillXp * multiplier));
    }

}
