package walhalla.mmo.core.api;

import walhalla.mmo.core.CombatStatsProvider;
import walhalla.mmo.core.managers.BranchManager;
import walhalla.mmo.core.managers.EconomyManager;
import walhalla.mmo.core.managers.PlayerDataManager;
import walhalla.mmo.core.managers.WeaponPathManager;
import walhalla.mmo.core.managers.XPManager;
import walhalla.mmo.core.stats.AccumulativeStatManager;

/**
 * Global access point for WalhallaCore services.
 * Other modules should depend on this.
 */
public final class WalhallaAPI {

    private static WalhallaAPI instance;

    private final PlayerDataManager playerDataManager;
    private final BranchManager branchManager;
    private final WeaponPathManager weaponPathManager;
    private final EconomyManager economyManager;
    private final XPManager xpManager;

    /** Registered by WalhallaSpells on enable. Null if Spells not loaded. */
    private ManaProvider manaProvider;
    /** Registered by WalhallaSkills on enable. Null if Skills not loaded. */
    private CooldownProvider cooldownProvider;
    /** Registered by WalhallaMarket on enable. Null if Market not loaded. */
    private PendingPayoutProvider pendingPayoutProvider;
    /** Registered by ValhallaCorePlugin on enable. */
    private ActionBarCoordinator actionBarCoordinator;
    /** Registered by WalhallaSkills on enable. Null if Skills not loaded. */
    private SkillRegistrationApi skillRegistrationApi;
    /** Registered by WalhallaProfessions on enable. Null if Professions not loaded. */
    private ProfessionsAPI professionsAPI;
    /** Registered by WalhallaGuilds on enable. Null if Guilds not loaded. */
    private GuildsAPI guildsAPI;

    private final CombatStatsProvider combatStatsProvider = new CombatStatsProvider();
    private final AccumulativeStatManager statsManager = new AccumulativeStatManager();

    private WalhallaAPI(PlayerDataManager playerDataManager,
                        BranchManager branchManager,
                        WeaponPathManager weaponPathManager,
                        EconomyManager economyManager,
                        XPManager xpManager) {
        this.playerDataManager = playerDataManager;
        this.branchManager = branchManager;
        this.weaponPathManager = weaponPathManager;
        this.economyManager = economyManager;
        this.xpManager = xpManager;
    }

    public static void init(PlayerDataManager playerDataManager,
                     BranchManager branchManager,
                     WeaponPathManager weaponPathManager,
                     EconomyManager economyManager,
                     XPManager xpManager) {
        instance = new WalhallaAPI(playerDataManager, branchManager, weaponPathManager, economyManager, xpManager);
    }

    public static void shutdown() {
        instance = null;
    }

    public static WalhallaAPI get() {
        if (instance == null) throw new IllegalStateException("WalhallaAPI not initialized");
        return instance;
    }

    public PlayerDataManager getPlayerData() { return playerDataManager; }
    public BranchManager getBranch() { return branchManager; }
    public WeaponPathManager getWeaponPath() { return weaponPathManager; }
    public EconomyManager getEconomy() { return economyManager; }
    public XPManager getXP() { return xpManager; }

    public void registerManaProvider(ManaProvider provider) { this.manaProvider = provider; }
    public ManaProvider getManaProvider() { return manaProvider; }
    public void registerCooldownProvider(CooldownProvider provider) { this.cooldownProvider = provider; }
    public CooldownProvider getCooldownProvider() { return cooldownProvider; }
    public void registerPendingPayoutProvider(PendingPayoutProvider provider) {
        this.pendingPayoutProvider = provider;
    }
    public PendingPayoutProvider getPendingPayoutProvider() { return pendingPayoutProvider; }

    public CombatStatsProvider getCombatStats() { return combatStatsProvider; }

    /**
     * Returns the centralised {@link AccumulativeStatManager}. Never {@code null}
     * once {@link #init} has run. Read {@link walhalla.mmo.core.stats.Stat} values via
     * {@code WalhallaAPI.get().stats().get(Stat.ATTACK_DAMAGE, livingEntity)}.
     */
    public AccumulativeStatManager stats() { return statsManager; }

    public void registerActionBar(ActionBarCoordinator coordinator) { this.actionBarCoordinator = coordinator; }
    /** May be null if WalhallaCore is not fully initialised — always null-check. */
    public ActionBarCoordinator getActionBar() { return actionBarCoordinator; }

    public void registerSkillApi(SkillRegistrationApi api) { this.skillRegistrationApi = api; }
    /** May be null if WalhallaSkills is not loaded — always null-check. */
    public SkillRegistrationApi getSkillApi() { return skillRegistrationApi; }

    public void registerProfessions(ProfessionsAPI api) { this.professionsAPI = api; }
    /** May be null if WalhallaProfessions is not loaded — always null-check. */
    public ProfessionsAPI getProfessions() { return professionsAPI; }

    public void registerGuilds(GuildsAPI api) { this.guildsAPI = api; }
    /** May be null if WalhallaGuilds is not loaded — always null-check. */
    public GuildsAPI getGuilds() { return guildsAPI; }
}