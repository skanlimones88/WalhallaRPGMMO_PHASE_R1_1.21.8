package walhalla.mmo.combat.listeners;

import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import walhalla.mmo.core.api.player.Branch;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import walhalla.mmo.combat.ComboTracker;
import walhalla.mmo.combat.CombatDebugManager;
import walhalla.mmo.combat.DamageListenerConfig;
import walhalla.mmo.combat.damage.DamageBreakdown;
import walhalla.mmo.combat.tracking.MobContributionTracker;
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
import walhalla.mmo.combat.stats.StatsDamageHook;
import walhalla.mmo.core.api.ActionBarCoordinator;
import walhalla.mmo.core.api.CombatStats;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.integration.IntegrationBus;

import java.util.Locale;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import org.bukkit.Bukkit;

public class DamageListener implements Listener {

    private static final double CRIT_MULTIPLIER      = 1.75;
    private static final double IPS_STATUS_CHANCE     = 0.30;
    private static final double ELEMENT_STATUS_CHANCE = 0.25;

    // PDC keys for entities whose kills are handled by other systems (no double-reward).
    private static final org.bukkit.NamespacedKey KEY_WORLD_BOSS =
        new org.bukkit.NamespacedKey("walhalla", "world_boss");
    private static final org.bukkit.NamespacedKey KEY_SPELL_SPAWN =
        new org.bukkit.NamespacedKey("walhalla", "spell_spawn");

    private final DamageCalculator      calculator;
    private final WeaponDamageProfile   weaponProfile;
    private final StatusEffectManager   statusManager;
    private final ComboTracker          comboTracker;
    private final FloatingDamageNumber  floatingNumbers;
    private final HitstopManager        hitstop;
    private final CombatService         combatService;
    private final MobContributionTracker contributionTracker;
    private final CombatDebugManager    debugManager;
    private final long baseMobKillXpReward;
    private final long baseMobKillWcoinReward;
    private final boolean tankTauntEnabled;
    private final double mageSupportSelfHealRatio;
    private final double mageSupportAllyHealRatio;
    private final double mageSupportRadius;
    private final int mageSupportMaxAllies;
    private final boolean hitImmunityEnabled;
    private final long hitImmunityWindowMs;
    private final Map<UUID, Long> lastHitByVictim = new ConcurrentHashMap<>();

    public DamageListener(DamageCalculator calculator, WeaponDamageProfile weaponProfile,
                          StatusEffectManager statusManager,
                          ComboTracker comboTracker, FloatingDamageNumber floatingNumbers,
                          HitstopManager hitstop, CombatService combatService,
                          MobContributionTracker contributionTracker,
                          DamageListenerConfig config, CombatDebugManager debugManager) {
        this.calculator          = calculator;
        this.weaponProfile       = weaponProfile;
        this.statusManager       = statusManager;
        this.comboTracker        = comboTracker;
        this.floatingNumbers     = floatingNumbers;
        this.hitstop             = hitstop;
        this.combatService       = combatService;
        this.contributionTracker = contributionTracker;
        this.debugManager        = debugManager;
        this.baseMobKillXpReward    = Math.max(1L, config.baseMobKillXpReward());
        this.baseMobKillWcoinReward = Math.max(0L, config.baseMobKillWcoinReward());
        this.tankTauntEnabled       = config.tankTauntEnabled();
        this.mageSupportSelfHealRatio = Math.max(0.0D, config.mageSupportSelfHealRatio());
        this.mageSupportAllyHealRatio = Math.max(0.0D, config.mageSupportAllyHealRatio());
        this.mageSupportRadius      = Math.max(1.0D, config.mageSupportRadius());
        this.mageSupportMaxAllies   = Math.max(0, config.mageSupportMaxAllies());
        this.hitImmunityEnabled     = config.hitImmunityEnabled();
        this.hitImmunityWindowMs    = Math.max(0L, config.hitImmunityWindowMs());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;
        // Skip reentrant damage (chain lightning, AoE follow-ups, skill procs).
        // CombatService already ran the full pipeline for the originating hit;
        // re-processing here double-counts combos and re-procs status effects.
        if (CombatService.isReentrantDamage()) return;
        Entity victim = event.getEntity();

        ItemStack  weapon     = attacker.getInventory().getItemInMainHand();
        DamageType damageType = DamageType.fromMaterial(weapon.getType());
        String     weaponKey  = WalhallaAPI.get().getWeaponPath().getWeaponKey(weapon);
        PlayerProfile attackerProfile = WalhallaAPI.get().getPlayerData().get(attacker);

        if (weaponKey != null) {
            if (attackerProfile == null) {
                event.setCancelled(true);
                postActionBar(attacker, ActionBarCoordinator.Priority.STATUS,
                    "§cPerfil cargando... intenta de nuevo en un segundo.", 40);
                return;
            }
            if (!WalhallaAPI.get().getWeaponPath().canUseWeapon(attackerProfile, weaponKey)) {
                event.setCancelled(true);
                postActionBar(attacker, ActionBarCoordinator.Priority.SPELL,
                    "§cTu rama no puede usar §e" + weaponKey + "§c.", 60);
                return;
            }
        }

        if (hitImmunityEnabled && victim instanceof LivingEntity living && isWithinHitImmunity(living.getUniqueId())) {
            event.setCancelled(true);
            return;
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
        int combo = comboTracker.recordHit(attacker.getUniqueId());

        // ── Damage calculation ────────────────────────────────────────────────
        String effectiveWeaponKey = weaponKey != null ? weaponKey : "SWORD";
        double finalDamage;
        if (debugManager.isDebug(attacker.getUniqueId())) {
            DamageBreakdown breakdown = calculator.calculateWithBreakdown(
                attacker, victim, event.getDamage(), damageType, effectiveWeaponKey, elements, combined);
            finalDamage = breakdown.finalDamage();
            if (isCrit) finalDamage *= CRIT_MULTIPLIER;
            for (String line : breakdown.toDebugLines(attacker.getName(), victim.getName(), isCrit)) {
                attacker.sendMessage(line);
            }
        } else {
            finalDamage = calculator.calculate(
                attacker, victim, event.getDamage(), damageType, effectiveWeaponKey, elements, combined);
            if (isCrit) finalDamage *= CRIT_MULTIPLIER;
        }

        // ── Stats pipeline hook (WalhallaCore AccumulativeStatManager) ───────
        // v1: apply attacker's ATTACK_DAMAGE stat as a flat bonus in front of the
        // existing DamageCalculator. Crit/elemental/resist stats will be wired in a
        // later pass — search for "StatsDamageHook" to extend.
        double statsBonus = StatsDamageHook.extraFlatDamage(attacker);
        if (statsBonus > 0.0D) finalDamage += statsBonus;

        // ── Victim-side defenses: DODGE → PARRY → BLOCK_POWER ─────────────────
        if (victim instanceof LivingEntity living) {
            StatsDamageHook.DefenseResult def =
                StatsDamageHook.victimDefenseRoll(living, finalDamage);

            if (def.dodged()) {
                event.setCancelled(true);
                spawnDodgeFeedback(attacker, living);
                return;
            }
            if (def.parried()) {
                event.setCancelled(true);
                spawnParryFeedback(attacker, living);
                if (def.reflectedDamage() > 0.0D) {
                    attacker.damage(def.reflectedDamage(), living);
                }
                return;
            }
            if (def.blocked()) {
                spawnBlockFeedback(living);
            }
            finalDamage = def.finalDamage();
        }

        // ── Fire WalhallaDamageEvent ──────────────────────────────────────────
        WalhallaDamageEvent walhallaEvent = new WalhallaDamageEvent(
            attacker, victim, damageType, elements, combined, finalDamage
        );
        attacker.getServer().getPluginManager().callEvent(walhallaEvent);
        if (walhallaEvent.isCancelled()) { event.setCancelled(true); return; }

        event.setDamage(walhallaEvent.getFinalDamage());
        double displayDamage = walhallaEvent.getFinalDamage();

        // Track per-mob damage contribution for assist rewards (mobs only, not players)
        if (victim instanceof LivingEntity le && !(victim instanceof Player)) {
            contributionTracker.recordHit(attacker, le, displayDamage);
        }

        // ── Hit feedback ──────────────────────────────────────────────────────
        spawnHitEffects(victim, elements, damageType, isCrit);
        showCombatFeedback(attacker, displayDamage, isCrit, combo);

        // Role utility hooks: tank taunt and mage support sustain.
        if (tankTauntEnabled
            && "HAMMER".equals(weaponKey)
            && attackerProfile != null
            && attackerProfile.hasBranch(Branch.TANQUE)
            && victim instanceof Mob mob) {
            mob.setTarget(attacker);
        }
        if ("STAFF".equals(weaponKey)
            && attackerProfile != null
            && attackerProfile.hasBranch(Branch.MAGO)) {
            applyMageSupportHealing(attacker, displayDamage);
        }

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

    private void spawnDodgeFeedback(Player attacker, LivingEntity victim) {
        Location loc = victim.getLocation().add(0, victim.getHeight() * 0.7, 0);
        var world = victim.getWorld();
        world.spawnParticle(Particle.CLOUD, loc, 12, 0.35, 0.35, 0.35, 0.02);
        world.playSound(loc, Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 1.6f);
        if (victim instanceof Player vp) {
            postActionBar(vp, ActionBarCoordinator.Priority.STATUS, "§b§l¡Esquiva!", 30);
        }
        postActionBar(attacker, ActionBarCoordinator.Priority.STATUS, "§7§oTu golpe falló…", 30);
    }

    private void spawnParryFeedback(Player attacker, LivingEntity victim) {
        Location loc = victim.getLocation().add(0, victim.getHeight() * 0.7, 0);
        var world = victim.getWorld();
        world.spawnParticle(Particle.CRIT, loc, 18, 0.3, 0.3, 0.3, 0.4);
        world.playSound(loc, Sound.ITEM_SHIELD_BLOCK, 1.0f, 0.7f);
        if (victim instanceof Player vp) {
            postActionBar(vp, ActionBarCoordinator.Priority.STATUS, "§e§l¡Parada!", 30);
        }
        postActionBar(attacker, ActionBarCoordinator.Priority.STATUS, "§e§oFuiste contraatacado.", 30);
    }

    private void spawnBlockFeedback(LivingEntity victim) {
        Location loc = victim.getLocation().add(0, victim.getHeight() * 0.6, 0);
        victim.getWorld().playSound(loc, Sound.ITEM_SHIELD_BLOCK, 0.7f, 1.1f);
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
            postActionBar(attacker, ActionBarCoordinator.Priority.COMBAT,
                "§6§l✦ CRÍTICO §f" + dmgStr + pct, 40);
        } else if (combo >= 5) {
            int bonus = (int) ((comboTracker.getMultiplier(combo) - 1.0) * 100);
            postActionBar(attacker, ActionBarCoordinator.Priority.COMBAT,
                "§6x" + combo + " §8(+§e" + bonus + "%§8)  §f" + dmgStr, 40);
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
        lastHitByVictim.remove(dead.getUniqueId());
        Player killer = dead.getKiller();

        // Death burst particles at mob location (visible to everyone)
        Location deathLoc = dead.getLocation().add(0, dead.getHeight() * 0.5, 0);
        dead.getWorld().spawnParticle(Particle.EXPLOSION,      deathLoc, 2);
        dead.getWorld().spawnParticle(Particle.LARGE_SMOKE,    deathLoc, 8, 0.3, 0.4, 0.3, 0.02f);
        dead.getWorld().spawnParticle(Particle.CRIT,           deathLoc, 12, 0.4, 0.5, 0.4, 0.15f);
        dead.getWorld().playSound(deathLoc, Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.6f, 0.85f);

        if (killer == null) {
            contributionTracker.clear(dead);
            return;
        }
        if (dead instanceof Player) {
            contributionTracker.clear(dead);
            return;
        }

        // World bosses and spell-spawned mobs are handled by their own systems.
        // Firing fireMobKill here would double-advance quest/daily objectives.
        var pdc = dead.getPersistentDataContainer();
        if (pdc.has(KEY_WORLD_BOSS, org.bukkit.persistence.PersistentDataType.BYTE)) {
            contributionTracker.clear(dead);
            return;
        }
        if (pdc.has(KEY_SPELL_SPAWN, org.bukkit.persistence.PersistentDataType.BYTE)) {
            contributionTracker.clear(dead);
            return;
        }

        String weaponKey = WalhallaAPI.get().getWeaponPath()
            .getWeaponKey(killer.getInventory().getItemInMainHand());
        Branch branch = weaponKeyToBranch(weaponKey);

        long baseMobKillWcraftReward = mobWcraftReward(dead.getType());
        WalhallaMobKillEvent mobKill = IntegrationBus.fireMobKill(
            killer, dead, weaponKey, branch,
            baseMobKillXpReward, baseMobKillWcoinReward, baseMobKillWcraftReward
        );
        if (mobKill.isCancelled()) return;

        Branch rewardBranch = mobKill.getBranch();
        long branchXpReward = mobKill.getBranchXpReward();
        long wcoinReward = mobKill.getWcoinReward();
        long wcraftReward = mobKill.getWcraftReward();

        StringBuilder rewardText = new StringBuilder();

        if (rewardBranch != null && branchXpReward > 0) {
            WalhallaAPI.get().getBranch().grantXP(killer, rewardBranch, branchXpReward);
            rewardText.append("§6+").append(branchXpReward).append(" XP §7[§e")
                .append(rewardBranch.getDisplayName()).append("§7]");
        }

        if (wcoinReward > 0) {
            WalhallaAPI.get().getEconomy().awardWcoin(killer, wcoinReward, "mob_kill");
            if (!rewardText.isEmpty()) rewardText.append(" §8| ");
            rewardText.append("§6+").append(wcoinReward).append(" WCOIN");
        }

        if (wcraftReward > 0) {
            WalhallaAPI.get().getEconomy().depositWcraft(killer, wcraftReward);
            if (!rewardText.isEmpty()) rewardText.append(" §8| ");
            rewardText.append("§b+").append(wcraftReward).append(" WCRAFT");
        }

        boolean visualsEnabled = killer.getServer().getPluginManager().isPluginEnabled("WalhallaVisuals");
        if (!rewardText.isEmpty() && !visualsEnabled) {
            postActionBar(killer, ActionBarCoordinator.Priority.PROGRESS, rewardText.toString(), 80);
        }

        // Assist rewards: players who dealt ≥5 HP and ≥5% of total damage, up to 5 assisters
        var assists = contributionTracker.consumeAssists(dead, killer.getUniqueId(), 5.0, 0.05, 5);
        for (var contrib : assists) {
            Player assistant = Bukkit.getPlayer(contrib.playerUuid());
            if (assistant == null || !assistant.isOnline()) continue;
            String aWeaponKey = WalhallaAPI.get().getWeaponPath()
                .getWeaponKey(assistant.getInventory().getItemInMainHand());
            Branch aBranch = weaponKeyToBranch(aWeaponKey);
            IntegrationBus.fireMobKill(assistant, dead, aWeaponKey, aBranch,
                Math.max(1L, baseMobKillXpReward / 2), Math.max(0L, baseMobKillWcoinReward / 2));
        }
    }

    /** Post to ActionBarCoordinator if available; fall back to direct sendActionBar. */
    private static void postActionBar(Player player, int priority, String message, int ttlTicks) {
        var ab = WalhallaAPI.get().getActionBar();
        if (ab != null) {
            ab.post(player.getUniqueId(), priority, message, ttlTicks);
        } else {
            player.sendActionBar(Component.text(message));
        }
    }

    /**
     * WCRAFT granted per mob kill based on mob tier.
     * Sources the second-currency loop for combat-branch players (GUERRERO, CAZADOR, MAGO, TANQUE).
     */
    private static long mobWcraftReward(org.bukkit.entity.EntityType type) {
        if (type == null) return 1L;
        return switch (type) {
            // T8 — world-ending bosses (handled by BossManager; fall-through as 0 here)
            case ENDER_DRAGON, WITHER -> 0L;
            // T7 — elite/guardian tier
            case WARDEN -> 15L;
            // T6 — raid/nether elites
            case EVOKER, ELDER_GUARDIAN, PIGLIN_BRUTE -> 8L;
            // T5 — nether mid-tier
            case GHAST, GUARDIAN, PHANTOM, VINDICATOR -> 6L;
            // T4 — nether / special
            case BLAZE, WITHER_SKELETON, PIGLIN, WITCH -> 4L;
            // T3 — mid-tier overworld
            case ENDERMAN, DROWNED, CAVE_SPIDER, CREEPER -> 3L;
            // T2 — basic overworld
            case ZOMBIE, SKELETON, SPIDER, SLIME, RABBIT -> 2L;
            // T1 — common passive mobs
            default -> 1L;
        };
    }

    private Branch weaponKeyToBranch(String key) {
        if (key == null) return null;
        return switch (key) {
            case "SWORD", "AXE", "HAMMER" -> Branch.GUERRERO;
            case "BOW"   -> Branch.CAZADOR;
            case "STAFF" -> Branch.MAGO;
            default      -> null;
        };
    }

    private boolean isWithinHitImmunity(UUID victimUuid) {
        if (hitImmunityWindowMs <= 0L) return false;
        long now = System.currentTimeMillis();
        AtomicBoolean blocked = new AtomicBoolean(false);
        lastHitByVictim.compute(victimUuid, (key, previous) -> {
            if (previous != null && now - previous < hitImmunityWindowMs) {
                blocked.set(true);
                return previous;
            }
            return now;
        });
        return blocked.get();
    }

    private void applyMageSupportHealing(Player caster, double dealtDamage) {
        if (dealtDamage <= 0.0D) return;
        if (mageSupportSelfHealRatio > 0.0D) {
            heal(caster, dealtDamage * mageSupportSelfHealRatio);
        }
        if (mageSupportAllyHealRatio <= 0.0D || mageSupportMaxAllies <= 0) return;

        List<Player> allies = caster.getWorld().getNearbyEntities(caster.getLocation(), mageSupportRadius, mageSupportRadius, mageSupportRadius).stream()
            .filter(entity -> entity instanceof Player)
            .map(entity -> (Player) entity)
            .filter(player -> !player.getUniqueId().equals(caster.getUniqueId()))
            .sorted(Comparator.comparingDouble(player -> player.getLocation().distanceSquared(caster.getLocation())))
            .limit(mageSupportMaxAllies)
            .toList();

        double healAmount = dealtDamage * mageSupportAllyHealRatio;
        for (Player ally : allies) {
            heal(ally, healAmount);
        }
    }

    private void heal(Player player, double amount) {
        if (amount <= 0.0D) return;
        var attr = player.getAttribute(Attribute.MAX_HEALTH);
        double maxHealth = attr != null ? attr.getValue() : 20.0D;
        player.setHealth(Math.min(maxHealth, player.getHealth() + amount));
    }
}
