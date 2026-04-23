package walhalla.mmo.events.ambient;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.events.BranchXPGainEvent;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.managers.XPManager;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Listener + effect for "Aurora Borealis on branch level-up".
 *
 * <p>WalhallaCore does <b>not</b> expose a Bukkit-level rank-up event — the only
 * level-up signal is {@code XPManager.LevelUpEvent}, a plain POJO returned from
 * {@code XPManager.addBranchXP()}. To detect the rank change from another module
 * without touching WalhallaCore, we:
 * <ol>
 *   <li>At {@link EventPriority#LOWEST}, snapshot the player's branch level (before XP applied).</li>
 *   <li>At {@link EventPriority#MONITOR}, read the level on the <b>next tick</b>
 *       (once {@code BranchManager.grantXPChecked} has returned and XP has been applied).</li>
 * </ol>
 * If the level increased, we trigger the Aurora effect.
 */
public class AuroraListener implements Listener {

    private static final int AURORA_RADIUS            = 200;
    private static final int AURORA_DURATION_TICKS    = 20 * 20; // 20 s
    private static final int AURORA_PERIOD_TICKS      = 5;
    private static final int AURORA_MIN_Y             = 120;
    private static final int AURORA_MAX_Y             = 150;

    /** Particle-colour choices (violet / green / cyan mix). */
    private static final Color[] AURORA_COLORS = new Color[] {
        Color.fromRGB(170,  80, 220), // violet
        Color.fromRGB( 80, 230, 140), // green
        Color.fromRGB( 80, 210, 230)  // cyan
    };

    private final Plugin plugin;

    /** Per-player, per-branch level snapshot captured at LOWEST priority. */
    private final Map<UUID, Map<Branch, Integer>> levelSnapshot = new ConcurrentHashMap<>();

    public AuroraListener(Plugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onXpGainLowest(BranchXPGainEvent event) {
        Player player  = event.getPlayer();
        Branch branch  = event.getBranch();
        XPManager xp   = safeXP();
        PlayerProfile profile = safeProfile(player);
        if (xp == null || profile == null) return;

        int before = xp.getBranchLevel(profile, branch);
        levelSnapshot
            .computeIfAbsent(player.getUniqueId(), k -> new EnumMap<>(Branch.class))
            .put(branch, before);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onXpGainMonitor(BranchXPGainEvent event) {
        if (event.isCancelled() || event.getAmount() <= 0) return;

        UUID uuid     = event.getPlayer().getUniqueId();
        Branch branch = event.getBranch();

        // XP is applied AFTER this event returns (inside BranchManager.grantXPChecked).
        // Schedule a same-tick task so Bukkit state is consistent before we read it.
        Bukkit.getScheduler().runTask(plugin, () -> {
            Map<Branch, Integer> snapshot = levelSnapshot.get(uuid);
            if (snapshot == null) return;
            Integer beforeBoxed = snapshot.remove(branch);
            if (snapshot.isEmpty()) levelSnapshot.remove(uuid);
            if (beforeBoxed == null) return;

            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline()) return;

            XPManager xp = safeXP();
            PlayerProfile profile = safeProfile(player);
            if (xp == null || profile == null) return;

            int after = xp.getBranchLevel(profile, branch);
            if (after > beforeBoxed) {
                triggerAurora(player, branch, after);
            }
        });
    }

    // ── Effect ─────────────────────────────────────────────────────────────────

    private void triggerAurora(Player triggerer, Branch branch, int newLevel) {
        String rank = branch.getDisplayName() + " Nv." + newLevel;

        // Broadcast action bar to all online players
        Component actionBar = Component.text("§d" + triggerer.getName() + " §7asciende a §b" + rank);
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendActionBar(actionBar);
        }

        // Ambient sound to triggerer
        triggerer.playSound(triggerer.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 0.8f);

        // Particle loop for everyone in radius
        Location origin = triggerer.getLocation();
        new BukkitRunnable() {
            int ticks = 0;
            final java.util.Random rng = new java.util.Random();

            @Override
            public void run() {
                if (ticks >= AURORA_DURATION_TICKS) {
                    cancel();
                    return;
                }
                ticks += AURORA_PERIOD_TICKS;

                World world = origin.getWorld();
                if (world == null) {
                    cancel();
                    return;
                }

                for (Player nearby : world.getPlayers()) {
                    if (nearby.getLocation().distanceSquared(origin) > (double) AURORA_RADIUS * AURORA_RADIUS) continue;

                    Location base = nearby.getLocation();
                    for (int i = 0; i < 6; i++) {
                        double dx = (rng.nextDouble() - 0.5) * 30.0;
                        double dz = (rng.nextDouble() - 0.5) * 30.0;
                        double y  = AURORA_MIN_Y + rng.nextDouble() * (AURORA_MAX_Y - AURORA_MIN_Y);

                        Location skyPoint = new Location(world,
                            base.getX() + dx,
                            y,
                            base.getZ() + dz);

                        // Reverse portal wisps
                        world.spawnParticle(
                            Particle.REVERSE_PORTAL,
                            skyPoint,
                            8,
                            2.5, 2.0, 2.5,
                            0.01);

                        // Coloured dust — pick rotating colour from palette
                        Color c = AURORA_COLORS[(ticks / AURORA_PERIOD_TICKS + i) % AURORA_COLORS.length];
                        Particle.DustOptions dust = new Particle.DustOptions(c, 2.5f);
                        world.spawnParticle(
                            Particle.DUST,
                            skyPoint,
                            12,
                            3.0, 2.5, 3.0,
                            0.0,
                            dust);
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, AURORA_PERIOD_TICKS);
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private XPManager safeXP() {
        try { return WalhallaAPI.get().getXP(); }
        catch (IllegalStateException ex) { return null; }
    }

    private PlayerProfile safeProfile(Player player) {
        try { return WalhallaAPI.get().getPlayerData().get(player); }
        catch (IllegalStateException ex) { return null; }
    }
}
