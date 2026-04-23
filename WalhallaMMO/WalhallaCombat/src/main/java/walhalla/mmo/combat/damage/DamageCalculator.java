package walhalla.mmo.combat.damage;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.Statistic;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.combat.ComboTracker;
import walhalla.mmo.combat.api.DamageType;
import walhalla.mmo.combat.api.Element;
import walhalla.mmo.combat.api.StatusEffect;
import walhalla.mmo.combat.status.StatusEffectManager;
import walhalla.mmo.core.api.CombatStats;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.managers.XPManager;
import walhalla.mmo.core.managers.WeaponPathManager;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Hypixel-inspired damage formula:
 *
 *   raw   = baseDmg * (1 + affinityBonus)
 *   typed = raw  * (1 + strBonus   [physical]) or (1 + intBonus [magic/element])
 *   elem  = typed * elementMultiplier
 *   final = elem  * statusMultipliers * victimDefenseMultiplier
 *
 * All stat bonuses are derived from branch XP via CombatStatsProvider:
 *   STR (+1% phys/pt, GUERRERO) · INT (+1% magic/pt, MAGO) · END (defense, TANQUE)
 *
 * MAGIC damage type and element hits scale with INT; physical types scale with STR.
 */
public class DamageCalculator {

    // Default affinity tier damage bonuses (additive %).
    private static final double[] DEFAULT_AFFINITY_BONUS = {0.0, 0.05, 0.12, 0.22, 0.35, 0.50};

    // Element damage bonus (on top of affinity + stat bonus)
    private static final double ELEMENT_DMG_BONUS  = 0.15;
    private static final double COMBINED_DMG_BONUS = 0.30;
    private static final Map<String, Double> DEFAULT_SUBRAMA_MULTIPLIERS = Map.ofEntries(
        Map.entry("DUELO", 1.15D),
        Map.entry("BERSERKER", 1.25D),
        Map.entry("DEVASTADOR", 1.20D),
        Map.entry("IRACUNDO", 1.18D),
        Map.entry("GUARDIAN", 0.90D),
        Map.entry("ROMPEMUROS", 1.22D),
        Map.entry("FRANCOTIRADOR", 1.20D),
        Map.entry("TRAMPA", 1.05D),
        Map.entry("FUEGO", 1.10D),
        Map.entry("HIELO", 1.05D),
        Map.entry("RAYO", 1.08D),
        Map.entry("VENENO", 1.08D)
    );

    private final WeaponPathManager   weaponPathManager;
    private final StatusEffectManager statusManager;
    private final ComboTracker comboTracker;
    private final double warriorOutgoingMultiplier;
    private final double tankOutgoingMultiplier;
    private final double hunterOutgoingMultiplier;
    private final double mageOutgoingMultiplier;
    private final double tankIncomingMultiplier;
    private final double mageMagicDamageBonus;
    private final int pvpGapThresholdLevels;
    private final double pvpGapMaxReduction;
    private final boolean newbieProtectionEnabled;
    private final long newbieProtectionHours;
    private final double newbieIncomingDamageMultiplier;
    private final double[] affinityBonusByTier;
    private final boolean subramaMultipliersEnabled;
    private final Map<String, Double> subramaMultipliers;

    private static final long SUBRAMA_REFLECTION_RETRY_MS = 10_000L;
    private volatile long subramaReflectionLastAttemptAt;
    private volatile boolean subramaReflectionReady;
    private volatile Method walhallaSkillsGetSkillEngine;
    private volatile Method skillEngineGetSubramaManager;
    private volatile Method subramaManagerGetSubrama;

    public DamageCalculator(WeaponPathManager weaponPathManager,
                            StatusEffectManager statusManager,
                            ComboTracker comboTracker,
                            org.bukkit.configuration.file.FileConfiguration config) {
        this.weaponPathManager = weaponPathManager;
        this.statusManager     = statusManager;
        this.comboTracker      = comboTracker;
        this.warriorOutgoingMultiplier = config.getDouble("multiplier.GUERRERO", 1.0D);
        this.tankOutgoingMultiplier = config.getDouble("multiplier.TANQUE", 0.95D);
        this.hunterOutgoingMultiplier = config.getDouble("multiplier.CAZADOR", 0.95D);
        this.mageOutgoingMultiplier = config.getDouble("multiplier.MAGO", 0.85D);

        this.tankIncomingMultiplier = clamp(config.getDouble("role-balance.tank.incoming-damage-multiplier", 0.80D), 0.20D, 1.0D);
        this.mageMagicDamageBonus = clamp(config.getDouble("role-balance.mage.magic-damage-bonus", 0.15D), 0.0D, 2.0D);

        this.pvpGapThresholdLevels = Math.max(0, config.getInt("pvp-balance.level-gap-protection.threshold-levels", 15));
        this.pvpGapMaxReduction = clamp(config.getDouble("pvp-balance.level-gap-protection.max-reduction", 0.50D), 0.0D, 0.95D);
        this.newbieProtectionEnabled = config.getBoolean("pvp-balance.newbie-protection.enabled", true);
        this.newbieProtectionHours = Math.max(0L, config.getLong("pvp-balance.newbie-protection.playtime-hours", 10L));
        this.newbieIncomingDamageMultiplier = clamp(
            config.getDouble("pvp-balance.newbie-protection.incoming-damage-multiplier", 0.50D),
            0.05D,
            1.0D
        );
        this.affinityBonusByTier = loadAffinityBonusByTier(config.getDoubleList("affinity.bonus-by-tier"));
        this.subramaMultipliersEnabled = config.getBoolean("subrama.enabled", true);
        this.subramaMultipliers = loadSubramaMultipliers(config.getConfigurationSection("subrama"));
    }

    /**
     * Calculates damage and returns a full step-by-step breakdown for debug/balance purposes.
     * Only call this when the attacker has debug mode active — it is slightly more expensive
     * than {@link #calculate} due to GearScoreCalculator calls for IP fields.
     */
    public DamageBreakdown calculateWithBreakdown(Player attacker, Entity victim, double baseDamage,
                                                   DamageType damageType, String weaponKey,
                                                   Set<Element> elements, StatusEffect combined) {
        PlayerProfile attackerProfile = WalhallaAPI.get().getPlayerData().get(attacker);
        CombatStats   attackerStats   = attackerProfile != null
            ? WalhallaAPI.get().getCombatStats().compute(attackerProfile)
            : CombatStats.ZERO;

        double damage = baseDamage;
        final double base = damage;

        // 1. Affinity tier bonus
        if (attackerProfile != null && weaponKey != null) {
            int tier = weaponPathManager.getAffinityTier(attackerProfile, weaponKey);
            damage *= (1.0 + affinityBonusByTier[Math.min(tier, affinityBonusByTier.length - 1)]);
        }
        final double afterAffinity = damage;

        // 2. Stat bonus
        boolean isMagicHit = damageType == DamageType.MAGIC || !elements.isEmpty();
        damage *= (1.0 + (isMagicHit ? attackerStats.magicBonus() : attackerStats.physicalBonus()));
        final double afterStat = damage;

        // 2.5 Role baseline + subrama + mage magic
        Branch role = roleForWeapon(weaponKey);
        damage *= outgoingMultiplier(role);
        if (role == Branch.MAGO && isMagicHit) {
            damage *= (1.0 + mageMagicDamageBonus);
        }
        if (subramaMultipliersEnabled && weaponKey != null) {
            String subrama = resolveSubrama(attacker, weaponKey);
            if (subrama != null) {
                damage *= subramaMultipliers.getOrDefault(subrama.toUpperCase(Locale.ROOT), 1.0D);
            }
        }
        final double afterSubrole = damage;

        // 3. Element bonuses
        if (!elements.isEmpty()) {
            damage *= (1.0 + ELEMENT_DMG_BONUS * elements.size());
        }
        if (combined != null) {
            damage *= (1.0 + COMBINED_DMG_BONUS);
        }
        final double afterElement = damage;

        // 4. Status multipliers
        damage *= statusManager.getOutgoingDamageMultiplier(attacker);
        damage *= statusManager.getIncomingDamageMultiplier(victim);
        final double afterStatus = damage;

        // 5. Victim defense
        if (victim instanceof Player defPlayer) {
            PlayerProfile defProfile = WalhallaAPI.get().getPlayerData().get(defPlayer);
            if (defProfile != null) {
                CombatStats defStats = WalhallaAPI.get().getCombatStats().compute(defProfile);
                damage *= defStats.defenseMultiplier();
                if (defProfile.hasBranch(Branch.TANQUE)) {
                    damage *= tankIncomingMultiplier;
                }
            }
            if (attackerProfile != null) {
                damage *= pvpGapProtection(attackerProfile, defProfile);
            }
            if (newbieProtectionEnabled) {
                damage *= newbieProtectionMultiplier(defPlayer);
            }

            // 5b. Home-territory defender advantage: +20% PvP damage when the attacker is
            //     a member of the guild that owns the territory they are both fighting in.
            //     Does not apply between guildmates (friendly fire scenario).
            damage *= territoryDefenderBonus(attacker, defPlayer);
        }
        final double afterDefense = damage;

        // 6. Combo
        int combo = comboTracker.getCombo(attacker.getUniqueId());
        damage *= comboTracker.getMultiplier(combo);
        final double afterCombo = damage;

        // IP fields (informational — scaling not yet wired in)
        int attackerIp = walhalla.mmo.core.api.GearScoreCalculator.calculate(attacker);
        int defenderIp = victim instanceof Player defP
            ? walhalla.mmo.core.api.GearScoreCalculator.calculate(defP) : 0;

        return new DamageBreakdown(
            base, afterAffinity, afterStat, afterSubrole,
            afterElement, afterStatus, afterDefense, afterCombo, afterCombo,
            attackerIp, defenderIp, 1.0, false
        );
    }

    /**
     * @param attacker   the attacking player
     * @param victim     the target entity
     * @param baseDamage vanilla event damage
     * @param damageType IPS weapon damage type
     * @param weaponKey  affinity key (e.g. "SWORD", "STAFF")
     * @param elements   elemental enchants on the weapon
     * @param combined   combined element status (or null)
     * @return final damage to apply
     */
    public double calculate(Player attacker, Entity victim, double baseDamage,
                            DamageType damageType, String weaponKey,
                            Set<Element> elements, StatusEffect combined) {

        PlayerProfile attackerProfile = WalhallaAPI.get().getPlayerData().get(attacker);
        CombatStats   attackerStats   = attackerProfile != null
            ? WalhallaAPI.get().getCombatStats().compute(attackerProfile)
            : CombatStats.ZERO;

        // 1. Affinity tier bonus
        double damage = baseDamage;
        if (attackerProfile != null && weaponKey != null) {
            int tier = weaponPathManager.getAffinityTier(attackerProfile, weaponKey);
            damage *= (1.0 + affinityBonusByTier[Math.min(tier, affinityBonusByTier.length - 1)]);
        }

        // 2. Stat bonus — physical or magic depending on weapon type / elements
        boolean isMagicHit = damageType == DamageType.MAGIC || !elements.isEmpty();
        if (isMagicHit) {
            damage *= (1.0 + attackerStats.magicBonus());
        } else {
            damage *= (1.0 + attackerStats.physicalBonus());
        }

        // 2.5 Role baseline multipliers by weapon role (keeps roles differentiated).
        Branch role = roleForWeapon(weaponKey);
        damage *= outgoingMultiplier(role);
        if (role == Branch.MAGO && isMagicHit) {
            damage *= (1.0 + mageMagicDamageBonus);
        }
        if (subramaMultipliersEnabled && weaponKey != null) {
            String subrama = resolveSubrama(attacker, weaponKey);
            if (subrama != null) {
                damage *= subramaMultipliers.getOrDefault(subrama.toUpperCase(Locale.ROOT), 1.0D);
            }
        }

        // 3. Element bonuses
        if (!elements.isEmpty()) {
            damage *= (1.0 + ELEMENT_DMG_BONUS * elements.size());
        }
        if (combined != null) {
            damage *= (1.0 + COMBINED_DMG_BONUS);
        }

        // 4. Status multipliers on attacker and victim
        damage *= statusManager.getOutgoingDamageMultiplier(attacker);
        damage *= statusManager.getIncomingDamageMultiplier(victim);

        // 5. Victim's defense reduction (only if victim is a player)
        if (victim instanceof Player defPlayer) {
            PlayerProfile defProfile = WalhallaAPI.get().getPlayerData().get(defPlayer);
            if (defProfile != null) {
                CombatStats defStats = WalhallaAPI.get().getCombatStats().compute(defProfile);
                damage *= defStats.defenseMultiplier();
                if (defProfile.hasBranch(Branch.TANQUE)) {
                    damage *= tankIncomingMultiplier;
                }
            }
            if (attackerProfile != null) {
                damage *= pvpGapProtection(attackerProfile, defProfile);
            }
            if (newbieProtectionEnabled) {
                damage *= newbieProtectionMultiplier(defPlayer);
            }

            // 5b. Home-territory defender advantage: +20% PvP damage when the attacker is
            //     a member of the guild that owns the territory they are both fighting in.
            //     Does not apply between guildmates (friendly fire scenario).
            damage *= territoryDefenderBonus(attacker, defPlayer);
        }

        // 6. Combo bonus (tracked in real time by ComboTracker).
        int combo = comboTracker.getCombo(attacker.getUniqueId());
        damage *= comboTracker.getMultiplier(combo);

        return damage;
    }

    private Branch roleForWeapon(String weaponKey) {
        if (weaponKey == null) return Branch.GUERRERO;
        return switch (weaponKey) {
            case "HAMMER" -> Branch.TANQUE;
            case "BOW" -> Branch.CAZADOR;
            case "STAFF" -> Branch.MAGO;
            default -> Branch.GUERRERO;
        };
    }

    private double outgoingMultiplier(Branch role) {
        return switch (role) {
            case TANQUE -> tankOutgoingMultiplier;
            case CAZADOR -> hunterOutgoingMultiplier;
            case MAGO -> mageOutgoingMultiplier;
            default -> warriorOutgoingMultiplier;
        };
    }

    private double pvpGapProtection(PlayerProfile attackerProfile, PlayerProfile victimProfile) {
        if (attackerProfile == null || victimProfile == null) return 1.0D;
        if (pvpGapThresholdLevels <= 0 || pvpGapMaxReduction <= 0.0D) return 1.0D;

        int attackerLevel = combatPowerLevel(attackerProfile);
        int victimLevel = combatPowerLevel(victimProfile);
        int delta = attackerLevel - victimLevel;
        if (delta <= pvpGapThresholdLevels) return 1.0D;

        int extra = delta - pvpGapThresholdLevels;
        int range = Math.max(1, XPManager.MAX_BRANCH_LEVEL - pvpGapThresholdLevels);
        double ratio = Math.min(1.0D, (double) extra / range);
        double reduction = ratio * pvpGapMaxReduction;
        return Math.max(0.05D, 1.0D - reduction);
    }

    private int combatPowerLevel(PlayerProfile profile) {
        XPManager xpManager = WalhallaAPI.get().getXP();
        int max = 0;
        for (Branch branch : Branch.values()) {
            if (!branch.isCombat()) continue;
            if (!profile.hasBranch(branch)) continue;
            max = Math.max(max, xpManager.getBranchLevel(profile, branch));
        }
        return max;
    }

    /**
     * Returns 1.20 when the attacker is fighting in their guild's owned territory against
     * a player who is not a member of the same guild. Returns 1.0 in all other cases.
     *
     * <p>Uses {@link walhalla.mmo.core.api.GuildsAPI} which is null when WalhallaGuilds is
     * not loaded — the multiplier is safely skipped in that case.</p>
     */
    private double territoryDefenderBonus(Player attacker, Player victim) {
        var guildsAPI = WalhallaAPI.get().getGuilds();
        if (guildsAPI == null) return 1.0D;

        int attackerGuildId = guildsAPI.getPlayerGuildId(attacker.getUniqueId());
        if (attackerGuildId < 0) return 1.0D; // attacker has no guild

        int territoryOwner = guildsAPI.getTerritoryOwnerGuildIdAt(attacker.getUniqueId());
        if (territoryOwner != attackerGuildId) return 1.0D; // not in own guild's territory

        int victimGuildId = guildsAPI.getPlayerGuildId(victim.getUniqueId());
        if (victimGuildId == attackerGuildId) return 1.0D; // guildmates — no bonus

        return 1.20D;
    }

    private double newbieProtectionMultiplier(Player defender) {
        long ticksPlayed = defender.getStatistic(Statistic.PLAY_ONE_MINUTE);
        long hoursPlayed = ticksPlayed / 20L / 3600L;
        return hoursPlayed < newbieProtectionHours ? newbieIncomingDamageMultiplier : 1.0D;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private Map<String, Double> loadSubramaMultipliers(ConfigurationSection subramaSection) {
        Map<String, Double> loaded = new HashMap<>(DEFAULT_SUBRAMA_MULTIPLIERS);
        if (subramaSection == null) return Map.copyOf(loaded);

        ConfigurationSection multipliersSection = subramaSection.getConfigurationSection("multipliers");
        if (multipliersSection == null) return Map.copyOf(loaded);

        for (String key : multipliersSection.getKeys(false)) {
            double baseline = loaded.getOrDefault(key.toUpperCase(Locale.ROOT), 1.0D);
            double configured = multipliersSection.getDouble(key, baseline);
            loaded.put(key.toUpperCase(Locale.ROOT), clamp(configured, 0.25D, 3.0D));
        }
        return Map.copyOf(loaded);
    }

    private double[] loadAffinityBonusByTier(List<Double> configured) {
        if (configured == null || configured.isEmpty()) {
            return DEFAULT_AFFINITY_BONUS.clone();
        }

        double[] values = new double[configured.size()];
        for (int i = 0; i < configured.size(); i++) {
            double raw = configured.get(i) == null ? 0.0D : configured.get(i);
            values[i] = clamp(raw, 0.0D, 5.0D);
        }
        if (values[0] != 0.0D) {
            values[0] = 0.0D;
        }
        return values;
    }

    private String resolveSubrama(Player attacker, String weaponKey) {
        if (attacker == null || weaponKey == null || weaponKey.isBlank()) return null;
        if (!ensureSubramaReflection()) return null;

        Plugin skillsPlugin = Bukkit.getPluginManager().getPlugin("WalhallaSkills");
        if (skillsPlugin == null || !skillsPlugin.isEnabled()) return null;

        try {
            Object skillEngine = walhallaSkillsGetSkillEngine.invoke(skillsPlugin);
            if (skillEngine == null) return null;
            Object subramaManager = skillEngineGetSubramaManager.invoke(skillEngine);
            if (subramaManager == null) return null;
            Object raw = subramaManagerGetSubrama.invoke(subramaManager, attacker.getUniqueId(), weaponKey);
            return raw instanceof String value && !value.isBlank() ? value : null;
        } catch (ReflectiveOperationException ignored) {
            subramaReflectionReady = false;
            return null;
        }
    }

    private boolean ensureSubramaReflection() {
        if (subramaReflectionReady) return true;

        long now = System.currentTimeMillis();
        if ((now - subramaReflectionLastAttemptAt) < SUBRAMA_REFLECTION_RETRY_MS) {
            return false;
        }
        subramaReflectionLastAttemptAt = now;

        Plugin skillsPlugin = Bukkit.getPluginManager().getPlugin("WalhallaSkills");
        if (skillsPlugin == null || !skillsPlugin.isEnabled()) return false;

        try {
            Method getSkillEngineMethod = skillsPlugin.getClass().getMethod("getSkillEngine");
            Object skillEngine = getSkillEngineMethod.invoke(skillsPlugin);
            if (skillEngine == null) return false;

            Method getSubramaManagerMethod = skillEngine.getClass().getMethod("getSubramaManager");
            Object subramaManager = getSubramaManagerMethod.invoke(skillEngine);
            if (subramaManager == null) return false;

            Method getSubramaMethod = subramaManager.getClass().getMethod("getSubrama", UUID.class, String.class);

            walhallaSkillsGetSkillEngine = getSkillEngineMethod;
            skillEngineGetSubramaManager = getSubramaManagerMethod;
            subramaManagerGetSubrama = getSubramaMethod;
            subramaReflectionReady = true;
            return true;
        } catch (ReflectiveOperationException ignored) {
            subramaReflectionReady = false;
            return false;
        }
    }
}
