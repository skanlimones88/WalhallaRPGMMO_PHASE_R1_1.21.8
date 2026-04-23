package walhalla.mmo.visuals;

import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.visuals.combat.CombatFeedbackListener;
import walhalla.mmo.visuals.combat.DamageNumberRenderer;
import walhalla.mmo.visuals.hud.ActionBarCoordinator;
import walhalla.mmo.visuals.hud.KillFeedListener;
import walhalla.mmo.visuals.hud.StatusHudTask;
import walhalla.mmo.visuals.hud.WeaponTrailListener;
import walhalla.mmo.visuals.hud.XpGainTickerListener;
import walhalla.mmo.visuals.identity.ChatFormatListener;
import walhalla.mmo.visuals.identity.NameplateRenderer;
import walhalla.mmo.visuals.listeners.DailyProgressVisualListener;
import walhalla.mmo.visuals.listeners.MobKillVisualListener;
import walhalla.mmo.visuals.listeners.QuestProgressVisualListener;
import walhalla.mmo.visuals.progression.LevelUpCelebration;
import walhalla.mmo.visuals.progression.RankUpCeremony;
import walhalla.mmo.visuals.progression.ZoneEntryTitleCard;
import walhalla.mmo.visuals.service.VisualPulseService;
import walhalla.mmo.visuals.spells.SpellVfxListener;
import walhalla.mmo.visuals.spells.SpellVfxRegistry;

public class WalhallaVisualsPlugin extends JavaPlugin {

    private VisualPulseService pulseService;
    private NameplateRenderer nameplateRenderer;
    private StatusHudTask statusHudTask;
    private ActionBarCoordinator actionBar;

    @Override
    public void onEnable() {
        if (getServer().getPluginManager().getPlugin("WalhallaCore") == null) {
            getLogger().severe("WalhallaCore not found! Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        saveDefaultConfig();

        // === Action-bar coordinator (must start first — every visual subsystem funnels through it) ===
        actionBar = new ActionBarCoordinator(this);
        actionBar.start();

        pulseService = new VisualPulseService(this);
        pulseService.start();

        getServer().getPluginManager().registerEvents(new MobKillVisualListener(this, pulseService), this);
        getServer().getPluginManager().registerEvents(new QuestProgressVisualListener(this, pulseService), this);
        getServer().getPluginManager().registerEvents(new DailyProgressVisualListener(this, pulseService), this);

        // Combat feedback: floating damage numbers + crit flash + themed death burst.
        DamageNumberRenderer numberRenderer = new DamageNumberRenderer(this);
        getServer().getPluginManager().registerEvents(new CombatFeedbackListener(this, numberRenderer), this);

        // Spell VFX: cast + projectile trails + impact effects.
        SpellVfxRegistry spellVfx = new SpellVfxRegistry();
        getServer().getPluginManager().registerEvents(new SpellVfxListener(this, spellVfx), this);

        // Player identity: floating nameplates + chat formatter.
        nameplateRenderer = new NameplateRenderer(this);
        getServer().getPluginManager().registerEvents(nameplateRenderer, this);
        nameplateRenderer.start();
        getServer().getPluginManager().registerEvents(new ChatFormatListener(), this);

        // Progression celebrations: level-up FX + rank-up ceremony + zone title cards.
        RankUpCeremony rankUpCeremony = new RankUpCeremony(this);
        getServer().getPluginManager().registerEvents(new LevelUpCelebration(this, rankUpCeremony), this);
        if (getServer().getPluginManager().getPlugin("WalhallaZones") != null) {
            getServer().getPluginManager().registerEvents(new ZoneEntryTitleCard(), this);
        }

        // === HUD layer ===
        getServer().getPluginManager().registerEvents(new WeaponTrailListener(), this);
        getServer().getPluginManager().registerEvents(new KillFeedListener(this), this);
        getServer().getPluginManager().registerEvents(new XpGainTickerListener(this, actionBar), this);
        statusHudTask = new StatusHudTask(this, actionBar);
        statusHudTask.start();
        // === /HUD layer ===

        getLogger().info("WalhallaVisuals enabled.");
    }

    @Override
    public void onDisable() {
        if (actionBar != null) {
            actionBar.shutdown();
            actionBar = null;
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
}
