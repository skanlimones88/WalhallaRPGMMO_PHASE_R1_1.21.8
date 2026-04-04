package walhalla.mmo.combat;

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.combat.ComboTracker;
import walhalla.mmo.combat.api.DamageType;
import walhalla.mmo.combat.commands.CombatCommand;
import walhalla.mmo.combat.damage.DamageCalculator;
import walhalla.mmo.combat.damage.WeaponDamageProfile;
import walhalla.mmo.combat.listeners.DamageListener;
import walhalla.mmo.combat.service.CombatService;
import walhalla.mmo.combat.status.StatusEffectManager;
import walhalla.mmo.combat.util.FloatingDamageNumber;
import walhalla.mmo.combat.util.HitstopManager;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;

import java.util.EnumMap;
import java.util.Map;

public class WalhallaCombatPlugin extends JavaPlugin {

    private StatusEffectManager statusEffectManager;
    private CombatService combatService;
    private UntrackedWeaponPolicy untrackedWeaponPolicy;

    @Override
    public void onEnable() {
        // Verify Core is loaded
        if (getServer().getPluginManager().getPlugin("WalhallaCore") == null) {
            getLogger().severe("WalhallaCore not found! Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        saveDefaultConfig();
        untrackedWeaponPolicy = UntrackedWeaponPolicy.fromConfig(
            getConfig().getString("combat.untracked-weapon-policy.mode"),
            getLogger()
        );
        boolean notifyBlockedUntracked = getConfig()
            .getBoolean("combat.untracked-weapon-policy.notify-on-block", true);
        long baseMobKillXp = Math.max(0L, getConfig().getLong("combat.rewards.mob-kill.base-branch-xp", 25L));
        long baseMobKillWcoin = Math.max(0L, getConfig().getLong("combat.rewards.mob-kill.base-wcoin", 2L));
        boolean applyBranchXpMultipliers = getConfig()
            .getBoolean("combat.rewards.mob-kill.apply-branch-multiplier", false);
        Map<Branch, Double> branchXpMultipliers = readBranchXpMultipliers();

        // Keep damage-type classification aligned with Core weapon-path settings.
        DamageType.setTreatStickAsMagic(resolveStickAsStaffFromCoreConfig());

        getLogger().info("Untracked weapon policy: " + untrackedWeaponPolicy.name());

        // PDC key for weapon elements
        NamespacedKey elementsKey = new NamespacedKey(this, "walhalla_elements");

        // Services
        statusEffectManager = new StatusEffectManager(this);

        WeaponDamageProfile weaponProfile = new WeaponDamageProfile(elementsKey);
        DamageCalculator calculator = new DamageCalculator(
            WalhallaAPI.get().getWeaponPath(), statusEffectManager
        );

        // Combo tracker (also self-registers as listener)
        ComboTracker comboTracker = new ComboTracker(this);

        // Combat feel utilities
        FloatingDamageNumber floatingNumbers = new FloatingDamageNumber(this);
        HitstopManager       hitstop         = new HitstopManager(this);
        combatService = new CombatService(
            calculator, weaponProfile, floatingNumbers, hitstop,
            untrackedWeaponPolicy, notifyBlockedUntracked
        );
        statusEffectManager.setCombatService(combatService);
        statusEffectManager.startTicker();

        // Listeners
        getServer().getPluginManager().registerEvents(
            new DamageListener(calculator, weaponProfile, statusEffectManager,
                comboTracker, floatingNumbers, hitstop, combatService,
                untrackedWeaponPolicy, notifyBlockedUntracked,
                baseMobKillXp, baseMobKillWcoin,
                applyBranchXpMultipliers, branchXpMultipliers),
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

    private boolean resolveStickAsStaffFromCoreConfig() {
        Plugin corePlugin = getServer().getPluginManager().getPlugin("WalhallaCore");
        if (corePlugin instanceof JavaPlugin core) {
            return core.getConfig().getBoolean("combat.weapon-path.allow-vanilla-stick-as-staff", true);
        }
        return true;
    }

    private Map<Branch, Double> readBranchXpMultipliers() {
        Map<Branch, Double> map = new EnumMap<>(Branch.class);
        for (Branch branch : Branch.values()) {
            double multiplier = getConfig().getDouble("multiplier." + branch.name(), 1.0D);
            map.put(branch, Math.max(0.0D, multiplier));
        }
        return map;
    }
}
