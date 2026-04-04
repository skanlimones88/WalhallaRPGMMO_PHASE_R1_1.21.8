package walhalla.mmo.combat.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.Vector3f;

/**
 * Spawns a temporary floating TextDisplay damage number above the hit location.
 * Visible only to the attacker.
 *
 * Colors:
 *   §e bold  ✦ N!  — critical hit
 *   §c       N     — heavy hit (≥15 dmg)
 *   §f       N     — normal hit
 */
public class FloatingDamageNumber {

    private static final int REMOVE_TICKS = 25;

    private final Plugin plugin;

    public FloatingDamageNumber(Plugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Spawn a floating number at {@code loc} (should be near the victim's torso).
     *
     * @param viewer   attacker who should see this number
     * @param loc      world location to spawn at
     * @param damage   raw final damage value
     * @param isCrit   true if this was a critical hit
     */
    public void spawn(Player viewer, Location loc, double damage, boolean isCrit) {
        if (loc.getWorld() == null || !viewer.isOnline()) return;

        Component label = buildLabel(damage, isCrit);

        // Small horizontal jitter so stacked hits don't perfectly overlap
        double jx = (Math.random() - 0.5) * 0.5;
        double jz = (Math.random() - 0.5) * 0.5;
        Location spawnLoc = loc.clone().add(jx, 0.2, jz);

        var raw = spawnLoc.getWorld().spawnEntity(spawnLoc, EntityType.TEXT_DISPLAY);
        if (!(raw instanceof TextDisplay td)) {
            raw.remove();
            return;
        }

        td.text(label);
        td.setBillboard(Display.Billboard.CENTER);
        td.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
        td.setShadowed(true);
        td.setSeeThrough(true);
        td.setVisibleByDefault(false);

        viewer.showEntity(plugin, td);

        td.setInterpolationDelay(0);
        td.setInterpolationDuration(20);
        Transformation base = td.getTransformation();
        float scale = scaleFor(damage, isCrit);
        float floatUp = isCrit ? 1.15f : damage >= 20 ? 1.0f : 0.85f;
        Vector3f floated = new Vector3f(base.getTranslation()).add(0f, floatUp, 0f);
        td.setTransformation(new Transformation(
            floated,
            base.getLeftRotation(),
            new Vector3f(scale, scale, scale),
            base.getRightRotation()
        ));

        plugin.getServer().getScheduler().runTaskLater(plugin, td::remove, REMOVE_TICKS);
    }

    private Component buildLabel(double damage, boolean isCrit) {
        String numStr = damage >= 10
            ? String.valueOf((int) Math.round(damage))
            : String.format("%.1f", damage);

        if (isCrit) {
            return Component.text("✦ " + numStr + "!")
                .color(NamedTextColor.YELLOW)
                .decorate(TextDecoration.BOLD);
        }
        if (damage >= 30) {
            return Component.text(numStr)
                .color(NamedTextColor.GOLD)
                .decorate(TextDecoration.BOLD);
        }
        if (damage >= 15) {
            return Component.text(numStr).color(NamedTextColor.RED);
        }
        if (damage >= 7) {
            return Component.text(numStr).color(NamedTextColor.GRAY);
        }
        return Component.text(numStr).color(NamedTextColor.WHITE);
    }

    private float scaleFor(double damage, boolean isCrit) {
        if (isCrit) return 1.35f;
        if (damage >= 30) return 1.25f;
        if (damage >= 20) return 1.15f;
        if (damage >= 10) return 1.0f;
        return 0.9f;
    }
}
