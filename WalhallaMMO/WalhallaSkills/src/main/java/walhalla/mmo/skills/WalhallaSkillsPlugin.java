package walhalla.mmo.skills;

import dev.triumphteam.gui.TriumphGui;

import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.CooldownProvider;
import walhalla.mmo.core.api.SkillRegistrationApi;
import walhalla.mmo.core.api.WalhallaAPI;

import java.sql.SQLException;

public class WalhallaSkillsPlugin extends JavaPlugin {

    private SubramaManager subramaManager;
    private SkillEngine skillEngine;
    private SkillRegistry registry;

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

        registry                    = new SkillRegistry();
        CooldownManager cds         = new CooldownManager();
        SkillXPManager skillXPMgr   = new SkillXPManager();
        skillEngine                 = new SkillEngine(registry, cds, subramaManager, skillXPMgr, this);

        WalhallaAPI.get().registerSkillApi(new SkillRegistrationApi() {
            @Override
            public void register(String weaponKey, int slot, String id, String displayName,
                                 String description, int cooldownTicks, String subrama,
                                 java.util.function.BiConsumer<org.bukkit.entity.Player, walhalla.mmo.core.api.SkillContext> executor) {
                registry.registerExternal(weaponKey, slot, id, displayName, description, cooldownTicks, subrama, executor);
            }
        });

        WalhallaAPI.get().registerCooldownProvider(new CooldownProvider() {
            @Override
            public boolean isOnCooldown(java.util.UUID playerUuid, String skillId) {
                return cds.isOnCooldown(playerUuid, skillId);
            }

            @Override
            public long getRemainingCooldown(java.util.UUID playerUuid, String skillId) {
                return cds.remainingTicks(playerUuid, skillId) * 50L;
            }

            @Override
            public void setCooldown(java.util.UUID playerUuid, String skillId, long durationMs) {
                int ticks = durationMs <= 0L ? 0 : (int) Math.min(Integer.MAX_VALUE, (durationMs + 49L) / 50L);
                cds.setCooldown(playerUuid, skillId, ticks);
            }
        });

        SkillCommand cmd = new SkillCommand(skillEngine, this);
        getCommand("skills").setExecutor(cmd);
        getCommand("skills").setTabCompleter(cmd);

        getServer().getPluginManager().registerEvents(new SkillListener(skillEngine), this);

        getLogger().info("WalhallaSkills enabled — " + countSkills(registry) + " skills registered.");
    }

    @Override
    public void onDisable() {
        if (subramaManager != null) subramaManager.close();
        try {
            WalhallaAPI.get().registerCooldownProvider(null);
            WalhallaAPI.get().registerSkillApi(null);
        } catch (IllegalStateException ignored) {
            // Core already shut down.
        }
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
