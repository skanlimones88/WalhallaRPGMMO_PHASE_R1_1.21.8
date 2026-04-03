package walhalla.mmo.skills;

import dev.triumphteam.gui.TriumphGui;

import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;

public class WalhallaSkillsPlugin extends JavaPlugin {

    private SubramaManager subramaManager;
    private SkillEngine skillEngine;

    @Override
    public void onEnable() {
        TriumphGui.init(this);

        try {
            subramaManager = new SubramaManager(getDataFolder(), getLogger());
        } catch (SQLException e) {
            getLogger().severe("Failed to open skills.db: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        SkillRegistry registry      = new SkillRegistry();
        CooldownManager cds         = new CooldownManager();
        SkillXPManager skillXPMgr   = new SkillXPManager();
        skillEngine                 = new SkillEngine(registry, cds, subramaManager, skillXPMgr, this);

        SkillCommand cmd = new SkillCommand(skillEngine, this);
        getCommand("skills").setExecutor(cmd);
        getCommand("skills").setTabCompleter(cmd);

        getServer().getPluginManager().registerEvents(new SkillListener(skillEngine), this);

        getLogger().info("WalhallaSkills enabled — " + countSkills(registry) + " skills registered.");
    }

    @Override
    public void onDisable() {
        if (subramaManager != null) subramaManager.close();
        getLogger().info("WalhallaSkills disabled.");
    }

    public SkillEngine getSkillEngine() { return skillEngine; }

    private int countSkills(SkillRegistry r) {
        int n = 0;
        for (String wk : new String[]{"SWORD","AXE","HAMMER","BOW","STAFF"})
            n += r.getSkillsForWeapon(wk).size();
        return n;
    }
}
