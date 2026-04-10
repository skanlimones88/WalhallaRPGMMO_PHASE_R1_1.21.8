package walhalla.mmo.combat;

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.combat.ComboTracker;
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
        long baseMobKillXpReward = getConfig().getLong("rewards.mob-kill.base-branch-xp", 25L);
        long baseMobKillWcoinReward = getConfig().getLong("rewards.mob-kill.base-wcoin", 12L);
        boolean tankTauntEnabled = getConfig().getBoolean("role-balance.tank.taunt-on-hit", true);
        double mageSupportSelfRatio = getConfig().getDouble("role-balance.mage.support-heal.self-ratio", 0.08D);
        double mageSupportAllyRatio = getConfig().getDouble("role-balance.mage.support-heal.ally-ratio", 0.04D);
        double mageSupportRadius = getConfig().getDouble("role-balance.mage.support-heal.radius", 6.0D);
        int mageSupportMaxAllies = getConfig().getInt("role-balance.mage.support-heal.max-allies", 3);
        boolean hitImmunityEnabled = getConfig().getBoolean("combat.hit-immunity.enabled", true);
        long hitImmunityWindowMs = getConfig().getLong("combat.hit-immunity.window-ms", 250L);

        // Listeners
        getServer().getPluginManager().registerEvents(
            new DamageListener(calculator, weaponProfile, statusEffectManager,
                comboTracker, floatingNumbers, hitstop, combatService, contributionTracker,
                baseMobKillXpReward, baseMobKillWcoinReward,
                tankTauntEnabled, mageSupportSelfRatio, mageSupportAllyRatio, mageSupportRadius, mageSupportMaxAllies,
                hitImmunityEnabled, hitImmunityWindowMs),
            this
        );

        // Commands
        CombatCommand combatCmd = new CombatCommand(weaponProfile, statusEffectManager);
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
