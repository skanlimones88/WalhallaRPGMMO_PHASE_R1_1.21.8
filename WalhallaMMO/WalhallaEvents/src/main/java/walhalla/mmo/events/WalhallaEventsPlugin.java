package walhalla.mmo.events;

import walhalla.mmo.events.boss.WorldBossManager;
import walhalla.mmo.events.boss.WorldBossType;
import walhalla.mmo.events.commands.*;
import walhalla.mmo.events.daily.DailyObjectiveManager;
import walhalla.mmo.events.db.EventsDatabase;
import walhalla.mmo.events.gloria.GloriaManager;
import walhalla.mmo.events.listeners.*;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.Map;

public class WalhallaEventsPlugin extends JavaPlugin {

    private EventsDatabase db;
    private GloriaManager gloriaManager;
    private WorldBossManager bossManager;
    private DailyObjectiveManager dailyManager;
    private final Map<DayOfWeek, BukkitTask> bossAnnouncementTasks = new EnumMap<>(DayOfWeek.class);

    @Override
    public void onEnable() {
        getDataFolder().mkdirs();
        File dbFile = new File(getDataFolder(), "events.db");

        try {
            db = new EventsDatabase(dbFile.getAbsolutePath(), getLogger());
        } catch (SQLException e) {
            getLogger().severe("Failed to open events.db: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        gloriaManager  = new GloriaManager(db, this);
        dailyManager   = new DailyObjectiveManager(db, this);
        bossManager    = new WorldBossManager(gloriaManager, this);

        ZoneResolver zoneResolver = new ZoneResolver();

        // Listeners
        var pm = getServer().getPluginManager();
        pm.registerEvents(new GloriaListener(gloriaManager, dailyManager, zoneResolver), this);
        pm.registerEvents(new WorldBossListener(bossManager), this);
        pm.registerEvents(new DailyObjectiveListener(dailyManager), this);
        pm.registerEvents(new EliteMobObjectiveListener(), this);
        pm.registerEvents(new IntegrationDailyObjectiveListener(dailyManager), this);
        pm.registerEvents(new IntegrationGloriaListener(gloriaManager), this);
        pm.registerEvents(new DailyPreloadListener(dailyManager), this);

        // Commands
        getCommand("event").setExecutor(new EventCommand(bossManager));
        getCommand("event").setTabCompleter(new EventCommand(bossManager));
        getCommand("gloria").setExecutor(new GloriaCommand(gloriaManager));
        getCommand("gloria").setTabCompleter(new GloriaCommand(gloriaManager));
        getCommand("daily").setExecutor(new DailyCommand(dailyManager));
        getCommand("daily").setTabCompleter(new DailyCommand(dailyManager));

        // Weekly boss scheduler
        scheduleWeeklyBossAnnouncements();

        getLogger().info("WalhallaEvents enabled.");
    }

    @Override
    public void onDisable() {
        cancelBossAnnouncementTasks();
        if (db != null) db.close();
        getLogger().info("WalhallaEvents disabled.");
    }

    // ── Weekly boss scheduler ─────────────────────────────────────────────────
    // Announces 10 min before scheduled spawn; admin must confirm actual spawn.
    // In a live server this would schedule to exact Wednesday/Friday times.

    private void scheduleWeeklyBossAnnouncements() {
        scheduleNextBossAnnouncement(DayOfWeek.WEDNESDAY, WorldBossType.DANGEROUS, 20);
        scheduleNextBossAnnouncement(DayOfWeek.FRIDAY,    WorldBossType.BLACK,     20);
    }

    private void scheduleNextBossAnnouncement(DayOfWeek day, WorldBossType type, int spawnHour) {
        if (!isEnabled()) return;
        cancelBossAnnouncementTask(day);

        LocalDateTime now  = LocalDateTime.now();
        LocalDateTime next = now.with(java.time.temporal.TemporalAdjusters.nextOrSame(day))
            .withHour(spawnHour).withMinute(0).withSecond(0).withNano(0);
        if (!next.isAfter(now)) next = next.plusWeeks(1);

        // Announcement 10 min before spawn
        LocalDateTime announce = next.minusMinutes(10);
        if (!announce.isAfter(now)) {
            // If today's announcement window already passed, schedule for next week.
            next = next.plusWeeks(1);
            announce = next.minusMinutes(10);
        }
        long secondsUntilAnnounce = ChronoUnit.SECONDS.between(now, announce);
        if (secondsUntilAnnounce < 1) secondsUntilAnnounce = 1;

        long announceTicks = secondsUntilAnnounce * 20L;
        BukkitTask task = Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!isEnabled()) return;
            Bukkit.broadcastMessage("§c§l[World Boss] §e" + type.displayName
                + " §cwill emerge in §e10 minutes§c! Prepare yourself!");
            // Reschedule for next week after the boss window
            scheduleNextBossAnnouncement(day, type, spawnHour);
        }, announceTicks);
        bossAnnouncementTasks.put(day, task);
    }

    private void cancelBossAnnouncementTask(DayOfWeek day) {
        BukkitTask task = bossAnnouncementTasks.remove(day);
        if (task != null) {
            task.cancel();
        }
    }

    private void cancelBossAnnouncementTasks() {
        for (BukkitTask task : bossAnnouncementTasks.values()) {
            task.cancel();
        }
        bossAnnouncementTasks.clear();
    }

    // ── Public API ────────────────────────────────────────────────────────────

    public GloriaManager getGloriaManager()         { return gloriaManager; }
    public WorldBossManager getBossManager()         { return bossManager; }
    public DailyObjectiveManager getDailyManager()   { return dailyManager; }
}
