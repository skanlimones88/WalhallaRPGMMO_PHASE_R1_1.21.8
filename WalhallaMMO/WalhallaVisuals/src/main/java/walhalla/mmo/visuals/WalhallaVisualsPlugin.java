package walhalla.mmo.visuals;

import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.visuals.combat.CombatFeedbackListener;
import walhalla.mmo.visuals.combat.DamageNumberRenderer;
import walhalla.mmo.visuals.listeners.DailyProgressVisualListener;
import walhalla.mmo.visuals.listeners.MobKillVisualListener;
import walhalla.mmo.visuals.listeners.QuestProgressVisualListener;
import walhalla.mmo.visuals.service.VisualPulseService;
import walhalla.mmo.visuals.spells.SpellVfxListener;
import walhalla.mmo.visuals.spells.SpellVfxRegistry;

public class WalhallaVisualsPlugin extends JavaPlugin {

    private VisualPulseService pulseService;

    @Override
    public void onEnable() {
        if (getServer().getPluginManager().getPlugin("WalhallaCore") == null) {
            getLogger().severe("WalhallaCore not found! Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        saveDefaultConfig();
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

        getLogger().info("WalhallaVisuals enabled.");
    }

    @Override
    public void onDisable() {
        if (pulseService != null) {
            pulseService.stop();
            pulseService = null;
        }
        getLogger().info("WalhallaVisuals disabled.");
    }
}
