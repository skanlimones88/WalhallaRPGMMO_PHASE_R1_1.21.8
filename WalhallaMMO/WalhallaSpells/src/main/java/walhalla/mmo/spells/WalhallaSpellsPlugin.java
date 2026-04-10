package walhalla.mmo.spells;

import org.bukkit.plugin.java.JavaPlugin;

public class WalhallaSpellsPlugin extends JavaPlugin {

    private static WalhallaSpellsPlugin instance;

    private SpellRegistry      spellRegistry;
    private ManaManager        manaManager;
    private PassiveAuraManager passiveAuraManager;
    private SpellCooldownManager cooldownManager;
    private SpellScrollItem    scrollItem;
    private GrimoireItem       grimoireItem;
    private SpellListener      spellListener;

    @Override
    public void onEnable() {
        instance = this;

        spellRegistry      = new SpellRegistry();
        manaManager        = new ManaManager(this);
        passiveAuraManager = new PassiveAuraManager();
        cooldownManager    = new SpellCooldownManager();
        scrollItem         = new SpellScrollItem(this);
        grimoireItem       = new GrimoireItem(this);
        spellListener      = new SpellListener(
            manaManager, spellRegistry, scrollItem, passiveAuraManager, cooldownManager, this);

        getServer().getPluginManager().registerEvents(spellListener, this);
        getServer().getPluginManager().registerEvents(
            new GrimoireListener(grimoireItem, spellRegistry, manaManager, spellListener, cooldownManager), this);

        var spellCmd = new SpellCommand(spellRegistry, manaManager, scrollItem, grimoireItem);
        getCommand("spell").setExecutor(spellCmd);
        getCommand("spell").setTabCompleter(spellCmd);

        // Register mana provider so WalhallaCore HUD can display mana BossBar
        walhalla.mmo.core.api.WalhallaAPI.get().registerManaProvider(manaManager);

        getLogger().info("WalhallaSpells enabled — " + spellRegistry.getAll().size() + " spells loaded.");
    }

    @Override
    public void onDisable() {
        getLogger().info("WalhallaSpells disabled.");
    }

    // ── Public API (for WalhallaMenu) ────────────────────────────────────────

    public static WalhallaSpellsPlugin getInstance() { return instance; }

    public SpellRegistry      getSpellRegistry()      { return spellRegistry; }
    public ManaManager        getManaManager()         { return manaManager; }
    public PassiveAuraManager getPassiveAuraManager()  { return passiveAuraManager; }
    public SpellScrollItem    getScrollItem()          { return scrollItem; }
    public GrimoireItem       getGrimoireItem()        { return grimoireItem; }

    /** Notify WalhallaSpells that a player chose a STAFF subrama. */
    public void notifyStaffSubrama(java.util.UUID uuid, String subrama) {
        if (spellListener != null) spellListener.onStaffSubramaChosen(uuid, subrama);
    }

    /**
     * Notify WalhallaSpells that a player's STAFF affinity tier changed.
     * Called by WalhallaCore/WalhallaSkills when weapon XP crosses a tier threshold.
     */
    public void notifyAffinityTierChanged(java.util.UUID uuid, int newTier) {
        if (manaManager != null) manaManager.updateMaxMana(uuid, newTier);
    }
}
