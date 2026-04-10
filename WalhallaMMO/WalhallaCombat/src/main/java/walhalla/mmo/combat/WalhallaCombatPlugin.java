package walhalla.mmo.combat;

import org.bukkit.NamespacedKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.combat.ComboTracker;
import walhalla.mmo.combat.CombatDebugManager;
import walhalla.mmo.combat.tracking.MobContributionTracker;
import walhalla.mmo.combat.commands.CombatCommand;
import walhalla.mmo.combat.damage.DamageCalculator;
import walhalla.mmo.combat.damage.WeaponDamageProfile;
import walhalla.mmo.combat.listeners.DamageListener;
import walhalla.mmo.combat.service.CombatService;
import walhalla.mmo.combat.status.StatusEffectManager;
import walhalla.mmo.combat.util.FloatingDamageNumber;
import walhalla.mmo.combat.util.HitstopManager;
import walhalla.mmo.core.api.WalhallaAPI;

public class WalhallaCombatPlugin extends JavaPlugin {

    private StatusEffectManager statusEffectManager;
    private CombatService combatService;

    @Override
    public void onEnable() {
        // Verify Core is loaded
        if (getServer().getPluginManager().getPlugin("WalhallaCore") == null) {
            getLogger().severe("WalhallaCore not found! Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        saveDefaultConfig();

        // PDC key for weapon elements
        NamespacedKey elementsKey = new NamespacedKey(this, "walhalla_elements");

        // Services
        statusEffectManager = new StatusEffectManager(this);

        // Combo tracker (also self-registers as listener)
        ComboTracker comboTracker = new ComboTracker(this);
        WeaponDamageProfile weaponProfile = new WeaponDamageProfile(elementsKey);
        DamageCalculator calculator = new DamageCalculator(
            WalhallaAPI.get().getWeaponPath(), statusEffectManager, comboTracker, getConfig()
        );

        // Combat feel utilities
        FloatingDamageNumber floatingNumbers = new FloatingDamageNumber(this);
        HitstopManager       hitstop         = new HitstopManager(this);
        combatService = new CombatService(calculator, weaponProfile, floatingNumbers, hitstop);
        statusEffectManager.setCombatService(combatService);
        statusEffectManager.startTicker();

        // Contribution tracker: 30-second TTL so state doesn't leak for long fights
        MobContributionTracker contributionTracker = new MobContributionTracker(30_000L);
        DamageListenerConfig damageConfig = DamageListenerConfig.fromConfig(getConfig());
        CombatDebugManager debugManager = new CombatDebugManager();

        // Listeners
        getServer().getPluginManager().registerEvents(
            new DamageListener(calculator, weaponProfile, statusEffectManager,
                comboTracker, floatingNumbers, hitstop, combatService, contributionTracker,
                damageConfig, debugManager),
            this
        );
        // Clear debug state on player quit
        getServer().getPluginManager().registerEvents(new Listener() {
            @EventHandler
            public void onQuit(PlayerQuitEvent e) {
                debugManager.clear(e.getPlayer().getUniqueId());
            }
        }, this);

        // Commands
        CombatCommand combatCmd = new CombatCommand(weaponProfile, statusEffectManager, debugManager);
        getCommand("wcombat").setExecutor(combatCmd);
        getCommand("wcombat").setTabCompleter(combatCmd);

        getLogger().info("WalhallaCombat enabled.");
    }

    @Override
    public void onDisable() {
        if (statusEffectManager != null) statusEffectManager.stopTicker();
        getLogger().info("WalhallaCombat disabled.");
    }

    public StatusEffectManager getStatusEffectManager() { return statusEffectManager; }
    public CombatService getCombatService() { return combatService; }
}
