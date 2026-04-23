package walhalla.mmo.visuals.config;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;

import walhalla.mmo.zones.api.ZoneType;

/**
 * Typed, hot-reloadable wrapper around {@code visuals.yml}.
 *
 * <p>Everything in this class follows the rule: <strong>missing keys fall back
 * to the hard-coded {@code DEFAULT_*} constants</strong>, so an untouched
 * config file (or a file that is out of date w.r.t. a newer plugin build)
 * produces exactly the same behaviour as the previous hand-coded values.</p>
 *
 * <p>Thread model: the YAML is loaded on {@link #reload()}, which is only ever
 * called from the main thread (plugin enable, command handler). All getters
 * read plain-old volatile primitives, so listeners on the main thread can call
 * them freely and asynchronous callers that happen to slip through will read
 * a consistent snapshot (each field is an AtomicReference / volatile).</p>
 */
public final class VisualsConfig {

    // ─────────────────────────────────────────────────────────────────────────
    // Hard-coded defaults — kept in sync with the pre-config behaviour of each
    // listener. Public so individual classes can reference the same values as
    // a literal fallback if they ever need to bypass the config.
    // ─────────────────────────────────────────────────────────────────────────

    // Nameplate
    public static final long    DEFAULT_NAMEPLATE_REFRESH_TICKS = 100L;

    // Chat
    public static final boolean DEFAULT_CHAT_ENABLED = true;

    // Level-up
    public static final boolean DEFAULT_LEVELUP_TITLE_ENABLED = true;
    public static final int     DEFAULT_LEVELUP_TITLE_FADE_IN_MS  = 200;
    public static final int     DEFAULT_LEVELUP_TITLE_STAY_MS     = 1_750;
    public static final int     DEFAULT_LEVELUP_TITLE_FADE_OUT_MS = 400;
    public static final boolean DEFAULT_LEVELUP_FIREWORK_ENABLED = true;
    public static final int     DEFAULT_LEVELUP_TOTEM_BURST_COUNT = 50;

    // Rank-up
    public static final boolean DEFAULT_RANKUP_FIREWORK_ENABLED = true;
    public static final int     DEFAULT_RANKUP_FIREWORK_COUNT   = 3;
    public static final double  DEFAULT_RANKUP_BROADCAST_RADIUS = -1.0D; // <0 = global
    public static final boolean DEFAULT_RANKUP_GROWL_ENABLED = true;
    public static final double  DEFAULT_RANKUP_GROWL_RADIUS  = 30.0D;

    // Zone title card
    public static final boolean DEFAULT_ZONE_TITLE_ENABLED = true;
    public static final long    DEFAULT_ZONE_DEBOUNCE_MS   = 10_000L;

    // Status HUD
    public static final boolean DEFAULT_STATUS_HUD_ENABLED = true;
    public static final long    DEFAULT_STATUS_HUD_TICK_INTERVAL = 10L;
    public static final char    DEFAULT_STATUS_HUD_BAR_FILLED = '▰'; // ▰
    public static final char    DEFAULT_STATUS_HUD_BAR_EMPTY  = '▱'; // ▱

    // Weapon trail
    public static final boolean DEFAULT_WEAPON_TRAIL_ENABLED = true;
    public static final double  DEFAULT_WEAPON_TRAIL_INTENSITY = 1.0D;

    // Kill feed
    public static final boolean DEFAULT_KILLFEED_SUBTITLE_ENABLED = true;
    public static final boolean DEFAULT_KILLFEED_BOSS_BROADCAST_ENABLED = true;

    // Spell VFX
    public static final boolean DEFAULT_SPELLVFX_ENABLED = true;
    public static final double  DEFAULT_SPELLVFX_DENSITY = 1.0D;

    // Combat feedback / damage numbers
    public static final boolean DEFAULT_DAMAGE_NUMBERS_ENABLED = true;
    public static final boolean DEFAULT_CRIT_FLASH_ENABLED = true;
    public static final boolean DEFAULT_DEATH_BURST_ENABLED = true;
    public static final int     DEFAULT_DAMAGE_TTL_NON_CRIT_TICKS = 20;
    public static final int     DEFAULT_DAMAGE_TTL_CRIT_TICKS     = 30;

    // XP gain ticker
    public static final boolean DEFAULT_XPTICKER_ENABLED = true;
    public static final long    DEFAULT_XPTICKER_DEBOUNCE_MS = 400L;
    public static final int     DEFAULT_XPTICKER_TTL_TICKS = 40;

    // Sidebar HUD
    public static final boolean DEFAULT_SIDEBAR_ENABLED = true;
    public static final long    DEFAULT_SIDEBAR_TICK_INTERVAL = 20L;
    public static final String  DEFAULT_SIDEBAR_TITLE = "§6§l≡ §f§lWALHALLA §6§l≡";
    public static final String  DEFAULT_SIDEBAR_FOOTER = "§7§owalhalla mmo";
    public static final boolean DEFAULT_SIDEBAR_QUEST_TRACKER_ENABLED = true;
    public static final int     DEFAULT_SIDEBAR_QUEST_TRACKER_MAX = 2;

    // Boss intro cinematic
    public static final boolean DEFAULT_BOSS_INTRO_ENABLED = true;
    public static final double  DEFAULT_BOSS_INTRO_RADIUS = 48.0D;
    public static final int     DEFAULT_BOSS_INTRO_DURATION_TICKS = 80;

    // Boss death cinematic — layered-explosion payoff when a named boss dies.
    public static final boolean DEFAULT_BOSS_DEATH_ENABLED = true;
    public static final double  DEFAULT_BOSS_DEATH_RADIUS = 64.0D;
    public static final int     DEFAULT_BOSS_DEATH_FIREWORK_COUNT = 5;

    // Boss enrage cinematic — red shockwave + growl when a boss flips enraged.
    public static final boolean DEFAULT_BOSS_ENRAGE_ENABLED = true;
    public static final double  DEFAULT_BOSS_ENRAGE_RADIUS = 40.0D;

    // Hit marker (attacker-only audio + particle on confirmed hit)
    public static final boolean DEFAULT_HIT_MARKER_ENABLED = true;
    public static final double  DEFAULT_HIT_MARKER_VOLUME  = 0.6D;
    public static final double  DEFAULT_HIT_MARKER_PITCH   = 1.8D;
    public static final boolean DEFAULT_HIT_MARKER_PARTICLE_ENABLED = true;

    // Party frame HUD (stacked BossBars per party member)
    public static final boolean DEFAULT_PARTY_FRAME_ENABLED = true;
    public static final long    DEFAULT_PARTY_FRAME_TICK_INTERVAL = 10L;
    public static final boolean DEFAULT_PARTY_FRAME_SHOW_SELF = false;

    // Spell cooldown ticker — "✦ {Spell} ready" action-bar when a cooldown ends
    public static final boolean DEFAULT_SPELL_COOLDOWN_TICKER_ENABLED = true;
    public static final long    DEFAULT_SPELL_COOLDOWN_TICKER_INTERVAL = 10L;

    // Mob health bar overlay — floating ▰▱ bar in customName on hit
    public static final boolean DEFAULT_MOB_HEALTH_BAR_ENABLED = true;
    public static final long    DEFAULT_MOB_HEALTH_BAR_DURATION_TICKS = 80L; // 4 s
    public static final int     DEFAULT_MOB_HEALTH_BAR_LENGTH = 10;
    public static final char    DEFAULT_MOB_HEALTH_BAR_FILLED = '▰';
    public static final char    DEFAULT_MOB_HEALTH_BAR_EMPTY  = '▱';

    // Crit impact kick — extra feedback on critical hits (particles + lift + sound)
    public static final boolean DEFAULT_CRIT_IMPACT_SHOCKWAVE = true;
    public static final boolean DEFAULT_CRIT_IMPACT_LIFT      = true;
    public static final double  DEFAULT_CRIT_IMPACT_LIFT_Y    = 0.18D;

    // Loot beam — vertical particle pillar over dropped rare items so they pop
    // out of grass and are visible from a distance. Purely cosmetic.
    public static final boolean DEFAULT_LOOT_BEAM_ENABLED       = true;
    public static final long    DEFAULT_LOOT_BEAM_INTERVAL_TICKS = 6L;
    public static final double  DEFAULT_LOOT_BEAM_HEIGHT        = 3.5D; // blocks
    public static final int     DEFAULT_LOOT_BEAM_PARTICLES_PER_METER = 6;

    // Low-HP vignette — pulsing red dust ring at the player's eyeline when
    // health drops under the threshold. Only visible to the player themself.
    public static final boolean DEFAULT_LOW_HP_VIGNETTE_ENABLED  = true;
    public static final double  DEFAULT_LOW_HP_VIGNETTE_THRESHOLD = 0.30D;
    public static final long    DEFAULT_LOW_HP_VIGNETTE_INTERVAL_TICKS = 8L;

    // Combo counter — "x3 COMBO!" title pop after N consecutive hits inside a
    // rolling window. Resets when the window elapses without a new hit.
    public static final boolean DEFAULT_COMBO_COUNTER_ENABLED = true;
    public static final long    DEFAULT_COMBO_COUNTER_WINDOW_MS = 2000L;
    public static final int     DEFAULT_COMBO_COUNTER_MIN_HITS = 3;

    // Damage direction arrow — short red dust streak originating at the victim
    // and pointing toward the attacker, so the player feels "where it came from".
    public static final boolean DEFAULT_DAMAGE_DIRECTION_ENABLED = true;
    public static final int     DEFAULT_DAMAGE_DIRECTION_PARTICLES = 6;

    // ─────────────────────────────────────────────────────────────────────────
    // State
    // ─────────────────────────────────────────────────────────────────────────

    private final JavaPlugin plugin;
    private final File file;

    // Flat typed fields — volatile so a reload from the command handler is
    // visible to listeners that may dispatch events from other threads.
    private volatile long    nameplateRefreshTicks = DEFAULT_NAMEPLATE_REFRESH_TICKS;

    private volatile boolean chatEnabled = DEFAULT_CHAT_ENABLED;

    private volatile boolean levelUpTitleEnabled = DEFAULT_LEVELUP_TITLE_ENABLED;
    private volatile int     levelUpTitleFadeInMs  = DEFAULT_LEVELUP_TITLE_FADE_IN_MS;
    private volatile int     levelUpTitleStayMs    = DEFAULT_LEVELUP_TITLE_STAY_MS;
    private volatile int     levelUpTitleFadeOutMs = DEFAULT_LEVELUP_TITLE_FADE_OUT_MS;
    private volatile boolean levelUpFireworkEnabled = DEFAULT_LEVELUP_FIREWORK_ENABLED;
    private volatile int     levelUpTotemBurstCount = DEFAULT_LEVELUP_TOTEM_BURST_COUNT;

    private volatile boolean rankUpFireworkEnabled = DEFAULT_RANKUP_FIREWORK_ENABLED;
    private volatile int     rankUpFireworkCount   = DEFAULT_RANKUP_FIREWORK_COUNT;
    private volatile double  rankUpBroadcastRadius = DEFAULT_RANKUP_BROADCAST_RADIUS;
    private volatile boolean rankUpGrowlEnabled = DEFAULT_RANKUP_GROWL_ENABLED;
    private volatile double  rankUpGrowlRadius  = DEFAULT_RANKUP_GROWL_RADIUS;

    private volatile boolean zoneTitleEnabled = DEFAULT_ZONE_TITLE_ENABLED;
    private volatile long    zoneDebounceMs   = DEFAULT_ZONE_DEBOUNCE_MS;
    private volatile Map<ZoneType, Boolean> zoneTypeEnabled =
            Collections.unmodifiableMap(defaultZoneTypeMap());

    private volatile boolean statusHudEnabled = DEFAULT_STATUS_HUD_ENABLED;
    private volatile long    statusHudTickInterval = DEFAULT_STATUS_HUD_TICK_INTERVAL;
    private volatile char    statusHudBarFilled = DEFAULT_STATUS_HUD_BAR_FILLED;
    private volatile char    statusHudBarEmpty  = DEFAULT_STATUS_HUD_BAR_EMPTY;

    private volatile boolean weaponTrailEnabled = DEFAULT_WEAPON_TRAIL_ENABLED;
    private volatile double  weaponTrailIntensity = DEFAULT_WEAPON_TRAIL_INTENSITY;

    private volatile boolean killFeedSubtitleEnabled = DEFAULT_KILLFEED_SUBTITLE_ENABLED;
    private volatile boolean killFeedBossBroadcastEnabled = DEFAULT_KILLFEED_BOSS_BROADCAST_ENABLED;

    private volatile boolean spellVfxEnabled = DEFAULT_SPELLVFX_ENABLED;
    private volatile double  spellVfxDensity = DEFAULT_SPELLVFX_DENSITY;

    private volatile boolean damageNumbersEnabled = DEFAULT_DAMAGE_NUMBERS_ENABLED;
    private volatile boolean critFlashEnabled = DEFAULT_CRIT_FLASH_ENABLED;
    private volatile boolean deathBurstEnabled = DEFAULT_DEATH_BURST_ENABLED;
    private volatile int     damageTtlNonCritTicks = DEFAULT_DAMAGE_TTL_NON_CRIT_TICKS;
    private volatile int     damageTtlCritTicks    = DEFAULT_DAMAGE_TTL_CRIT_TICKS;

    private volatile boolean xpTickerEnabled = DEFAULT_XPTICKER_ENABLED;
    private volatile long    xpTickerDebounceMs = DEFAULT_XPTICKER_DEBOUNCE_MS;
    private volatile int     xpTickerTtlTicks = DEFAULT_XPTICKER_TTL_TICKS;

    private volatile boolean sidebarEnabled = DEFAULT_SIDEBAR_ENABLED;
    private volatile long    sidebarTickInterval = DEFAULT_SIDEBAR_TICK_INTERVAL;
    private volatile String  sidebarTitle = DEFAULT_SIDEBAR_TITLE;
    private volatile String  sidebarFooter = DEFAULT_SIDEBAR_FOOTER;
    private volatile boolean sidebarQuestTrackerEnabled = DEFAULT_SIDEBAR_QUEST_TRACKER_ENABLED;
    private volatile int     sidebarQuestTrackerMax = DEFAULT_SIDEBAR_QUEST_TRACKER_MAX;

    private volatile boolean bossIntroEnabled = DEFAULT_BOSS_INTRO_ENABLED;
    private volatile double  bossIntroRadius  = DEFAULT_BOSS_INTRO_RADIUS;
    private volatile int     bossIntroDurationTicks = DEFAULT_BOSS_INTRO_DURATION_TICKS;

    private volatile boolean bossDeathEnabled = DEFAULT_BOSS_DEATH_ENABLED;
    private volatile double  bossDeathRadius  = DEFAULT_BOSS_DEATH_RADIUS;
    private volatile int     bossDeathFireworkCount = DEFAULT_BOSS_DEATH_FIREWORK_COUNT;

    private volatile boolean bossEnrageEnabled = DEFAULT_BOSS_ENRAGE_ENABLED;
    private volatile double  bossEnrageRadius  = DEFAULT_BOSS_ENRAGE_RADIUS;

    private volatile boolean hitMarkerEnabled = DEFAULT_HIT_MARKER_ENABLED;
    private volatile double  hitMarkerVolume  = DEFAULT_HIT_MARKER_VOLUME;
    private volatile double  hitMarkerPitch   = DEFAULT_HIT_MARKER_PITCH;
    private volatile boolean hitMarkerParticleEnabled = DEFAULT_HIT_MARKER_PARTICLE_ENABLED;

    private volatile boolean partyFrameEnabled = DEFAULT_PARTY_FRAME_ENABLED;
    private volatile long    partyFrameTickInterval = DEFAULT_PARTY_FRAME_TICK_INTERVAL;
    private volatile boolean partyFrameShowSelf = DEFAULT_PARTY_FRAME_SHOW_SELF;

    private volatile boolean spellCooldownTickerEnabled  = DEFAULT_SPELL_COOLDOWN_TICKER_ENABLED;
    private volatile long    spellCooldownTickerInterval = DEFAULT_SPELL_COOLDOWN_TICKER_INTERVAL;

    private volatile boolean mobHealthBarEnabled       = DEFAULT_MOB_HEALTH_BAR_ENABLED;
    private volatile long    mobHealthBarDurationTicks = DEFAULT_MOB_HEALTH_BAR_DURATION_TICKS;
    private volatile int     mobHealthBarLength        = DEFAULT_MOB_HEALTH_BAR_LENGTH;
    private volatile char    mobHealthBarFilled        = DEFAULT_MOB_HEALTH_BAR_FILLED;
    private volatile char    mobHealthBarEmpty         = DEFAULT_MOB_HEALTH_BAR_EMPTY;

    private volatile boolean critImpactShockwave = DEFAULT_CRIT_IMPACT_SHOCKWAVE;
    private volatile boolean critImpactLift      = DEFAULT_CRIT_IMPACT_LIFT;
    private volatile double  critImpactLiftY     = DEFAULT_CRIT_IMPACT_LIFT_Y;

    private volatile boolean lootBeamEnabled        = DEFAULT_LOOT_BEAM_ENABLED;
    private volatile long    lootBeamIntervalTicks  = DEFAULT_LOOT_BEAM_INTERVAL_TICKS;
    private volatile double  lootBeamHeight         = DEFAULT_LOOT_BEAM_HEIGHT;
    private volatile int     lootBeamParticlesPerMeter = DEFAULT_LOOT_BEAM_PARTICLES_PER_METER;

    private volatile boolean lowHpVignetteEnabled   = DEFAULT_LOW_HP_VIGNETTE_ENABLED;
    private volatile double  lowHpVignetteThreshold = DEFAULT_LOW_HP_VIGNETTE_THRESHOLD;
    private volatile long    lowHpVignetteIntervalTicks = DEFAULT_LOW_HP_VIGNETTE_INTERVAL_TICKS;

    private volatile boolean comboCounterEnabled = DEFAULT_COMBO_COUNTER_ENABLED;
    private volatile long    comboCounterWindowMs = DEFAULT_COMBO_COUNTER_WINDOW_MS;
    private volatile int     comboCounterMinHits  = DEFAULT_COMBO_COUNTER_MIN_HITS;

    private volatile boolean damageDirectionEnabled   = DEFAULT_DAMAGE_DIRECTION_ENABLED;
    private volatile int     damageDirectionParticles = DEFAULT_DAMAGE_DIRECTION_PARTICLES;

    public VisualsConfig(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "visuals.yml");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Life-cycle
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Copy the packaged default {@code visuals.yml} into the plugin data folder
     * if it doesn't already exist, then load it into memory. Call once on enable.
     */
    public void saveDefaultAndLoad() {
        if (!file.exists()) {
            plugin.saveResource("visuals.yml", false);
        }
        reload();
    }

    /**
     * Re-read {@code visuals.yml} from disk, updating every field in place.
     * Safe to call repeatedly at runtime (e.g. from the reload command).
     */
    public void reload() {
        FileConfiguration yaml;
        if (file.exists()) {
            yaml = YamlConfiguration.loadConfiguration(file);
        } else {
            // Fall back to empty config — every getter below has a default.
            yaml = new YamlConfiguration();
        }

        try {
            // Nameplates
            nameplateRefreshTicks = yaml.getLong(
                    "nameplates.refresh_period_ticks", DEFAULT_NAMEPLATE_REFRESH_TICKS);

            // Chat
            chatEnabled = yaml.getBoolean("chat.enabled", DEFAULT_CHAT_ENABLED);

            // Level-up
            levelUpTitleEnabled    = yaml.getBoolean("level_up.title.enabled", DEFAULT_LEVELUP_TITLE_ENABLED);
            levelUpTitleFadeInMs   = yaml.getInt("level_up.title.fade_in_ms",  DEFAULT_LEVELUP_TITLE_FADE_IN_MS);
            levelUpTitleStayMs     = yaml.getInt("level_up.title.stay_ms",     DEFAULT_LEVELUP_TITLE_STAY_MS);
            levelUpTitleFadeOutMs  = yaml.getInt("level_up.title.fade_out_ms", DEFAULT_LEVELUP_TITLE_FADE_OUT_MS);
            levelUpFireworkEnabled = yaml.getBoolean("level_up.firework.enabled", DEFAULT_LEVELUP_FIREWORK_ENABLED);
            levelUpTotemBurstCount = yaml.getInt("level_up.totem_burst_count", DEFAULT_LEVELUP_TOTEM_BURST_COUNT);

            // Rank-up
            rankUpFireworkEnabled = yaml.getBoolean("rank_up.firework.enabled", DEFAULT_RANKUP_FIREWORK_ENABLED);
            rankUpFireworkCount   = yaml.getInt("rank_up.firework.count", DEFAULT_RANKUP_FIREWORK_COUNT);
            rankUpBroadcastRadius = yaml.getDouble("rank_up.broadcast_radius", DEFAULT_RANKUP_BROADCAST_RADIUS);
            rankUpGrowlEnabled    = yaml.getBoolean("rank_up.growl.enabled", DEFAULT_RANKUP_GROWL_ENABLED);
            rankUpGrowlRadius     = yaml.getDouble("rank_up.growl.radius", DEFAULT_RANKUP_GROWL_RADIUS);

            // Zone title card
            zoneTitleEnabled = yaml.getBoolean("zone.title_card.enabled", DEFAULT_ZONE_TITLE_ENABLED);
            zoneDebounceMs   = Math.max(0L, Math.round(
                    yaml.getDouble("zone.title_card.debounce_seconds", DEFAULT_ZONE_DEBOUNCE_MS / 1000.0D) * 1000.0D));
            zoneTypeEnabled  = loadZoneTypeMap(yaml);

            // Status HUD
            statusHudEnabled       = yaml.getBoolean("status_hud.enabled", DEFAULT_STATUS_HUD_ENABLED);
            statusHudTickInterval  = yaml.getLong("status_hud.tick_interval", DEFAULT_STATUS_HUD_TICK_INTERVAL);
            statusHudBarFilled     = firstChar(
                    yaml.getString("status_hud.bar_chars.filled"), DEFAULT_STATUS_HUD_BAR_FILLED);
            statusHudBarEmpty      = firstChar(
                    yaml.getString("status_hud.bar_chars.empty"),  DEFAULT_STATUS_HUD_BAR_EMPTY);

            // Weapon trail
            weaponTrailEnabled   = yaml.getBoolean("weapon_trail.enabled", DEFAULT_WEAPON_TRAIL_ENABLED);
            weaponTrailIntensity = clamp(
                    yaml.getDouble("weapon_trail.intensity", DEFAULT_WEAPON_TRAIL_INTENSITY), 0.0D, 2.0D);

            // Kill feed
            killFeedSubtitleEnabled      = yaml.getBoolean(
                    "kill_feed.subtitle_enabled", DEFAULT_KILLFEED_SUBTITLE_ENABLED);
            killFeedBossBroadcastEnabled = yaml.getBoolean(
                    "kill_feed.boss_broadcast_enabled", DEFAULT_KILLFEED_BOSS_BROADCAST_ENABLED);

            // Spell VFX
            spellVfxEnabled = yaml.getBoolean("spells.vfx.enabled", DEFAULT_SPELLVFX_ENABLED);
            spellVfxDensity = clamp(
                    yaml.getDouble("spells.vfx.density_multiplier", DEFAULT_SPELLVFX_DENSITY), 0.0D, 2.0D);

            // Combat feedback
            damageNumbersEnabled  = yaml.getBoolean("damage_numbers.enabled",     DEFAULT_DAMAGE_NUMBERS_ENABLED);
            critFlashEnabled      = yaml.getBoolean("damage_numbers.crit_flash",  DEFAULT_CRIT_FLASH_ENABLED);
            deathBurstEnabled     = yaml.getBoolean("damage_numbers.death_burst", DEFAULT_DEATH_BURST_ENABLED);
            damageTtlNonCritTicks = yaml.getInt(
                    "damage_numbers.ttl_non_crit_ticks", DEFAULT_DAMAGE_TTL_NON_CRIT_TICKS);
            damageTtlCritTicks    = yaml.getInt(
                    "damage_numbers.ttl_crit_ticks",     DEFAULT_DAMAGE_TTL_CRIT_TICKS);

            // XP ticker
            xpTickerEnabled    = yaml.getBoolean("xp_ticker.enabled", DEFAULT_XPTICKER_ENABLED);
            xpTickerDebounceMs = yaml.getLong("xp_ticker.debounce_ms", DEFAULT_XPTICKER_DEBOUNCE_MS);
            xpTickerTtlTicks   = yaml.getInt("xp_ticker.ttl_ticks", DEFAULT_XPTICKER_TTL_TICKS);

            // Sidebar HUD
            sidebarEnabled      = yaml.getBoolean("sidebar.enabled", DEFAULT_SIDEBAR_ENABLED);
            sidebarTickInterval = yaml.getLong("sidebar.tick_interval", DEFAULT_SIDEBAR_TICK_INTERVAL);
            sidebarTitle        = yaml.getString("sidebar.title", DEFAULT_SIDEBAR_TITLE);
            sidebarFooter       = yaml.getString("sidebar.footer", DEFAULT_SIDEBAR_FOOTER);
            sidebarQuestTrackerEnabled = yaml.getBoolean(
                    "sidebar.quest_tracker.enabled", DEFAULT_SIDEBAR_QUEST_TRACKER_ENABLED);
            sidebarQuestTrackerMax = yaml.getInt(
                    "sidebar.quest_tracker.max_quests", DEFAULT_SIDEBAR_QUEST_TRACKER_MAX);

            // Boss intro cinematic
            bossIntroEnabled       = yaml.getBoolean("boss_intro.enabled", DEFAULT_BOSS_INTRO_ENABLED);
            bossIntroRadius        = yaml.getDouble("boss_intro.radius", DEFAULT_BOSS_INTRO_RADIUS);
            bossIntroDurationTicks = yaml.getInt("boss_intro.duration_ticks", DEFAULT_BOSS_INTRO_DURATION_TICKS);

            bossDeathEnabled        = yaml.getBoolean("boss_death.enabled", DEFAULT_BOSS_DEATH_ENABLED);
            bossDeathRadius         = yaml.getDouble("boss_death.radius", DEFAULT_BOSS_DEATH_RADIUS);
            bossDeathFireworkCount  = yaml.getInt("boss_death.firework_count", DEFAULT_BOSS_DEATH_FIREWORK_COUNT);

            bossEnrageEnabled       = yaml.getBoolean("boss_enrage.enabled", DEFAULT_BOSS_ENRAGE_ENABLED);
            bossEnrageRadius        = yaml.getDouble("boss_enrage.radius", DEFAULT_BOSS_ENRAGE_RADIUS);

            // Hit marker
            hitMarkerEnabled = yaml.getBoolean("hit_marker.enabled", DEFAULT_HIT_MARKER_ENABLED);
            hitMarkerVolume  = clamp(
                    yaml.getDouble("hit_marker.volume", DEFAULT_HIT_MARKER_VOLUME), 0.0D, 2.0D);
            hitMarkerPitch   = clamp(
                    yaml.getDouble("hit_marker.pitch",  DEFAULT_HIT_MARKER_PITCH),  0.5D, 2.0D);
            hitMarkerParticleEnabled = yaml.getBoolean(
                    "hit_marker.particle_enabled", DEFAULT_HIT_MARKER_PARTICLE_ENABLED);

            // Party frame
            partyFrameEnabled      = yaml.getBoolean(
                    "party_frame.enabled", DEFAULT_PARTY_FRAME_ENABLED);
            partyFrameTickInterval = yaml.getLong(
                    "party_frame.tick_interval", DEFAULT_PARTY_FRAME_TICK_INTERVAL);
            partyFrameShowSelf     = yaml.getBoolean(
                    "party_frame.show_self", DEFAULT_PARTY_FRAME_SHOW_SELF);

            // Spell cooldown ticker
            spellCooldownTickerEnabled  = yaml.getBoolean(
                    "spell_cooldown.ticker_enabled", DEFAULT_SPELL_COOLDOWN_TICKER_ENABLED);
            spellCooldownTickerInterval = yaml.getLong(
                    "spell_cooldown.tick_interval", DEFAULT_SPELL_COOLDOWN_TICKER_INTERVAL);

            // Mob health bar
            mobHealthBarEnabled       = yaml.getBoolean(
                    "mob_health_bar.enabled", DEFAULT_MOB_HEALTH_BAR_ENABLED);
            mobHealthBarDurationTicks = yaml.getLong(
                    "mob_health_bar.duration_ticks", DEFAULT_MOB_HEALTH_BAR_DURATION_TICKS);
            mobHealthBarLength        = yaml.getInt(
                    "mob_health_bar.length", DEFAULT_MOB_HEALTH_BAR_LENGTH);
            mobHealthBarFilled        = firstChar(
                    yaml.getString("mob_health_bar.filled_symbol"), DEFAULT_MOB_HEALTH_BAR_FILLED);
            mobHealthBarEmpty         = firstChar(
                    yaml.getString("mob_health_bar.empty_symbol"),  DEFAULT_MOB_HEALTH_BAR_EMPTY);

            // Crit impact kick
            critImpactShockwave = yaml.getBoolean(
                    "crit_impact.shockwave", DEFAULT_CRIT_IMPACT_SHOCKWAVE);
            critImpactLift      = yaml.getBoolean(
                    "crit_impact.lift", DEFAULT_CRIT_IMPACT_LIFT);
            critImpactLiftY     = clamp(
                    yaml.getDouble("crit_impact.lift_y", DEFAULT_CRIT_IMPACT_LIFT_Y), 0.0D, 0.5D);

            // Loot beam
            lootBeamEnabled       = yaml.getBoolean(
                    "loot_beam.enabled", DEFAULT_LOOT_BEAM_ENABLED);
            lootBeamIntervalTicks = Math.max(1L,
                    yaml.getLong("loot_beam.interval_ticks", DEFAULT_LOOT_BEAM_INTERVAL_TICKS));
            lootBeamHeight        = clamp(
                    yaml.getDouble("loot_beam.height_blocks", DEFAULT_LOOT_BEAM_HEIGHT), 1.0D, 8.0D);
            lootBeamParticlesPerMeter = Math.max(1,
                    yaml.getInt("loot_beam.particles_per_meter", DEFAULT_LOOT_BEAM_PARTICLES_PER_METER));

            // Low-HP vignette
            lowHpVignetteEnabled       = yaml.getBoolean(
                    "low_hp_vignette.enabled", DEFAULT_LOW_HP_VIGNETTE_ENABLED);
            lowHpVignetteThreshold     = clamp(
                    yaml.getDouble("low_hp_vignette.threshold", DEFAULT_LOW_HP_VIGNETTE_THRESHOLD), 0.0D, 1.0D);
            lowHpVignetteIntervalTicks = Math.max(1L,
                    yaml.getLong("low_hp_vignette.interval_ticks", DEFAULT_LOW_HP_VIGNETTE_INTERVAL_TICKS));

            // Combo counter
            comboCounterEnabled  = yaml.getBoolean(
                    "combo_counter.enabled", DEFAULT_COMBO_COUNTER_ENABLED);
            comboCounterWindowMs = Math.max(100L,
                    yaml.getLong("combo_counter.window_ms", DEFAULT_COMBO_COUNTER_WINDOW_MS));
            comboCounterMinHits  = Math.max(2,
                    yaml.getInt("combo_counter.min_hits_to_show", DEFAULT_COMBO_COUNTER_MIN_HITS));

            // Damage direction arrow
            damageDirectionEnabled   = yaml.getBoolean(
                    "damage_direction.enabled", DEFAULT_DAMAGE_DIRECTION_ENABLED);
            damageDirectionParticles = Math.max(1,
                    yaml.getInt("damage_direction.particles", DEFAULT_DAMAGE_DIRECTION_PARTICLES));

        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING,
                    "Failed to parse visuals.yml cleanly; falling back to defaults for any broken keys.", t);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Getters — grouped to mirror the YAML layout
    // ─────────────────────────────────────────────────────────────────────────

    // Nameplates
    public long  nameplateRefreshTicks()   { return nameplateRefreshTicks; }

    // Chat
    public boolean chatEnabled()           { return chatEnabled; }

    // Level-up
    public boolean levelUpTitleEnabled()   { return levelUpTitleEnabled; }
    public int  levelUpTitleFadeInMs()     { return levelUpTitleFadeInMs; }
    public int  levelUpTitleStayMs()       { return levelUpTitleStayMs; }
    public int  levelUpTitleFadeOutMs()    { return levelUpTitleFadeOutMs; }
    public boolean levelUpFireworkEnabled() { return levelUpFireworkEnabled; }
    public int  levelUpTotemBurstCount()   { return levelUpTotemBurstCount; }

    // Rank-up
    public boolean rankUpFireworkEnabled() { return rankUpFireworkEnabled; }
    public int  rankUpFireworkCount()      { return rankUpFireworkCount; }
    public double rankUpBroadcastRadius()  { return rankUpBroadcastRadius; }
    public boolean rankUpGrowlEnabled()    { return rankUpGrowlEnabled; }
    public double rankUpGrowlRadius()      { return rankUpGrowlRadius; }

    // Zone title card
    public boolean zoneTitleEnabled()      { return zoneTitleEnabled; }
    public long  zoneDebounceMs()          { return zoneDebounceMs; }
    public boolean zoneTypeEnabled(ZoneType type) {
        if (type == null) return false;
        Boolean v = zoneTypeEnabled.get(type);
        return v == null ? true : v;
    }

    // Status HUD
    public boolean statusHudEnabled()      { return statusHudEnabled; }
    public long  statusHudTickInterval()   { return statusHudTickInterval; }
    public char  statusHudBarFilled()      { return statusHudBarFilled; }
    public char  statusHudBarEmpty()       { return statusHudBarEmpty; }

    // Weapon trail
    public boolean weaponTrailEnabled()    { return weaponTrailEnabled; }
    public double weaponTrailIntensity()   { return weaponTrailIntensity; }

    // Kill feed
    public boolean killFeedSubtitleEnabled()      { return killFeedSubtitleEnabled; }
    public boolean killFeedBossBroadcastEnabled() { return killFeedBossBroadcastEnabled; }

    // Spell VFX
    public boolean spellVfxEnabled()       { return spellVfxEnabled; }
    public double spellVfxDensity()        { return spellVfxDensity; }

    // Combat feedback / damage numbers
    public boolean damageNumbersEnabled()  { return damageNumbersEnabled; }
    public boolean critFlashEnabled()      { return critFlashEnabled; }
    public boolean deathBurstEnabled()     { return deathBurstEnabled; }
    public int  damageTtlNonCritTicks()    { return damageTtlNonCritTicks; }
    public int  damageTtlCritTicks()       { return damageTtlCritTicks; }

    // XP ticker
    public boolean xpTickerEnabled()       { return xpTickerEnabled; }
    public long  xpTickerDebounceMs()      { return xpTickerDebounceMs; }
    public int  xpTickerTtlTicks()         { return xpTickerTtlTicks; }

    // Sidebar HUD
    public boolean sidebarEnabled()        { return sidebarEnabled; }
    public long  sidebarTickInterval()     { return sidebarTickInterval; }
    public String sidebarTitle()           { return sidebarTitle; }
    public String sidebarFooter()          { return sidebarFooter; }
    public boolean sidebarQuestTrackerEnabled() { return sidebarQuestTrackerEnabled; }
    public int sidebarQuestTrackerMax()    { return sidebarQuestTrackerMax; }

    // Boss intro cinematic
    public boolean bossIntroEnabled()      { return bossIntroEnabled; }
    public double bossIntroRadius()        { return bossIntroRadius; }
    public int bossIntroDurationTicks()    { return bossIntroDurationTicks; }

    public boolean bossDeathEnabled()      { return bossDeathEnabled; }
    public double bossDeathRadius()        { return bossDeathRadius; }
    public int bossDeathFireworkCount()    { return bossDeathFireworkCount; }

    // Boss enrage cinematic
    public boolean bossEnrageEnabled()     { return bossEnrageEnabled; }
    public double  bossEnrageRadius()      { return bossEnrageRadius; }

    // Hit marker
    public boolean hitMarkerEnabled()      { return hitMarkerEnabled; }
    public double  hitMarkerVolume()       { return hitMarkerVolume; }
    public double  hitMarkerPitch()        { return hitMarkerPitch; }
    public boolean hitMarkerParticleEnabled() { return hitMarkerParticleEnabled; }

    // Party frame
    public boolean partyFrameEnabled()     { return partyFrameEnabled; }
    public long  partyFrameTickInterval()  { return partyFrameTickInterval; }
    public boolean partyFrameShowSelf()    { return partyFrameShowSelf; }

    // Spell cooldown ticker
    public boolean spellCooldownTickerEnabled()  { return spellCooldownTickerEnabled; }
    public long    spellCooldownTickerInterval() { return spellCooldownTickerInterval; }

    // Mob health bar
    public boolean mobHealthBarEnabled()       { return mobHealthBarEnabled; }
    public long    mobHealthBarDurationTicks() { return mobHealthBarDurationTicks; }
    public int     mobHealthBarLength()        { return mobHealthBarLength; }
    public char    mobHealthBarFilled()        { return mobHealthBarFilled; }
    public char    mobHealthBarEmpty()         { return mobHealthBarEmpty; }

    // Crit impact
    public boolean critImpactShockwave() { return critImpactShockwave; }
    public boolean critImpactLift()      { return critImpactLift; }
    public double  critImpactLiftY()     { return critImpactLiftY; }

    // Loot beam
    public boolean lootBeamEnabled()          { return lootBeamEnabled; }
    public long    lootBeamIntervalTicks()    { return lootBeamIntervalTicks; }
    public double  lootBeamHeight()           { return lootBeamHeight; }
    public int     lootBeamParticlesPerMeter(){ return lootBeamParticlesPerMeter; }

    // Low-HP vignette
    public boolean lowHpVignetteEnabled()       { return lowHpVignetteEnabled; }
    public double  lowHpVignetteThreshold()     { return lowHpVignetteThreshold; }
    public long    lowHpVignetteIntervalTicks() { return lowHpVignetteIntervalTicks; }

    // Combo counter
    public boolean comboCounterEnabled()  { return comboCounterEnabled; }
    public long    comboCounterWindowMs() { return comboCounterWindowMs; }
    public int     comboCounterMinHits()  { return comboCounterMinHits; }

    // Damage direction arrow
    public boolean damageDirectionEnabled()   { return damageDirectionEnabled; }
    public int     damageDirectionParticles() { return damageDirectionParticles; }

    // ─────────────────────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────────────────────

    private static Map<ZoneType, Boolean> defaultZoneTypeMap() {
        EnumMap<ZoneType, Boolean> out = new EnumMap<>(ZoneType.class);
        for (ZoneType t : ZoneType.values()) out.put(t, true);
        return out;
    }

    private static Map<ZoneType, Boolean> loadZoneTypeMap(FileConfiguration yaml) {
        EnumMap<ZoneType, Boolean> out = new EnumMap<>(ZoneType.class);
        for (ZoneType t : ZoneType.values()) {
            String key = "zone.title_card.per_type." + t.name().toLowerCase(Locale.ROOT);
            out.put(t, yaml.getBoolean(key, true));
        }
        return Collections.unmodifiableMap(out);
    }

    private static char firstChar(String s, char fallback) {
        if (s == null || s.isEmpty()) return fallback;
        return s.charAt(0);
    }

    private static double clamp(double v, double lo, double hi) {
        if (v < lo) return lo;
        if (v > hi) return hi;
        return v;
    }
}
