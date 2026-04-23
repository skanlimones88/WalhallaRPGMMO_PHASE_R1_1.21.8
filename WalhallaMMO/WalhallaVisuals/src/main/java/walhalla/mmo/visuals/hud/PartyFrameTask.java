package walhalla.mmo.visuals.hud;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import walhalla.mmo.party.PartyManager;
import walhalla.mmo.party.WalhallaPartyPlugin;
import walhalla.mmo.party.model.Party;
import walhalla.mmo.visuals.config.VisualsConfig;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Party frame HUD — stacks one Adventure {@link BossBar} per party member
 * (other than the viewer themselves) at the top of the viewer's screen.
 * Updated every {@link VisualsConfig#partyFrameTickInterval()} ticks so HP
 * changes feel responsive but the task stays cheap even for 25-player raids.
 *
 * <p>Implementation notes:</p>
 * <ul>
 *   <li>Bars are keyed by {@code viewerUuid -> memberUuid}. When a member
 *       leaves the party (or the viewer leaves), the stale bar is detached.</li>
 *   <li>Bar title is "[Lv ?] Name — HP/MaxHP" so players can read their
 *       teammates' pool at a glance. (The level prefix is a no-op today and
 *       will be filled in once the branch-level lookup is wired.)</li>
 *   <li>Colour transitions: GREEN ≥ 60% → YELLOW ≥ 30% → RED &lt; 30%.
 *       Classic MMO cue, zero learning curve.</li>
 * </ul>
 *
 * <p>Only constructed when WalhallaParty is present — the caller must gate
 * instantiation so the party package never resolves on servers without it.</p>
 */
public final class PartyFrameTask implements Listener {

    private final JavaPlugin plugin;
    private final VisualsConfig config;
    private final PartyManager partyManager;

    /** viewerUuid -> (memberUuid -> active BossBar). */
    private final Map<UUID, Map<UUID, BossBar>> perViewer = new HashMap<>();

    private BukkitTask task;

    public PartyFrameTask(JavaPlugin plugin, VisualsConfig config, WalhallaPartyPlugin wpp) {
        this.plugin = plugin;
        this.config = config;
        this.partyManager = wpp.getPartyManager();
    }

    public void start() {
        if (task != null) return;
        if (config != null && !config.partyFrameEnabled()) return;
        long period = config != null ? config.partyFrameTickInterval() : 10L;
        if (period <= 0L) period = 10L;
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, period, period);
    }

    public void stop() {
        if (task != null) {
            try { task.cancel(); } catch (IllegalStateException ignored) {}
            task = null;
        }
        for (Map.Entry<UUID, Map<UUID, BossBar>> entry : perViewer.entrySet()) {
            Player viewer = Bukkit.getPlayer(entry.getKey());
            if (viewer == null) continue;
            for (BossBar bar : entry.getValue().values()) {
                viewer.hideBossBar(bar);
            }
        }
        perViewer.clear();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Listeners
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        // Clean bars this viewer owned.
        Map<UUID, BossBar> own = perViewer.remove(uuid);
        if (own != null) {
            for (BossBar bar : own.values()) {
                event.getPlayer().hideBossBar(bar);
            }
        }
        // Strip this player from every other viewer's frame.
        for (Map.Entry<UUID, Map<UUID, BossBar>> entry : perViewer.entrySet()) {
            BossBar bar = entry.getValue().remove(uuid);
            if (bar == null) continue;
            Player viewer = Bukkit.getPlayer(entry.getKey());
            if (viewer != null) viewer.hideBossBar(bar);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Tick
    // ─────────────────────────────────────────────────────────────────────────

    private void tick() {
        if (config != null && !config.partyFrameEnabled()) return;
        if (partyManager == null) return;

        for (Player viewer : Bukkit.getOnlinePlayers()) {
            Party party = partyManager.getParty(viewer.getUniqueId());
            Map<UUID, BossBar> mine = perViewer.computeIfAbsent(
                    viewer.getUniqueId(), k -> new HashMap<>());

            if (party == null || party.size() <= 1) {
                // No party (or solo) — drop any stale bars.
                if (!mine.isEmpty()) {
                    for (BossBar bar : mine.values()) viewer.hideBossBar(bar);
                    mine.clear();
                }
                continue;
            }

            boolean showSelf = config != null && config.partyFrameShowSelf();

            // Add/update a bar per member (other than the viewer unless showSelf).
            for (UUID memberUuid : party.getMembers()) {
                if (!showSelf && memberUuid.equals(viewer.getUniqueId())) continue;
                Player member = Bukkit.getPlayer(memberUuid);
                if (member == null) {
                    // Offline member — drop their bar if any.
                    BossBar stale = mine.remove(memberUuid);
                    if (stale != null) viewer.hideBossBar(stale);
                    continue;
                }
                double hp   = Math.max(0.0, member.getHealth());
                double max  = Math.max(1.0, member.getMaxHealth());
                float pct   = (float) Math.max(0.0, Math.min(1.0, hp / max));

                BossBar bar = mine.get(memberUuid);
                Component title = Component.text(member.getName() + "  ")
                        .append(Component.text(
                                (int) Math.ceil(hp) + "/" + (int) Math.ceil(max))
                                .color(NamedTextColor.GRAY));

                BossBar.Color color = pct >= 0.60f ? BossBar.Color.GREEN
                        : pct >= 0.30f ? BossBar.Color.YELLOW
                        : BossBar.Color.RED;

                if (bar == null) {
                    bar = BossBar.bossBar(title, pct, color, BossBar.Overlay.PROGRESS);
                    mine.put(memberUuid, bar);
                    viewer.showBossBar(bar);
                } else {
                    bar.name(title);
                    bar.progress(pct);
                    if (bar.color() != color) bar.color(color);
                }
            }

            // Drop bars for members who have since left the party.
            Iterator<Map.Entry<UUID, BossBar>> it = mine.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, BossBar> entry = it.next();
                if (!party.hasMember(entry.getKey())) {
                    viewer.hideBossBar(entry.getValue());
                    it.remove();
                }
            }
        }
    }
}
