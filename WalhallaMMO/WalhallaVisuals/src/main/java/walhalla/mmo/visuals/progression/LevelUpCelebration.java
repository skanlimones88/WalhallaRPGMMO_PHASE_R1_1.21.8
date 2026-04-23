package walhalla.mmo.visuals.progression;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.events.BranchXPGainEvent;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.visuals.config.VisualsConfig;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Progression celebrations for branch level-ups.
 *
 * <p>Listens {@link BranchXPGainEvent} at MONITOR. Since the event fires
 * BEFORE XPManager applies the grant (and anti-grind / burst penalty may
 * reduce the actual amount), we schedule a 2-tick deferred check of the
 * player's real branch level against a per-(player,branch) cache — when the
 * live level exceeds the cached level, a celebration fires and the cache
 * is bumped.</p>
 *
 * <p>Every 10 levels triggers the RankUp ceremony via {@link RankUpCeremony}.</p>
 */
public class LevelUpCelebration implements Listener {

    /** key = uuid:branchName → last known branch level. */
    private final Map<String, Integer> lastLevel = new ConcurrentHashMap<>();

    private final JavaPlugin plugin;
    private final RankUpCeremony rankUp;
    private final VisualsConfig config;
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    public LevelUpCelebration(JavaPlugin plugin, RankUpCeremony rankUp, VisualsConfig config) {
        this.plugin = plugin;
        this.rankUp = rankUp;
        this.config = config;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onXPGain(BranchXPGainEvent event) {
        if (event.getAmount() <= 0L) return;
        final Player player = event.getPlayer();
        final Branch branch = event.getBranch();
        if (player == null || branch == null) return;

        plugin.getServer().getScheduler().runTaskLater(plugin, () -> checkForLevelUp(player, branch), 2L);
    }

    private void checkForLevelUp(Player player, Branch branch) {
        if (!player.isOnline()) return;

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) return;

        int currentLevel = WalhallaAPI.get().getXP().getBranchLevel(profile, branch);
        String key = player.getUniqueId() + ":" + branch.name();

        Integer cached = lastLevel.putIfAbsent(key, currentLevel);
        if (cached == null) {
            // First observation — record baseline, no celebration.
            return;
        }

        if (currentLevel <= cached) {
            // No progression since last observation.
            return;
        }

        // Level went up at least once since last check. Fire one celebration for
        // the most recent level (keeps the feedback readable on multi-level jumps).
        lastLevel.put(key, currentLevel);
        playLevelUp(player, branch, currentLevel);

        if (currentLevel % 10 == 0) {
            rankUp.trigger(player, branch, currentLevel);
        }
    }

    /** Invoked by PlayerJoin / data-load hooks to seed the cache with the current level. */
    public void seed(UUID uuid, Branch branch, int level) {
        lastLevel.put(uuid + ":" + branch.name(), level);
    }

    /** Invoked on player quit to free memory. */
    public void clear(UUID uuid) {
        lastLevel.keySet().removeIf(k -> k.startsWith(uuid + ":"));
    }

    // ── Celebration FX ───────────────────────────────────────────────────────

    private void playLevelUp(Player player, Branch branch, int newLevel) {
        String branchColor = BranchColorUtil.legacyColor(branch);
        String branchName = branch.getDisplayName();

        Component mainTitle = LEGACY.deserialize("§6§l¡NIVEL §e" + newLevel + "§6!");
        Component subtitle = LEGACY.deserialize("§7Rama " + branchColor + branchName);

        boolean titleEnabled      = config == null || config.levelUpTitleEnabled();
        int fadeInMs   = config != null ? config.levelUpTitleFadeInMs()  : VisualsConfig.DEFAULT_LEVELUP_TITLE_FADE_IN_MS;
        int stayMs     = config != null ? config.levelUpTitleStayMs()    : VisualsConfig.DEFAULT_LEVELUP_TITLE_STAY_MS;
        int fadeOutMs  = config != null ? config.levelUpTitleFadeOutMs() : VisualsConfig.DEFAULT_LEVELUP_TITLE_FADE_OUT_MS;

        if (titleEnabled) {
            Title title = Title.title(
                    mainTitle,
                    subtitle,
                    Title.Times.times(
                            Duration.ofMillis(fadeInMs),
                            Duration.ofMillis(stayMs),
                            Duration.ofMillis(fadeOutMs)
                    )
            );
            player.showTitle(title);
        }

        Location at = player.getLocation();
        player.playSound(at, Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.0f);
        player.playSound(at, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.0f);

        int burstCount = config != null
                ? Math.max(0, config.levelUpTotemBurstCount())
                : VisualsConfig.DEFAULT_LEVELUP_TOTEM_BURST_COUNT;
        Location burst = at.clone().add(0, 1, 0);
        if (burstCount > 0) {
            player.getWorld().spawnParticle(
                    Particle.TOTEM_OF_UNDYING,
                    burst,
                    burstCount,
                    1.0, 1.0, 1.0,
                    0.05
            );

            // Three concentric branch-coloured dust rings at waist height — fakes
            // a pulse without a repeating task. Pattern borrowed from ProjectKorra
            // BlazeRing (VFX_INVENTORY.md #1): parametric cos/sin sweep around
            // the caster. Colour keyed to branch so each ramp-up reads visually
            // distinct (guerrero red vs mago aqua vs herrero gold, etc).
            Color branchRgb = BranchColorUtil.fireworkColor(branch);
            Particle.DustOptions dust = new Particle.DustOptions(branchRgb, 1.4f);
            int points = 36;
            for (double r : new double[]{1.0, 1.8, 2.6}) {
                for (int i = 0; i < points; i++) {
                    double ang = (Math.PI * 2 * i) / points;
                    double dx = Math.cos(ang) * r;
                    double dz = Math.sin(ang) * r;
                    player.getWorld().spawnParticle(Particle.DUST,
                            at.clone().add(dx, 0.9, dz), 1, 0.0, 0.0, 0.0, 0.0, dust);
                }
            }
        }

        // Small instant firework: spawn & detonate same tick to avoid the player
        // being launched by the fuse animation.
        boolean fireworkEnabled = config == null || config.levelUpFireworkEnabled();
        if (fireworkEnabled) {
            spawnInstantFirework(burst, FireworkEffect.Type.BURST, BranchColorUtil.fireworkColor(branch));
        }
    }

    private void spawnInstantFirework(Location location, FireworkEffect.Type type, Color color) {
        if (location.getWorld() == null) return;
        Firework fw = location.getWorld().spawn(location, Firework.class);
        FireworkMeta meta = fw.getFireworkMeta();
        meta.addEffect(FireworkEffect.builder()
                .with(type)
                .withColor(color)
                .withFade(Color.WHITE)
                .trail(false)
                .flicker(false)
                .build());
        meta.setPower(0);
        fw.setFireworkMeta(meta);
        fw.detonate();
    }
}
