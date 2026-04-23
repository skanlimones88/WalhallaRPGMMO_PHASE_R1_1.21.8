package walhalla.mmo.weapons;

import org.bukkit.plugin.java.JavaPlugin;

public class WalhallaWeaponsPlugin extends JavaPlugin {

    private static WalhallaWeaponsPlugin instance;

    private WeaponRegistry  registry;
    private WeaponItem      weaponItem;
    private WeaponDropTable dropTable;
    private WeaponCmdMap    cmdMap;

    @Override
    public void onEnable() {
        instance  = this;
        registry  = new WeaponRegistry();
        cmdMap    = new WeaponCmdMap(this);
        weaponItem = new WeaponItem(this, cmdMap);
        dropTable  = new WeaponDropTable();

        getServer().getPluginManager()
            .registerEvents(new WeaponListener(registry, weaponItem, dropTable), this);

        var cmd = new WeaponCommand(registry, weaponItem);
        getCommand("weapon").setExecutor(cmd);
        getCommand("weapon").setTabCompleter(cmd);

        getLogger().info("WalhallaWeapons enabled — " + registry.getAll().size() + " weapons loaded.");
    }

    @Override
    public void onDisable() {
        getLogger().info("WalhallaWeapons disabled.");
    }

    public static WalhallaWeaponsPlugin getInstance() { return instance; }
    public WeaponRegistry  getRegistry()   { return registry; }
    public WeaponItem      getWeaponItem() { return weaponItem; }
    public WeaponDropTable getDropTable()  { return dropTable; }
    public WeaponCmdMap    getCmdMap()     { return cmdMap; }
}
