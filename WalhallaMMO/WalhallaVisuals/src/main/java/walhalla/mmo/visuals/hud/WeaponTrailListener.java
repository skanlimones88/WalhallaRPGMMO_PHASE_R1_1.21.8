package walhalla.mmo.visuals.hud;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Vector;
import walhalla.mmo.visuals.config.VisualsConfig;

/**
 * Spawns a short particle trail on every melee hit when the attacker swings a
 * Walhalla custom weapon (CustomModelData in the 1000..1024 range).
 *
 * <p>CMD bucket → particle mapping:
 * <ul>
 *   <li>1000..1009 (swords / axes) → {@link Particle#CRIT}</li>
 *   <li>1010..1014 (maces)         → {@link Particle#SWEEP_ATTACK}</li>
 *   <li>1015..1019 (bows / ranged) → {@link Particle#END_ROD}</li>
 *   <li>1020..1024 (staves)        → {@link Particle#ENCHANTED_HIT}</li>
 * </ul>
 *
 * <p>Non-intrusive: runs at MONITOR, ignores cancelled events, never touches damage.
 */
public final class WeaponTrailListener implements Listener {

    private static final int DEFAULT_TRAIL_POINTS = 6;
    /** Inclusive lower bound for any Walhalla weapon. */
    private static final int MIN_CMD = 1000;
    /** Inclusive upper bound for any Walhalla weapon. */
    private static final int MAX_CMD = 1024;

    private final VisualsConfig config;

    public WeaponTrailListener(VisualsConfig config) {
        this.config = config;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (config != null && !config.weaponTrailEnabled()) return;
        if (!(event.getDamager() instanceof Player attacker)) return;

        ItemStack mainHand = attacker.getInventory().getItemInMainHand();
        if (mainHand == null || mainHand.getType().isAir()) return;
        if (!mainHand.hasItemMeta()) return;

        ItemMeta meta = mainHand.getItemMeta();
        if (meta == null || !meta.hasCustomModelData()) return;

        int cmd = meta.getCustomModelData();
        if (cmd < MIN_CMD || cmd > MAX_CMD) return;

        Entity victim = event.getEntity();
        World world = victim.getWorld();
        if (world == null) return;

        Particle particle = particleFor(cmd);
        Location from = attacker.getEyeLocation();
        Location to = victim.getLocation().add(0.0, victim.getHeight() * 0.5, 0.0);

        double intensity = config != null ? config.weaponTrailIntensity() : 1.0D;
        if (intensity <= 0.0D) return;
        int points = (int) Math.max(1L, Math.round(DEFAULT_TRAIL_POINTS * intensity));
        spawnTrail(world, particle, from, to, points);
    }

    private Particle particleFor(int cmd) {
        if (cmd <= 1009) return Particle.CRIT;
        if (cmd <= 1014) return Particle.SWEEP_ATTACK;
        if (cmd <= 1019) return Particle.END_ROD;
        return Particle.ENCHANTED_HIT;
    }

    private void spawnTrail(World world, Particle particle, Location from, Location to, int trailPoints) {
        Vector fromV = from.toVector();
        Vector delta = to.toVector().subtract(fromV);

        for (int i = 1; i <= trailPoints; i++) {
            double t = (double) i / (double) (trailPoints + 1);
            Vector stepVec = fromV.clone().add(delta.clone().multiply(t));
            Location loc = new Location(world, stepVec.getX(), stepVec.getY(), stepVec.getZ());
            world.spawnParticle(particle, loc, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }
}
