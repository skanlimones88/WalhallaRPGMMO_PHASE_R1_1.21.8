package walhalla.mmo.core;

import org.bukkit.Bukkit;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Contextual per-player BossBar HUD:
 *
 *   ⚔  Affinity(YELLOW, SEGMENTED_10)   ← visible when holding a tracked weapon
 *
 * HP and MP are owned by the WalhallaVisuals sidebar so the boss-bar slot stays
 * available for contextual readouts and actual boss encounters.
 */
public class WalhallaHud implements Listener {

    // Affinity tier thresholds (must match WeaponPathManager)
    private static final int[] TIER_MIN = {0, 200, 750, 2000, 5000};

    private final Plugin plugin;
    private final Map<UUID, PlayerBars> bars = new ConcurrentHashMap<>();

    public WalhallaHud(Plugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);

        // Init bars for anyone already online (reload scenario)
        Bukkit.getOnlinePlayers().forEach(this::create);

        // 5-tick cadence — affinity readout doesn't need faster
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) update(p);
        }, 5L, 5L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        // Delay 5 ticks so PlayerProfile is loaded before first update
        plugin.getServer().getScheduler().runTaskLater(plugin,
            () -> create(event.getPlayer()), 5L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        remove(event.getPlayer());
    }

    /** Call on plugin disable to clean up all bars. */
    public void cleanup() {
        bars.values().forEach(PlayerBars::removeAll);
        bars.clear();
    }

    // ── Bar lifecycle ──────────────────────────────────────────────────────────

    private void create(Player p) {
        if (bars.containsKey(p.getUniqueId())) return;

        PlayerBars b = new PlayerBars();

        b.affinity = Bukkit.createBossBar("", BarColor.YELLOW, BarStyle.SEGMENTED_10);
        b.affinity.setVisible(false); // shown only when holding a weapon
        b.affinity.addPlayer(p);

        bars.put(p.getUniqueId(), b);
        update(p);
    }

    private void remove(Player p) {
        PlayerBars b = bars.remove(p.getUniqueId());
        if (b != null) b.removeAll();
    }

    // ── Update ─────────────────────────────────────────────────────────────────

    private void update(Player p) {
        PlayerBars b = bars.get(p.getUniqueId());
        if (b == null) return;

        updateAffinity(p, b);
    }

    private void updateAffinity(Player p, PlayerBars b) {
        var api    = WalhallaAPI.get();
        var weapon = p.getInventory().getItemInMainHand();
        String key = api.getWeaponPath().getWeaponKey(weapon);
        PlayerProfile profile = api.getPlayerData().get(p);

        if (key == null || profile == null) {
            b.affinity.setVisible(false);
            return;
        }

        int pts  = profile.getWeaponAffinity(key);
        int tier = api.getWeaponPath().getAffinityTier(profile, key);

        double pct;
        String label;
        if (tier >= TIER_MIN.length - 1) {
            pct   = 1.0;
            label = "§e⚔  §f" + key + " §6§lMAX TIER";
        } else {
            int lo   = TIER_MIN[tier];
            int hi   = TIER_MIN[tier + 1];
            pct      = clamp((double)(pts - lo) / (hi - lo));
            label    = "§e⚔  §f" + key + " §8T" + tier
                     + "  §8[§f" + pts + " §8/ §f" + hi + "§8]";
        }

        b.affinity.setProgress(pct);
        b.affinity.setTitle(label);
        b.affinity.setVisible(true);
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private static double clamp(double v) {
        return Math.max(0.001, Math.min(1.0, v));
    }

    // ── Per-player bar container ───────────────────────────────────────────────

    private static class PlayerBars {
        BossBar affinity;

        void removeAll() {
            if (affinity != null) affinity.removeAll();
        }
    }
}
