package walhalla.mmo.visuals.hud;

import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.events.WalhallaQuestObjectiveProgressEvent;
import walhalla.mmo.quests.QuestManager;
import walhalla.mmo.quests.QuestRegistry;
import walhalla.mmo.quests.WalhallaQuestsPlugin;
import walhalla.mmo.quests.db.QuestDatabase;
import walhalla.mmo.quests.model.QuestDefinition;
import walhalla.mmo.quests.model.QuestObjective;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Caches the "next incomplete objective" per active quest for each online
 * player so the sidebar renderer can inject a short quest-tracker block
 * without touching the quests DB every tick. The cache is rebuilt on
 * player join and on {@link WalhallaQuestObjectiveProgressEvent} (both
 * hot paths already run on the main thread; the DB read itself hops
 * async via {@link QuestManager#getActiveQuestsAsync}).
 *
 * <p>Only constructed when the WalhallaQuests plugin is present — the
 * class references {@code walhalla.mmo.quests.*} types at load time, so
 * the caller must gate instantiation on a plugin-presence check to keep
 * the rest of WalhallaVisuals from soft-loading quests classes.</p>
 */
public final class QuestTrackerProvider implements Listener {

    private final JavaPlugin plugin;
    private final QuestManager questManager;
    private final QuestRegistry registry;

    /** uuid -> rendered quest lines, already legacy-coloured and trimmed. */
    private final Map<UUID, List<String>> cache = new ConcurrentHashMap<>();

    private volatile int maxQuests = 2;

    public QuestTrackerProvider(JavaPlugin plugin, WalhallaQuestsPlugin wqp) {
        this.plugin = plugin;
        this.questManager = wqp.getQuestManager();
        this.registry = wqp.getRegistry();
    }

    public void setMaxQuests(int n) {
        this.maxQuests = Math.max(1, Math.min(4, n));
    }

    /** Returns a defensive snapshot of the lines (never null). */
    public List<String> linesFor(UUID uuid) {
        List<String> v = cache.get(uuid);
        if (v == null || v.isEmpty()) return Collections.emptyList();
        return new ArrayList<>(v);
    }

    public void clear(UUID uuid) {
        cache.remove(uuid);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Event hooks
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        plugin.getServer().getScheduler().runTaskLater(plugin,
                () -> refresh(event.getPlayer().getUniqueId()), 15L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        cache.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onProgress(WalhallaQuestObjectiveProgressEvent event) {
        refresh(event.getPlayerUuid());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Refresh
    // ─────────────────────────────────────────────────────────────────────────

    private void refresh(UUID uuid) {
        if (questManager == null || registry == null) return;
        questManager.getActiveQuestsAsync(uuid, rows -> {
            List<String> lines = buildLines(rows);
            // Hop back to the main thread to write to the cache — keeps the
            // sidebar reader/writer contract simple (writes from the main thread).
            if (Bukkit.isPrimaryThread()) {
                cache.put(uuid, lines);
            } else {
                plugin.getServer().getScheduler().runTask(plugin,
                        () -> cache.put(uuid, lines));
            }
        });
    }

    private List<String> buildLines(List<QuestDatabase.QuestRow> rows) {
        if (rows == null || rows.isEmpty()) return Collections.emptyList();
        List<String> out = new ArrayList<>(maxQuests * 2);
        int shown = 0;
        for (QuestDatabase.QuestRow row : rows) {
            if (shown >= maxQuests) break;
            QuestDefinition def = registry.get(row.questId()).orElse(null);
            if (def == null) continue;

            int[] progress = row.progress();
            for (int i = 0; i < def.objectives.size(); i++) {
                QuestObjective obj = def.objectives.get(i);
                int current = (progress != null && i < progress.length) ? progress[i] : 0;
                if (current >= obj.required()) continue; // skip already-done objective
                out.add("§6▸ §f" + shortName(def.displayName));
                out.add("  §7" + shortDesc(obj.description()) + " §f"
                        + Math.min(current, obj.required()) + "§8/§f" + obj.required());
                shown++;
                break;
            }
        }
        return out;
    }

    private static String shortName(String s) {
        if (s == null) return "Quest";
        s = s.replace("§r", "").trim();
        if (s.length() > 22) s = s.substring(0, 20) + "…";
        return s;
    }

    private static String shortDesc(String s) {
        if (s == null || s.isBlank()) return "objective";
        s = s.replace("§r", "").trim();
        if (s.length() > 24) s = s.substring(0, 22) + "…";
        return s.toLowerCase(Locale.ROOT);
    }
}
