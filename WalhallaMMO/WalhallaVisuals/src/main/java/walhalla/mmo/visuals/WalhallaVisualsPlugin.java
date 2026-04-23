package walhalla.mmo.visuals;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.visuals.combat.CombatFeedbackListener;
import walhalla.mmo.visuals.combat.ComboCounterListener;
import walhalla.mmo.visuals.combat.DamageDirectionListener;
import walhalla.mmo.visuals.combat.DamageNumberRenderer;
import walhalla.mmo.visuals.combat.HitMarkerListener;
import walhalla.mmo.visuals.combat.LootBeamListener;
import walhalla.mmo.visuals.combat.LowHpVignetteTask;
import walhalla.mmo.visuals.combat.MobHealthBarListener;
import walhalla.mmo.visuals.config.VisualsConfig;
import walhalla.mmo.visuals.config.VisualsReloadCommand;
import walhalla.mmo.visuals.hud.ActionBarCoordinator;
import walhalla.mmo.visuals.hud.KillFeedListener;
import walhalla.mmo.visuals.hud.PartyFrameTask;
import walhalla.mmo.visuals.hud.QuestTrackerProvider;
import walhalla.mmo.visuals.hud.SidebarHudTask;
import walhalla.mmo.visuals.hud.SidebarToggleCommand;
import walhalla.mmo.visuals.hud.StatusHudTask;
import walhalla.mmo.visuals.hud.WeaponTrailListener;
import walhalla.mmo.visuals.hud.XpGainTickerListener;
import walhalla.mmo.visuals.identity.ChatFormatListener;
import walhalla.mmo.visuals.identity.NameplateRenderer;
import walhalla.mmo.visuals.listeners.DailyProgressVisualListener;
import walhalla.mmo.visuals.listeners.MobKillVisualListener;
import walhalla.mmo.visuals.listeners.QuestProgressVisualListener;
import walhalla.mmo.visuals.progression.BossDeathCinematic;
import walhalla.mmo.visuals.progression.BossEnrageCinematic;
import walhalla.mmo.visuals.progression.BossIntroCinematic;
import walhalla.mmo.visuals.progression.BranchSelectionCeremony;
import walhalla.mmo.visuals.progression.FirstJoinWelcomeCinematic;
import walhalla.mmo.visuals.progression.GloriaAwardToast;
import walhalla.mmo.visuals.progression.LevelUpCelebration;
import walhalla.mmo.visuals.progression.RankUpCeremony;
import walhalla.mmo.visuals.progression.ZoneEntryTitleCard;
import walhalla.mmo.visuals.service.VisualPulseService;
import walhalla.mmo.visuals.spells.SpellCooldownTicker;
import walhalla.mmo.visuals.spells.SpellVfxListener;
import walhalla.mmo.visuals.spells.SpellVfxRegistry;

public class WalhallaVisualsPlugin extends JavaPlugin {

    private VisualPulseService pulseService;
    private NameplateRenderer nameplateRenderer;
    private StatusHudTask statusHudTask;
    private SidebarHudTask sidebarHudTask;
    private PartyFrameTask partyFrameTask;
    private SpellCooldownTicker spellCooldownTicker;
    private ActionBarCoordinator actionBar;
    private VisualsConfig visualsConfig;
    private LootBeamListener lootBeamListener;
    private LowHpVignetteTask lowHpVignetteTask;

    @Override
    public void onEnable() {
        if (getServer().getPluginManager().getPlugin("WalhallaCore") == null) {
            getLogger().severe("WalhallaCore not found! Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        saveDefaultConfig();

        // === Typed visuals.yml loader — constructed first so every listener can consume it. ===
        visualsConfig = new VisualsConfig(this);
        visualsConfig.saveDefaultAndLoad();

        // === Action-bar coordinator (must start first — every visual subsystem funnels through it) ===
        actionBar = new ActionBarCoordinator(this);
        actionBar.start();

        pulseService = new VisualPulseService(this);
        pulseService.start();

        getServer().getPluginManager().registerEvents(new MobKillVisualListener(this, pulseService), this);
        getServer().getPluginManager().registerEvents(new QuestProgressVisualListener(this, pulseService), this);
        getServer().getPluginManager().registerEvents(new DailyProgressVisualListener(this, pulseService), this);

        // Combat feedback: floating damage numbers + crit flash + themed death burst.
        // NOTE: DamageNumberRenderer + CombatFeedbackListener are being migrated to
        // read from VisualsConfig by the Damage agent in parallel; we wire the
        // existing two-arg constructors untouched so we don't stomp that work.
        DamageNumberRenderer numberRenderer = new DamageNumberRenderer(this);
        getServer().getPluginManager().registerEvents(
                new CombatFeedbackListener(this, numberRenderer, visualsConfig), this);
        getServer().getPluginManager().registerEvents(new HitMarkerListener(visualsConfig), this);
        getServer().getPluginManager().registerEvents(
                new MobHealthBarListener(this, visualsConfig), this);

        // Round 6 polish — loot beams, low-HP vignette, combo counter,
        // damage direction indicator. All stateless enough to wire here;
        // the two that need a repeating task keep their own references.
        lootBeamListener = new LootBeamListener(this, visualsConfig);
        getServer().getPluginManager().registerEvents(lootBeamListener, this);

        lowHpVignetteTask = new LowHpVignetteTask(this, visualsConfig);
        lowHpVignetteTask.start();

        getServer().getPluginManager().registerEvents(
                new ComboCounterListener(visualsConfig), this);
        getServer().getPluginManager().registerEvents(
                new DamageDirectionListener(visualsConfig), this);

        // Spell VFX: cast + projectile trails + impact effects.
        SpellVfxRegistry spellVfx = new SpellVfxRegistry();
        getServer().getPluginManager().registerEvents(new SpellVfxListener(this, spellVfx, visualsConfig), this);

        // Player identity: floating nameplates + chat formatter.
        nameplateRenderer = new NameplateRenderer(this, visualsConfig);
        getServer().getPluginManager().registerEvents(nameplateRenderer, this);
        nameplateRenderer.start();
        getServer().getPluginManager().registerEvents(new ChatFormatListener(visualsConfig), this);

        // Progression celebrations: level-up FX + rank-up ceremony + zone title cards.
        RankUpCeremony rankUpCeremony = new RankUpCeremony(this, visualsConfig);
        getServer().getPluginManager().registerEvents(
                new LevelUpCelebration(this, rankUpCeremony, visualsConfig), this);
        if (getServer().getPluginManager().getPlugin("WalhallaZones") != null) {
            getServer().getPluginManager().registerEvents(new ZoneEntryTitleCard(visualsConfig), this);
        }

        // === HUD layer ===
        getServer().getPluginManager().registerEvents(new WeaponTrailListener(visualsConfig), this);
        getServer().getPluginManager().registerEvents(new KillFeedListener(this, visualsConfig), this);
        getServer().getPluginManager().registerEvents(
                new XpGainTickerListener(this, actionBar, visualsConfig), this);
        getServer().getPluginManager().registerEvents(
                new GloriaAwardToast(actionBar, visualsConfig), this);
        getServer().getPluginManager().registerEvents(
                new BranchSelectionCeremony(this), this);
        getServer().getPluginManager().registerEvents(
                new FirstJoinWelcomeCinematic(this), this);
        statusHudTask = new StatusHudTask(this, actionBar, visualsConfig);
        statusHudTask.start();

        // Sidebar HUD — per-player right-side scoreboard, toggle with /walhallahud.
        sidebarHudTask = new SidebarHudTask(this, visualsConfig);
        getServer().getPluginManager().registerEvents(sidebarHudTask, this);

        // Quest tracker — only wired if WalhallaQuests is actually present,
        // so the quests-package classes never have to resolve on servers that
        // don't run the quests module.
        var questsPlugin = getServer().getPluginManager().getPlugin("WalhallaQuests");
        if (questsPlugin instanceof walhalla.mmo.quests.WalhallaQuestsPlugin wqp) {
            QuestTrackerProvider tracker = new QuestTrackerProvider(this, wqp);
            tracker.setMaxQuests(visualsConfig.sidebarQuestTrackerMax());
            getServer().getPluginManager().registerEvents(tracker, this);
            sidebarHudTask.setQuestTracker(tracker);
        }

        sidebarHudTask.start();

        // Party frame — stacked bossbars per party member. Only wired if
        // WalhallaParty is present so the party package never resolves on
        // servers that don't run it.
        var partyPlugin = getServer().getPluginManager().getPlugin("WalhallaParty");
        if (partyPlugin instanceof walhalla.mmo.party.WalhallaPartyPlugin wpp) {
            partyFrameTask = new PartyFrameTask(this, visualsConfig, wpp);
            getServer().getPluginManager().registerEvents(partyFrameTask, this);
            partyFrameTask.start();
        }

        PluginCommand hudCmd = getCommand("walhallahud");
        if (hudCmd != null) {
            hudCmd.setExecutor(new SidebarToggleCommand(sidebarHudTask));
        } else {
            getLogger().warning("/walhallahud command is missing from plugin.yml — sidebar toggle disabled.");
        }

        // Boss intro + death cinematics — listens for BossSpawnEvent + BossDeathEvent
        // from WalhallaBosses. Gated on the plugin so these classes never have to
        // resolve on servers without the bosses module.
        if (getServer().getPluginManager().getPlugin("WalhallaBosses") != null) {
            getServer().getPluginManager().registerEvents(
                    new BossIntroCinematic(this, visualsConfig), this);
            getServer().getPluginManager().registerEvents(
                    new BossDeathCinematic(this, visualsConfig), this);
            getServer().getPluginManager().registerEvents(
                    new BossEnrageCinematic(this, visualsConfig), this);
        }

        // Spell cooldown ticker — posts "✦ {Spell} ready" on the action bar
        // the instant a cooldown ends. Gated on WalhallaSpells so the spells
        // package never resolves on servers without it.
        var spellsPlugin = getServer().getPluginManager().getPlugin("WalhallaSpells");
        if (spellsPlugin instanceof walhalla.mmo.spells.WalhallaSpellsPlugin wsp) {
            spellCooldownTicker = new SpellCooldownTicker(
                    this, visualsConfig, actionBar,
                    wsp.getCooldownManager(), wsp.getSpellRegistry());
            getServer().getPluginManager().registerEvents(spellCooldownTicker, this);
            spellCooldownTicker.start();
        }
        // === /HUD layer ===

        // === /walhallavisuals reload ===
        VisualsReloadCommand reloadCmd = new VisualsReloadCommand(this, visualsConfig);
        PluginCommand cmd = getCommand("walhallavisuals");
        if (cmd != null) {
            cmd.setExecutor(reloadCmd);
            cmd.setTabCompleter(reloadCmd);
        } else {
            getLogger().warning("/walhallavisuals command is missing from plugin.yml — reload disabled.");
        }

        getLogger().info("WalhallaVisuals enabled.");
    }

    @Override
    public void onDisable() {
        if (lowHpVignetteTask != null) {
            lowHpVignetteTask.stop();
            lowHpVignetteTask = null;
        }
        if (lootBeamListener != null) {
            lootBeamListener.shutdown();
            lootBeamListener = null;
        }
        if (actionBar != null) {
            actionBar.shutdown();
            actionBar = null;
        }
        if (spellCooldownTicker != null) {
            spellCooldownTicker.stop();
            spellCooldownTicker = null;
        }
        if (partyFrameTask != null) {
            partyFrameTask.stop();
            partyFrameTask = null;
        }
        if (statusHudTask != null) {
            statusHudTask.stop();
            statusHudTask = null;
        }
        if (nameplateRenderer != null) {
            nameplateRenderer.stop();
            nameplateRenderer = null;
        }
        if (pulseService != null) {
            pulseService.stop();
            pulseService = null;
        }
        getLogger().info("WalhallaVisuals disabled.");
    }

    /**
     * The visuals-local action-bar coordinator. Other modules may retrieve this
     * via {@code ((WalhallaVisualsPlugin) Bukkit.getPluginManager().getPlugin("WalhallaVisuals")).getActionBar()}
     * to route their own action-bar output through the priority ladder.
     *
     * @return the coordinator, or {@code null} if the plugin failed to enable
     */
    public ActionBarCoordinator getActionBar() {
        return actionBar;
    }

    /**
     * The live {@link VisualsConfig} singleton. Other modules (or the Damage
     * agent's follow-up wire-up for DamageNumberRenderer / CombatFeedbackListener)
     * can pull every YAML-backed toggle through this accessor.
     *
     * @return the visuals config, or {@code null} if the plugin failed to enable
     */
    public VisualsConfig getVisualsConfig() {
        return visualsConfig;
    }
}
