package walhalla.mmo.quests;

import walhalla.mmo.quests.db.QuestDatabase;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.SQLException;

public class WalhallaQuestsPlugin extends JavaPlugin {

    private static WalhallaQuestsPlugin instance;

    private QuestDatabase  db;
    private QuestRegistry  registry;
    private QuestManager   questManager;

    @Override
    public void onEnable() {
        instance = this;
        getDataFolder().mkdirs();
        File dbFile = new File(getDataFolder(), "quests.db");
        try {
            db = new QuestDatabase(dbFile.getAbsolutePath(), getLogger());
        } catch (SQLException e) {
            getLogger().severe("Failed to open quests.db: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Save default quests.yml to plugin folder if not present
        if (!new File(getDataFolder(), "quests.yml").exists()) {
            saveResource("quests.yml", false);
        }
        File questsFile = new File(getDataFolder(), "quests.yml");
        registry     = new QuestRegistry(questsFile, getLogger());
        questManager = new QuestManager(db, registry, this);

        getServer().getPluginManager().registerEvents(new QuestListener(questManager), this);
        getServer().getPluginManager().registerEvents(new QuestMobKillListener(questManager), this);

        // Expire timed-out quests every 60 seconds (async)
        getServer().getScheduler().runTaskTimerAsynchronously(this,
            questManager::expireTimedOut,
            1200L,   // initial delay: 60s after enable
            1200L);  // repeat every 60s

        var cmd = new QuestCommand(registry, questManager);
        getCommand("quest").setExecutor(cmd);
        getCommand("quest").setTabCompleter(cmd);

        getLogger().info("WalhallaQuests enabled — " + registry.getAll().size() + " quests loaded.");
    }

    @Override
    public void onDisable() {
        if (db != null) db.close();
        getLogger().info("WalhallaQuests disabled.");
    }

    public static WalhallaQuestsPlugin getInstance() { return instance; }
    public QuestRegistry getRegistry()   { return registry; }
    public QuestManager  getQuestManager() { return questManager; }
}
