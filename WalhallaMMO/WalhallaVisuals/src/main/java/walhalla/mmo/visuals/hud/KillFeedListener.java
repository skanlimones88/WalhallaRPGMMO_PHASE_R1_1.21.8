package walhalla.mmo.visuals.hud;

import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.bosses.BossManager;
import walhalla.mmo.bosses.WalhallaBossesPlugin;
import walhalla.mmo.bosses.model.ActiveBoss;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;
import walhalla.mmo.visuals.config.VisualsConfig;

import java.util.Locale;

/**
 * Visual kill feed:
 * <ul>
 *   <li>Subtitle to the killer with XP / WCOIN / mob name.</li>
 *   <li>If the victim is a tracked named boss, broadcasts a server-wide kill
 *       line and plays an ender-dragon growl for everyone online.</li>
 * </ul>
 *
 * <p>Read-only — never mutates the event. Registered at MONITOR priority.
 */
public final class KillFeedListener implements Listener {

    private static final int TITLE_FADE_IN_TICKS = 5;
    private static final int TITLE_STAY_TICKS    = 40;
    private static final int TITLE_FADE_OUT_TICKS = 10;

    private static final float GROWL_VOLUME = 0.5f;
    private static final float GROWL_PITCH  = 1.0f;

    private final JavaPlugin plugin;
    private final VisualsConfig config;

    public KillFeedListener(JavaPlugin plugin, VisualsConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(WalhallaMobKillEvent event) {
        Player killer = event.getKiller();
        if (killer == null || !killer.isOnline()) return;

        String mobName = resolveMobName(event);
        long xp = event.getBranchXpReward();
        long coins = event.getWcoinReward();

        if (config == null || config.killFeedSubtitleEnabled()) {
            String subtitle = buildSubtitle(xp, coins, mobName);
            killer.sendTitle(
                    "",
                    subtitle,
                    TITLE_FADE_IN_TICKS,
                    TITLE_STAY_TICKS,
                    TITLE_FADE_OUT_TICKS);
        }

        if (config == null || config.killFeedBossBroadcastEnabled()) {
            BossMatch boss = matchBoss(event);
            if (boss != null) {
                broadcastBossKill(killer, boss.displayName());
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────────────────────

    private String buildSubtitle(long xp, long coins, String mobName) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        if (xp > 0) {
            sb.append("§a+").append(xp).append(" XP");
            first = false;
        }
        if (coins > 0) {
            if (!first) sb.append(" §7· ");
            sb.append("§6+").append(coins);
            first = false;
        }
        if (mobName != null && !mobName.isBlank()) {
            if (!first) sb.append(" §7· ");
            sb.append("§f").append(mobName);
        }
        return sb.toString();
    }

    private String resolveMobName(WalhallaMobKillEvent event) {
        LivingEntity victim = event.getVictim();
        if (victim != null) {
            String custom = victim.getCustomName();
            if (custom != null && !custom.isBlank()) {
                return stripColors(custom);
            }
        }
        if (event.getVictimType() != null) {
            return prettyType(event.getVictimType().name());
        }
        return "enemigo";
    }

    private String prettyType(String rawName) {
        String lower = rawName.toLowerCase(Locale.ROOT).replace('_', ' ');
        StringBuilder sb = new StringBuilder(lower.length());
        boolean upper = true;
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (c == ' ') {
                sb.append(c);
                upper = true;
            } else if (upper) {
                sb.append(Character.toUpperCase(c));
                upper = false;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private String stripColors(String in) {
        StringBuilder sb = new StringBuilder(in.length());
        for (int i = 0; i < in.length(); i++) {
            char c = in.charAt(i);
            if (c == '§' && i + 1 < in.length()) {
                i++; // skip code char too
                continue;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    /** Resolve boss match via WalhallaBosses if the plugin is loaded. */
    private BossMatch matchBoss(WalhallaMobKillEvent event) {
        LivingEntity victim = event.getVictim();
        if (victim == null) return null;

        Plugin bossesPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaBosses");
        if (!(bossesPlugin instanceof WalhallaBossesPlugin bp) || !bp.isEnabled()) {
            return null;
        }
        BossManager bm = bp.getBossManager();
        if (bm == null) return null;

        ActiveBoss boss = bm.getActiveBoss(victim.getUniqueId());
        if (boss == null || boss.definition == null) return null;

        String display = boss.definition.displayName;
        if (display == null || display.isBlank()) {
            display = boss.definition.id != null ? boss.definition.id : "Boss";
        }
        return new BossMatch(display);
    }

    private void broadcastBossKill(Player killer, String bossDisplay) {
        String line = "§c☠ §e" + killer.getName()
                + " §7derrotó a §4§l" + bossDisplay + "§7.";
        Bukkit.broadcastMessage(line);

        for (Player online : Bukkit.getOnlinePlayers()) {
            online.playSound(online.getLocation(),
                    Sound.ENTITY_ENDER_DRAGON_GROWL,
                    GROWL_VOLUME,
                    GROWL_PITCH);
        }
    }

    private record BossMatch(String displayName) {}
}
