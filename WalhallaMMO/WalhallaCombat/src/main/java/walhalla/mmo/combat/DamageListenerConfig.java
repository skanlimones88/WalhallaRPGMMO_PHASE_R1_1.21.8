package walhalla.mmo.combat;

import org.bukkit.configuration.file.FileConfiguration;

/**
 * Immutable configuration bundle for {@link walhalla.mmo.combat.listeners.DamageListener}.
 *
 * <p>All combat tuning values live here so that the DamageListener constructor stays stable
 * regardless of how many config keys are added over time. Build via
 * {@link #fromConfig(FileConfiguration)}.</p>
 *
 * <p><b>IP Scaling fields</b> are included now (default disabled) so that the constructor
 * does not need a second refactor when issues #103-#106 (Item Power tier system) are
 * implemented. Set {@code ipScalingEnabled: true} in config.yml to activate.</p>
 */
public record DamageListenerConfig(
    // ── Kill rewards ──────────────────────────────────────────────────────────
    long   baseMobKillXpReward,
    long   baseMobKillWcoinReward,

    // ── Role balance ──────────────────────────────────────────────────────────
    boolean tankTauntEnabled,
    double  mageSupportSelfHealRatio,
    double  mageSupportAllyHealRatio,
    double  mageSupportRadius,
    int     mageSupportMaxAllies,

    // ── Hit immunity ──────────────────────────────────────────────────────────
    boolean hitImmunityEnabled,
    long    hitImmunityWindowMs,

    // ── Item Power scaling (disabled until #103-#106 are complete) ───────────
    boolean ipScalingEnabled,
    double  ipScalingFactor,
    int     ipNormalizationBase,
    double  ipCapMultiplier
) {

    public static DamageListenerConfig fromConfig(FileConfiguration cfg) {
        return new DamageListenerConfig(
            cfg.getLong("rewards.mob-kill.base-branch-xp", 25L),
            cfg.getLong("rewards.mob-kill.base-wcoin", 12L),

            cfg.getBoolean("role-balance.tank.taunt-on-hit", true),
            cfg.getDouble("role-balance.mage.support-heal.self-ratio", 0.08D),
            cfg.getDouble("role-balance.mage.support-heal.ally-ratio", 0.04D),
            cfg.getDouble("role-balance.mage.support-heal.radius", 6.0D),
            cfg.getInt("role-balance.mage.support-heal.max-allies", 3),

            cfg.getBoolean("combat.hit-immunity.enabled", true),
            cfg.getLong("combat.hit-immunity.window-ms", 250L),

            cfg.getBoolean("combat.ip-scaling-enabled", false),
            cfg.getDouble("combat.ip-scaling-factor", 0.0025D),
            cfg.getInt("combat.ip-normalization-base", 500),
            cfg.getDouble("combat.ip-cap-multiplier", 1.5D)
        );
    }
}
