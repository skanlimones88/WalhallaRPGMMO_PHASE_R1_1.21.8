package walhalla.mmo.combat.util;

import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/**
 * Hitstop: the #1 combat-feel trick used in Hypixel / MythicLib-based servers.
 *
 * On a hit that exceeds the threshold, the victim's velocity is zeroed for
 * HITSTOP_TICKS (~80 ms at 20 TPS). After the freeze, a fraction of the
 * original knockback is restored — this feels sharper than vanilla's
 * continuous-knockback sliding.
 *
 * Scale: small hits (< THRESHOLD) are untouched; only impactful blows freeze.
 */
public class HitstopManager {

    /** Minimum final damage required to trigger hitstop. */
    private static final double HITSTOP_THRESHOLD = 5.0;

    /** How many ticks to hold the entity frozen. 4 ticks ≈ 80 ms. */
    private static final int HITSTOP_TICKS = 4;

    /**
     * Fraction of original knockback restored after the freeze.
     * 0.25 = 25% of whatever momentum the entity had pre-hit.
     */
    private static final double KNOCKBACK_RESTORE_FRACTION = 0.25;

    private final Plugin plugin;

    public HitstopManager(Plugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Apply hitstop to {@code target} if {@code damage} exceeds the threshold.
     * Must be called from the main server thread.
     */
    public void apply(Entity target, double damage) {
        if (damage < HITSTOP_THRESHOLD) return;

        // Capture velocity BEFORE Bukkit applies knockback (called in HIGH priority,
        // so knockback will be added in NORMAL priority later).
        // We schedule a 0-tick delay so we freeze AFTER knockback is applied.
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!target.isValid()) return;
                Vector kb = target.getVelocity().clone();
                target.setVelocity(new Vector(0, 0, 0));

                new BukkitRunnable() {
                    @Override
                    public void run() {
                        if (target.isValid()) {
                            target.setVelocity(kb.multiply(KNOCKBACK_RESTORE_FRACTION));
                        }
                    }
                }.runTaskLater(plugin, HITSTOP_TICKS);
            }
        }.runTaskLater(plugin, 0L);
    }
}
