package walhalla.mmo.weaponmods;

import walhalla.mmo.weaponmods.db.ModDatabase;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.SQLException;

public class WalhallaWeaponModsPlugin extends JavaPlugin {

    private ModDatabase  db;
    private ModRegistry  registry;
    private ModManager   modManager;
    private ModItem      modItem;

    @Override
    public void onEnable() {
        getDataFolder().mkdirs();
        File dbFile = new File(getDataFolder(), "weaponmods.db");
        try {
            db = new ModDatabase(dbFile.getAbsolutePath(), getLogger());
        } catch (SQLException e) {
            getLogger().severe("Failed to open weaponmods.db: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        registry   = new ModRegistry();
        modItem    = new ModItem(this);
        modManager = new ModManager(db, registry, this);

        var pm = getServer().getPluginManager();
        pm.registerEvents(new ModApplicationListener(modManager, registry, modItem), this);
        pm.registerEvents(new ModEffectListener(modManager, this), this);

        var cmd = new ModCommand(registry, modManager, modItem);
        getCommand("weaponmod").setExecutor(cmd);
        getCommand("weaponmod").setTabCompleter(cmd);

        getLogger().info("WalhallaWeaponMods enabled — " + registry.getAll().size() + " mods loaded.");
    }

    @Override
    public void onDisable() {
        if (db != null) db.close();
        getLogger().info("WalhallaWeaponMods disabled.");
    }

    public ModRegistry getRegistry()   { return registry; }
    public ModManager  getModManager() { return modManager; }
    public ModItem     getModItem()    { return modItem; }
}
