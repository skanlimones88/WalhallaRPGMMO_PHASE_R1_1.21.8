package walhalla.mmo.visuals.combat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Spawns short-lived TextDisplay damage numbers above mobs.
 *
 * v2 features:
 *  - Per-viewer visibility ({@link ViewerMode}): attacker-only / attacker+victim / all.
 *  - Damage-merge window: same attacker→victim hits within {@link #MERGE_WINDOW_MS}
 *    update an existing display instead of spawning a new one.
 *  - Crit gradient text per-character (gold → dark-red).
 *  - Extended {@link Flavor} palette covering physical + elemental + util types.
 *  - Orphan sweep: every display is tagged with {@value #PDC_KEY_NAME} and can be
 *    reaped by {@link #sweepOrphans(org.bukkit.Chunk)} on chunk load.
 *  - Global live cap: if more than {@link #MAX_LIVE_NUMBERS} displays are active
 *    new spawns are dropped (rate-limited log).
 *
 * Movement + fade are driven by the native Display interpolation system — a single
 * delayed task mutates the transformation so the client interpolates. No per-tick
 * BukkitRunnable. Crit lifetime is extended so the gradient is readable.
 */
public final class DamageNumberRenderer {

    // ── Tunables (public static — another agent wires these to visuals.yml) ─────
    /** Total visible duration for non-crit displays (ticks). */
    public static final int LIFETIME_TICKS = 30;
    /** Total visible duration for crit displays (ticks). */
    public static final int LIFETIME_TICKS_CRIT = 40;
    /** Ticks used for the translation + fade interpolation. */
    public static final int INTERP_TICKS = 28;
    /** Blocks travelled upward during the lifetime. */
    public static final float FLOAT_UP_BLOCKS = 1.5f;
    /** Horizontal jitter radius (blocks, ±). */
    public static final double JITTER_XZ = 0.3;
    /** Maximum simultaneously alive damage numbers before spawns are dropped. */
    public static final int MAX_LIVE_NUMBERS = 200;
    /** Damage-merge window in ms — same attacker→victim hits within this add. */
    public static final long MERGE_WINDOW_MS = 400L;
    /** Age at which an orphaned display is forcibly removed on chunk load (ms). */
    public static final long ORPHAN_MAX_AGE_MS = 30_000L;
    /** Default view range for the TextDisplay entity (scales ×64 to blocks). */
    public static final float VIEW_RANGE = 0.5f;
    /** PDC key root used to tag damage-number entities. */
    public static final String PDC_KEY_NAME = "damage_number";

    // ── Identity ────────────────────────────────────────────────────────────────
    private final Plugin plugin;
    private final NamespacedKey pdcKey;

    // ── Live tracking ───────────────────────────────────────────────────────────
    private final ConcurrentHashMap<AttackerVictimPair, ActiveNumber> active = new ConcurrentHashMap<>();
    private final AtomicInteger liveCount = new AtomicInteger(0);
    private volatile long lastCapLogMs = 0L;

    public DamageNumberRenderer(Plugin plugin) {
        this.plugin = plugin;
        this.pdcKey = new NamespacedKey("walhalla", PDC_KEY_NAME);
    }

    public NamespacedKey getPdcKey() {
        return pdcKey;
    }

    // ── Public types ────────────────────────────────────────────────────────────

    /** Who may see a damage number. */
    public enum ViewerMode {
        /** Visible to every player in view range. */
        ALL,
        /** Visible only to the attacker (default — MMO-style). */
        ATTACKER_ONLY,
        /** Visible to the attacker AND the victim (if the victim is a player). */
        ATTACKER_AND_VICTIM
    }

    /** Flavor of damage — drives colour + style of the number. */
    public enum Flavor {
        PHYSICAL  (0xE6E6E6, false),
        FIRE      (0xFF6A1A, false),
        ICE       (0x80D8FF, false),
        LIGHTNING (0xFFE34D, true),
        ARCANE    (0xB388FF, false),
        TRUE      (0xFFFFFF, true),
        HEAL      (0x4CE36E, true),
        POISON    (0x7BB03A, false),
        FALL      (0xBBBBBB, false),
        // Retained for compatibility with callers built against v1.
        CRIT      (0xFFC107, true),
        MAGIC     (0xB388FF, false),
        NORMAL    (0xE6E6E6, false);

        private final int hex;
        private final boolean bold;

        Flavor(int hex, boolean bold) {
            this.hex = hex;
            this.bold = bold;
        }

        public int hex() { return hex; }
        public boolean bold() { return bold; }
        public TextColor color() { return TextColor.color(hex); }
    }

    // ── Public API ──────────────────────────────────────────────────────────────

    /**
     * v1 compatibility shim — ALL viewers, no victim context.
     */
    public void spawn(World world, Location headLoc, double damage, Flavor flavor) {
        spawn(world, headLoc, damage, flavor, null, null, ViewerMode.ALL);
    }

    /**
     * Spawn (or merge into an existing) floating number at the given head location.
     * Must be invoked from the main thread.
     *
     * @param world     target world (nullable — no-op)
     * @param headLoc   location above the victim's head (nullable — no-op)
     * @param damage    damage amount (absolute; sign is ignored for merge math)
     * @param flavor    damage flavor; drives colour + bold + gradient
     * @param attacker  attacker player (used for viewer filtering + merge key); nullable
     * @param victim    damaged entity (used for viewer filtering + merge key); nullable
     * @param mode      viewer-visibility mode
     */
    public void spawn(World world, Location headLoc, double damage, Flavor flavor,
                      Player attacker, LivingEntity victim, ViewerMode mode) {
        if (world == null || headLoc == null || flavor == null) return;
        if (!plugin.getServer().isPrimaryThread()) return; // safety guard
        if (damage <= 0.0 && flavor != Flavor.HEAL) return;
        if (mode == null) mode = ViewerMode.ATTACKER_ONLY;

        // ── Merge path: if a display for this pair is still alive within the
        //               merge window, update text instead of spawning a fresh one.
        AttackerVictimPair key = pairKey(attacker, victim);
        long nowMs = System.currentTimeMillis();
        if (key != null) {
            ActiveNumber existing = active.get(key);
            if (existing != null && existing.display != null
                && existing.display.isValid() && !existing.display.isDead()
                && (nowMs - existing.spawnMs) <= MERGE_WINDOW_MS
                && existing.flavor == flavor) {
                existing.totalDamage += Math.max(0.0, damage);
                existing.hits++;
                existing.display.text(buildLabel(existing.totalDamage, existing.hits, flavor));
                // Slight scale bump + re-interpolate so the merge reads clearly.
                float bumpScale = scaleFor(existing.totalDamage, flavor);
                Transformation current = existing.display.getTransformation();
                existing.display.setInterpolationDelay(0);
                existing.display.setInterpolationDuration(4);
                existing.display.setTransformation(new Transformation(
                    current.getTranslation(),
                    current.getLeftRotation(),
                    new Vector3f(bumpScale, bumpScale, bumpScale),
                    current.getRightRotation()
                ));
                return;
            }
        }

        // ── Cap: drop new spawns past MAX_LIVE_NUMBERS, log at most 1x/min.
        if (liveCount.get() >= MAX_LIVE_NUMBERS) {
            if (nowMs - lastCapLogMs > 60_000L) {
                lastCapLogMs = nowMs;
                plugin.getLogger().warning("DamageNumberRenderer: live cap "
                    + MAX_LIVE_NUMBERS + " reached — dropping damage numbers.");
            }
            return;
        }

        double jx = (Math.random() - 0.5) * (JITTER_XZ * 2.0);
        double jz = (Math.random() - 0.5) * (JITTER_XZ * 2.0);
        Location spawnLoc = headLoc.clone().add(jx, 0.25, jz);

        Entity raw = world.spawnEntity(spawnLoc, EntityType.TEXT_DISPLAY);
        if (!(raw instanceof TextDisplay td)) {
            raw.remove();
            return;
        }

        // Configure display before anything sees it.
        boolean isCrit = (flavor == Flavor.CRIT);
        int lifetime = isCrit ? LIFETIME_TICKS_CRIT : LIFETIME_TICKS;

        td.setBillboard(Display.Billboard.CENTER);
        td.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
        td.setShadowed(true);
        td.setSeeThrough(true);
        td.setDefaultBackground(false);
        td.setViewRange(VIEW_RANGE);
        td.getPersistentDataContainer().set(pdcKey, PersistentDataType.LONG, nowMs);

        // Apply viewer filtering BEFORE first text so nothing leaks to bystanders.
        applyViewerMode(td, mode, attacker, victim);

        td.text(buildLabel(damage, 1, flavor));

        // Start transformation — scale by magnitude + flavor, small random tilt on start.
        float scale = scaleFor(damage, flavor);
        float tiltRad = (float) ((Math.random() - 0.5) * Math.toRadians(16));
        Transformation start = new Transformation(
            new Vector3f(0f, 0f, 0f),
            new Quaternionf(new AxisAngle4f(tiltRad, 0f, 0f, 1f)),
            new Vector3f(scale, scale, scale),
            new Quaternionf(new AxisAngle4f(0f, 0f, 1f, 0f))
        );
        td.setTransformation(start);

        final TextDisplay displayRef = td;
        final Flavor finalFlavor = flavor;
        final AttackerVictimPair finalKey = key;

        // Kick interpolation on the NEXT tick — client needs a baseline first.
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!displayRef.isValid() || displayRef.isDead()) return;
            displayRef.setInterpolationDelay(0);
            displayRef.setInterpolationDuration(INTERP_TICKS);

            float endX = (float) ((Math.random() - 0.5) * 0.4);
            float endZ = (float) ((Math.random() - 0.5) * 0.4);
            float endTilt = (float) ((Math.random() - 0.5) * Math.toRadians(10));

            Transformation end = new Transformation(
                new Vector3f(endX, FLOAT_UP_BLOCKS, endZ),
                new Quaternionf(new AxisAngle4f(endTilt, 0f, 0f, 1f)),
                new Vector3f(scale * 0.75f, scale * 0.75f, scale * 0.75f),
                start.getRightRotation()
            );
            displayRef.setTransformation(end);
            displayRef.setTextOpacity((byte) 0x10);
        }, 1L);

        // Expire + unregister.
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (displayRef.isValid() && !displayRef.isDead()) displayRef.remove();
            if (finalKey != null) active.remove(finalKey, registered(finalKey, displayRef));
            liveCount.decrementAndGet();
        }, lifetime);

        liveCount.incrementAndGet();

        if (key != null) {
            ActiveNumber entry = new ActiveNumber(td, flavor, damage, 1, nowMs);
            active.put(key, entry);
        }
    }

    // ── Orphan sweep ────────────────────────────────────────────────────────────

    /**
     * Remove stale damage-number displays in the given chunk. Invoke from
     * {@code ChunkLoadEvent} so servers restored mid-fight don't accumulate
     * orphans forever.
     */
    public void sweepOrphans(org.bukkit.Chunk chunk) {
        if (chunk == null) return;
        long nowMs = System.currentTimeMillis();
        for (Entity e : chunk.getEntities()) {
            if (!(e instanceof TextDisplay td)) continue;
            var pdc = td.getPersistentDataContainer();
            Long spawnedAt = pdc.get(pdcKey, PersistentDataType.LONG);
            if (spawnedAt == null) continue;
            if ((nowMs - spawnedAt) > ORPHAN_MAX_AGE_MS) {
                td.remove();
            }
        }
    }

    // ── Internals ───────────────────────────────────────────────────────────────

    private ActiveNumber registered(AttackerVictimPair key, TextDisplay display) {
        ActiveNumber current = active.get(key);
        if (current != null && current.display == display) return current;
        return null;
    }

    private AttackerVictimPair pairKey(Player attacker, LivingEntity victim) {
        if (attacker == null || victim == null) return null;
        return new AttackerVictimPair(attacker.getUniqueId(), victim.getUniqueId());
    }

    private void applyViewerMode(TextDisplay td, ViewerMode mode, Player attacker, LivingEntity victim) {
        if (mode == ViewerMode.ALL || attacker == null) return;
        td.setVisibleByDefault(false);
        // Default-hidden + explicit per-viewer show: everyone else who's tracking
        // this entity gets a hide packet automatically from Paper.
        if (attacker.isOnline()) {
            attacker.showEntity(plugin, td);
        }
        if (mode == ViewerMode.ATTACKER_AND_VICTIM
            && victim instanceof Player victimPlayer
            && victimPlayer.isOnline()
            && !victimPlayer.getUniqueId().equals(attacker.getUniqueId())) {
            victimPlayer.showEntity(plugin, td);
        }
    }

    // ── Label + colour ──────────────────────────────────────────────────────────

    private Component buildLabel(double damage, int hits, Flavor flavor) {
        String prefix = (flavor == Flavor.HEAL) ? "+" : "";
        String suffix = (flavor == Flavor.CRIT) ? "!" : "";

        String numStr = damage >= 10
            ? String.valueOf((int) Math.round(damage))
            : String.format(java.util.Locale.US, "%.1f", damage);

        String core = prefix + numStr + suffix;
        String tail = hits > 1 ? " (x" + hits + ")" : "";

        Component body;
        if (flavor == Flavor.CRIT) {
            body = gradientComponent("✦ " + core, 0xFFD700, 0x8B0000, true);
        } else {
            Component base = Component.text(core, flavor.color());
            if (flavor.bold()) base = base.decorate(TextDecoration.BOLD);
            body = base;
        }

        if (!tail.isEmpty()) {
            Component tailComp = Component.text(tail, flavor.color());
            if (flavor.bold() || flavor == Flavor.CRIT) {
                tailComp = tailComp.decorate(TextDecoration.BOLD);
            }
            body = body.append(tailComp);
        }
        return body;
    }

    /**
     * Build a per-character gradient between two 0xRRGGBB colours. Linear RGB
     * interpolation; cheap and readable in-game.
     */
    private Component gradientComponent(String text, int fromHex, int toHex, boolean bold) {
        if (text == null || text.isEmpty()) return Component.empty();
        int len = text.length();
        int fr = (fromHex >> 16) & 0xFF;
        int fg = (fromHex >> 8) & 0xFF;
        int fb = fromHex & 0xFF;
        int tr = (toHex >> 16) & 0xFF;
        int tg = (toHex >> 8) & 0xFF;
        int tb = toHex & 0xFF;

        Component out = Component.empty();
        for (int i = 0; i < len; i++) {
            float t = (len == 1) ? 0f : (float) i / (float) (len - 1);
            int r = Math.round(fr + (tr - fr) * t);
            int g = Math.round(fg + (tg - fg) * t);
            int b = Math.round(fb + (tb - fb) * t);
            TextColor c = TextColor.color(r, g, b);
            Component ch = Component.text(String.valueOf(text.charAt(i)), c);
            if (bold) ch = ch.decorate(TextDecoration.BOLD);
            out = out.append(ch);
        }
        return out;
    }

    private float scaleFor(double damage, Flavor flavor) {
        if (flavor == Flavor.CRIT) return 1.4f;
        if (flavor == Flavor.HEAL) return 1.1f;
        if (damage >= 30) return 1.25f;
        if (damage >= 20) return 1.15f;
        if (damage >= 10) return 1.0f;
        return 0.9f;
    }

    // ── Merge tracking types ────────────────────────────────────────────────────

    /** Identity pair for the (attacker, victim) merge key. */
    public static final class AttackerVictimPair {
        private final UUID attacker;
        private final UUID victim;

        public AttackerVictimPair(UUID attacker, UUID victim) {
            this.attacker = attacker;
            this.victim = victim;
        }

        public UUID attacker() { return attacker; }
        public UUID victim() { return victim; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof AttackerVictimPair other)) return false;
            return Objects.equals(attacker, other.attacker)
                && Objects.equals(victim, other.victim);
        }

        @Override
        public int hashCode() {
            return Objects.hash(attacker, victim);
        }
    }

    private static final class ActiveNumber {
        final TextDisplay display;
        final Flavor flavor;
        double totalDamage;
        int hits;
        final long spawnMs;

        ActiveNumber(TextDisplay display, Flavor flavor, double totalDamage, int hits, long spawnMs) {
            this.display = display;
            this.flavor = flavor;
            this.totalDamage = totalDamage;
            this.hits = hits;
            this.spawnMs = spawnMs;
        }
    }
}
