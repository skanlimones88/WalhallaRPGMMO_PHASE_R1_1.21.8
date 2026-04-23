package walhalla.mmo.events;

import walhalla.mmo.events.ambient.AmbientEventsConfig;
import walhalla.mmo.events.ambient.AuroraListener;
import walhalla.mmo.events.ambient.MeteorShowerManager;
import walhalla.mmo.events.ambient.WanderingTraderManager;
import walhalla.mmo.events.boss.WorldBossManager;
import walhalla.mmo.events.boss.WorldBossType;
import walhalla.mmo.events.commands.*;
import walhalla.mmo.events.daily.DailyObjectiveManager;
import walhalla.mmo.events.db.EventsDatabase;
import walhalla.mmo.events.gloria.GloriaManager;
import walhalla.mmo.events.listeners.*;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

public class WalhallaEventsPlugin extends JavaPlugin {

    private EventsDatabase db;
    private GloriaManager gloriaManager;
    private WorldBossManager bossManager;
    private DailyObjectiveManager dailyManager;

    private MeteorShowerManager meteorShower;
    private WanderingTraderManager wanderingTrader;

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
        gloriaManager.startSeasonScheduler(); // #172 — 90-day season reset check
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

        // Commands (reuse single instances; tolerate missing plugin.yml declarations)
        registerCommand("event",  new EventCommand(bossManager));
        registerCommand("gloria", new GloriaCommand(gloriaManager));
        registerCommand("daily",  new DailyCommand(dailyManager));

        // Weekly boss scheduler
        scheduleWeeklyBossAnnouncements();

        // ── Ambient world events ──────────────────────────────────────────────
        AmbientEventsConfig ambientCfg = new AmbientEventsConfig(this);

        if (ambientCfg.isAuroraEnabled()) {
            pm.registerEvents(new AuroraListener(this), this);
        }

        if (ambientCfg.isMeteorEnabled()) {
            meteorShower = new MeteorShowerManager(this, ambientCfg);
            meteorShower.start();
        }

        if (ambientCfg.isTraderEnabled()) {
            wanderingTrader = new WanderingTraderManager(this, ambientCfg);
            pm.registerEvents(wanderingTrader, this);
            wanderingTrader.start();
        }

        getLogger().info("WalhallaEvents enabled.");
    }

    @Override
    public void onDisable() {
        if (meteorShower != null) meteorShower.stop();
        if (wanderingTrader != null) wanderingTrader.stop();
        if (db != null) db.close();
        getLogger().info("WalhallaEvents disabled.");
    }

    private <T extends org.bukkit.command.CommandExecutor & org.bukkit.command.TabCompleter>
    void registerCommand(String name, T handler) {
        org.bukkit.command.PluginCommand cmd = getCommand(name);
        if (cmd == null) {
            getLogger().warning("Command '" + name + "' is not declared in plugin.yml — skipping registration");
            return;
        }
        cmd.setExecutor(handler);
        cmd.setTabCompleter(handler);
    }

    // ── Weekly boss scheduler ─────────────────────────────────────────────────
    // Announces 10 min before scheduled spawn; admin must confirm actual spawn.
    // In a live server this would schedule to exact Wednesday/Friday times.

    private void scheduleWeeklyBossAnnouncements() {
        scheduleNextBossAnnouncement(DayOfWeek.WEDNESDAY, WorldBossType.DANGEROUS, 20);
        scheduleNextBossAnnouncement(DayOfWeek.FRIDAY,    WorldBossType.BLACK,     20);
    }

    private void scheduleNextBossAnnouncement(DayOfWeek day, WorldBossType type, int spawnHour) {
        LocalDateTime now  = LocalDateTime.now();
        LocalDateTime next = now.with(java.time.temporal.TemporalAdjusters.nextOrSame(day))
            .withHour(spawnHour).withMinute(0).withSecond(0).withNano(0);
        if (!next.isAfter(now)) next = next.plusWeeks(1);

        // Announcement 10 min before spawn
        LocalDateTime announce = next.minusMinutes(10);
        long secondsUntilAnnounce = ChronoUnit.SECONDS.between(now, announce);
        if (secondsUntilAnnounce < 0) secondsUntilAnnounce = 0;

        long announceTicks = secondsUntilAnnounce * 20L;
        Bukkit.getScheduler().runTaskLater(this, () -> {
            Bukkit.broadcastMessage("§c§l[World Boss] §e" + type.displayName
                + " §cwill emerge in §e10 minutes§c! Prepare yourself!");
            // Reschedule for next week after the boss window
            scheduleNextBossAnnouncement(day, type, spawnHour);
        }, announceTicks);
    }

    // ── Public API ────────────────────────────────────────────────────────────

    public GloriaManager getGloriaManager()         { return gloriaManager; }
    public WorldBossManager getBossManager()         { return bossManager; }
    public DailyObjectiveManager getDailyManager()   { return dailyManager; }
}
