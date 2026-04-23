package walhalla.mmo.visuals.combat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Spawns short-lived TextDisplay damage numbers above mobs.
 *
 * Movement (float-up) and fade are driven by the native Display interpolation
 * system: we set the initial transformation synchronously, then schedule a
 * single delayed tick that mutates the transformation so the client
 * interpolates in between. No per-tick BukkitRunnable.
 *
 * Lifetime: {@link #LIFETIME_TICKS} ticks (~1s), auto-despawn after that.
 */
public final class DamageNumberRenderer {

    /** Total visible duration of the display entity (ticks). */
    private static final int LIFETIME_TICKS = 20;
    /** Ticks used for the interpolation of translation (float up) + color fade. */
    private static final int INTERP_TICKS = 16;
    /** Blocks travelled upward during the lifetime. */
    private static final float FLOAT_UP_BLOCKS = 1.5f;

    private final Plugin plugin;

    public DamageNumberRenderer(Plugin plugin) {
        this.plugin = plugin;
    }

    /** Flavor of damage — drives colour + style of the number. */
    public enum Flavor {
        NORMAL, CRIT, MAGIC, FIRE, HEAL
    }

    /**
     * Spawn a floating number at the mob's head location.
     * Must be invoked from the main thread.
     */
    public void spawn(World world, Location headLoc, double damage, Flavor flavor) {
        if (world == null || headLoc == null) return;
        if (!plugin.getServer().isPrimaryThread()) return; // safety guard

        // Small horizontal jitter so stacked hits don't overlap perfectly.
        double jx = (Math.random() - 0.5) * 0.4;
        double jz = (Math.random() - 0.5) * 0.4;
        Location spawnLoc = headLoc.clone().add(jx, 0.25, jz);

        var raw = world.spawnEntity(spawnLoc, EntityType.TEXT_DISPLAY);
        if (!(raw instanceof TextDisplay td)) {
            raw.remove();
            return;
        }

        td.text(buildLabel(damage, flavor));
        td.setBillboard(Display.Billboard.CENTER);
        td.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
        td.setShadowed(true);
        td.setSeeThrough(true);
        td.setDefaultBackground(false);
        td.setViewRange(0.5f);

        // Start transformation — scale driven by damage magnitude + flavor.
        float scale = scaleFor(damage, flavor);
        Transformation start = new Transformation(
            new Vector3f(0f, 0f, 0f),
            new Quaternionf(new AxisAngle4f(0f, 0f, 1f, 0f)),
            new Vector3f(scale, scale, scale),
            new Quaternionf(new AxisAngle4f(0f, 0f, 1f, 0f))
        );
        td.setTransformation(start);

        // Kick interpolation on the NEXT tick — the client needs the entity
        // established with a baseline transformation before it can interpolate
        // to a target one. Setting both in the same tick gets collapsed.
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!td.isValid() || td.isDead()) return;
            td.setInterpolationDelay(0);
            td.setInterpolationDuration(INTERP_TICKS);

            // Fade by animating text opacity (alpha channel is 0..255; 0 = invisible).
            // Also float upward via translation.
            Transformation end = new Transformation(
                new Vector3f(0f, FLOAT_UP_BLOCKS, 0f),
                start.getLeftRotation(),
                new Vector3f(scale * 0.75f, scale * 0.75f, scale * 0.75f),
                start.getRightRotation()
            );
            td.setTransformation(end);
            // Fade text to transparent using text-opacity channel.
            td.setTextOpacity((byte) 0x10); // nearly invisible near the end
        }, 1L);

        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (td.isValid() && !td.isDead()) td.remove();
        }, LIFETIME_TICKS);
    }

    // ── Label building ────────────────────────────────────────────────────────

    private Component buildLabel(double damage, Flavor flavor) {
        String numStr = damage >= 10
            ? String.valueOf((int) Math.round(damage))
            : String.format(java.util.Locale.US, "%.1f", damage);

        return switch (flavor) {
            case CRIT   -> Component.text("✦ " + numStr + "!", NamedTextColor.YELLOW)
                                    .decorate(TextDecoration.BOLD);
            case MAGIC  -> Component.text(numStr, NamedTextColor.AQUA);
            case FIRE   -> Component.text(numStr, NamedTextColor.RED)
                                    .decorate(TextDecoration.BOLD);
            case HEAL   -> Component.text("+" + numStr, NamedTextColor.GREEN)
                                    .decorate(TextDecoration.BOLD);
            case NORMAL -> Component.text(numStr, heavyHitColor(damage));
        };
    }

    private TextColor heavyHitColor(double damage) {
        if (damage >= 30) return NamedTextColor.GOLD;
        if (damage >= 15) return NamedTextColor.RED;
        return NamedTextColor.WHITE;
    }

    private float scaleFor(double damage, Flavor flavor) {
        if (flavor == Flavor.CRIT) return 1.35f;
        if (flavor == Flavor.HEAL) return 1.1f;
        if (damage >= 30) return 1.25f;
        if (damage >= 20) return 1.15f;
        if (damage >= 10) return 1.0f;
        return 0.9f;
    }
}
