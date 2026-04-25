package walhalla.mmo.weapons;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.bukkit.plugin.java.JavaPlugin;

public class WalhallaWeaponsPlugin extends JavaPlugin {

    private static WalhallaWeaponsPlugin instance;

    private WeaponRegistry  registry;
    private WeaponItem      weaponItem;
    private WeaponDropTable dropTable;
    private WeaponCmdMap    cmdMap;

    @Override
    @SuppressFBWarnings(value = "ST_WRITE_TO_STATIC_FROM_INSTANCE_METHOD",
        justification = "Bukkit plugins commonly keep their enabled plugin instance for module APIs.")
    public void onEnable() {
        instance  = this;
        registry  = new WeaponRegistry();
        cmdMap    = new WeaponCmdMap(this);
        weaponItem = new WeaponItem(this, cmdMap);
        dropTable  = new WeaponDropTable();

        getServer().getPluginManager()
            .registerEvents(new WeaponListener(registry, weaponItem, dropTable), this);
        getServer().getPluginManager()
            .registerEvents(new WeaponRefreshListener(weaponItem), this);

        var cmd = new WeaponCommand(registry, weaponItem);
        getCommand("weapon").setExecutor(cmd);
        getCommand("weapon").setTabCompleter(cmd);

        getLogger().info("WalhallaWeapons enabled — " + registry.getAll().size() + " weapons loaded.");
    }

    @Override
    public void onDisable() {
        getLogger().info("WalhallaWeapons disabled.");
    }

    @SuppressFBWarnings(value = "MS_EXPOSE_REP",
        justification = "The plugin singleton is the module access point used by sibling plugins.")
    public static WalhallaWeaponsPlugin getInstance() { return instance; }
    public WeaponRegistry  getRegistry()   { return registry; }
    @SuppressFBWarnings(value = "EI_EXPOSE_REP",
        justification = "WeaponItem is a shared service owned by this Bukkit plugin.")
    public WeaponItem      getWeaponItem() { return weaponItem; }
    @SuppressFBWarnings(value = "EI_EXPOSE_REP",
        justification = "Drop table access is intentionally exposed as a plugin service.")
    public WeaponDropTable getDropTable()  { return dropTable; }
    public WeaponCmdMap    getCmdMap()     { return cmdMap; }
}
