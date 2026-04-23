package walhalla.mmo.visuals.identity;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.entity.Display;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.NameTagVisibility;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import walhalla.mmo.core.api.GuildsAPI;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.events.BranchSelectionEvent;
import walhalla.mmo.core.api.events.BranchXPGainEvent;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.managers.XPManager;
import walhalla.mmo.visuals.config.VisualsConfig;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Floating nameplate above each online player: branch icon + level, player name,
 * optional guild tag. One {@link TextDisplay} per player, mounted as a passenger
 * so it trails without per-tick teleport churn.
 *
 * <p>Vanilla nametag is hidden via a scoreboard team — all operations are
 * main-thread only.</p>
 */
public final class NameplateRenderer implements Listener {

    /** Scoreboard team used to hide the vanilla nametag for players carrying a nameplate. */
    private static final String HIDE_TEAM = "walhalla_np_hidden";

    /** Default re-render cadence — 5 seconds — covers guild changes, rename drift, etc. */
    private static final long DEFAULT_REFRESH_PERIOD_TICKS = VisualsConfig.DEFAULT_NAMEPLATE_REFRESH_TICKS;

    /** Ticks after join before spawning the nameplate (lets WalhallaCore load the profile). */
    private static final long SPAWN_DELAY_TICKS = 20L;

    private final JavaPlugin plugin;
    private final VisualsConfig config;
    private final Map<UUID, UUID> displayByPlayer = new ConcurrentHashMap<>();
    private BukkitTask refreshTask;

    public NameplateRenderer(JavaPlugin plugin, VisualsConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void start() {
        ensureHideTeam();
        long period = config != null ? config.nameplateRefreshTicks() : DEFAULT_REFRESH_PERIOD_TICKS;
        if (period <= 0L) period = DEFAULT_REFRESH_PERIOD_TICKS;
        // Re-render everyone periodically to catch drift (guild joins/leaves, rename).
        refreshTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                refresh(p);
            }
        }, period, period);

        // Handle a reload / plugin re-enable: players already online need plates too.
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            scheduleSpawn(p);
        }
    }

    public void stop() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
        for (UUID displayId : displayByPlayer.values()) {
            removeDisplayEntity(displayId);
        }
        displayByPlayer.clear();
        removeAllFromHideTeam();
    }

    // ── Events ───────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onJoin(PlayerJoinEvent event) {
        scheduleSpawn(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        cleanup(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBranchXp(BranchXPGainEvent event) {
        refresh(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBranchSelect(BranchSelectionEvent event) {
        // Delay 1 tick so the selection is committed to the profile before we read.
        Player p = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) refresh(p);
        }, 1L);
    }

    // ── Spawn / refresh / cleanup ───────────────────────────────────────────

    private void scheduleSpawn(Player player) {
        UUID uuid = player.getUniqueId();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            // Clean any stale display first (edge case: rapid re-enable).
            cleanup(player);
            spawn(player);
        }, SPAWN_DELAY_TICKS);
    }

    private void spawn(Player player) {
        if (!player.isOnline() || player.isDead()) return;

        TextDisplay display = (TextDisplay) player.getWorld().spawnEntity(
                player.getLocation(), EntityType.TEXT_DISPLAY);

        display.setBillboard(Display.Billboard.CENTER);
        display.setBackgroundColor(Color.fromARGB(0x40, 0, 0, 0));
        display.setShadowed(true);
        display.setSeeThrough(false);
        display.setDefaultBackground(false);
        display.setViewRange(1.0f);
        display.setPersistent(false);

        // Mount above head: translate up ~2.2 blocks (player eye ~1.62, +0.58 clearance).
        display.setTransformation(new Transformation(
                new Vector3f(0f, 2.2f, 0f),
                new Quaternionf(new AxisAngle4f(0f, 0f, 1f, 0f)),
                new Vector3f(1f, 1f, 1f),
                new Quaternionf(new AxisAngle4f(0f, 0f, 1f, 0f))
        ));

        display.text(buildNameplate(player));

        // Mount as passenger so it follows player movement without a scheduler loop.
        player.addPassenger(display);

        displayByPlayer.put(player.getUniqueId(), display.getUniqueId());

        addToHideTeam(player);
    }

    private void refresh(Player player) {
        UUID displayId = displayByPlayer.get(player.getUniqueId());
        if (displayId == null) {
            // Missed spawn (e.g. plugin loaded mid-session) — create it now.
            scheduleSpawn(player);
            return;
        }
        var entity = Bukkit.getEntity(displayId);
        if (!(entity instanceof TextDisplay td) || td.isDead() || !td.isValid()) {
            displayByPlayer.remove(player.getUniqueId());
            scheduleSpawn(player);
            return;
        }
        td.text(buildNameplate(player));
        // Re-mount if the passenger relation was dropped (world change, teleport across dimensions, etc.).
        if (!player.getPassengers().contains(td)) {
            player.addPassenger(td);
        }
    }

    private void cleanup(Player player) {
        UUID displayId = displayByPlayer.remove(player.getUniqueId());
        if (displayId != null) removeDisplayEntity(displayId);
        removeFromHideTeam(player);
    }

    private void removeDisplayEntity(UUID displayId) {
        var entity = Bukkit.getEntity(displayId);
        if (entity != null && !entity.isDead()) {
            entity.remove();
        }
    }

    // ── Text building ────────────────────────────────────────────────────────

    private Component buildNameplate(Player player) {
        WalhallaAPI api = WalhallaAPI.get();
        PlayerProfile profile = api.getPlayerData().get(player);
        Branch primary = resolvePrimaryBranch(profile, api.getXP());
        int level = profile != null && primary != null
                ? api.getXP().getBranchLevel(profile, primary)
                : 0;

        Component line1 = primary == null
                ? Component.text("Sin Rama", NamedTextColor.DARK_GRAY)
                        .append(Component.text(" Lv ", NamedTextColor.WHITE))
                        .append(Component.text(String.valueOf(level), NamedTextColor.YELLOW))
                : Component.text(BranchStyle.icon(primary) + " ", BranchStyle.color(primary))
                        .append(Component.text(primary.getDisplayName(), BranchStyle.color(primary))
                                .decoration(TextDecoration.BOLD, true))
                        .append(Component.text(" Lv ", NamedTextColor.WHITE))
                        .append(Component.text(String.valueOf(level), NamedTextColor.YELLOW));

        Component line2 = Component.text(player.getName(), NamedTextColor.WHITE)
                .decoration(TextDecoration.BOLD, false);

        Component result = line1.append(Component.newline()).append(line2);

        String guildTag = resolveGuildTag(player.getUniqueId());
        if (guildTag != null && !guildTag.isEmpty()) {
            Component line3 = Component.text("[" + guildTag + "]", NamedTextColor.GRAY);
            result = result.append(Component.newline()).append(line3);
        }
        return result;
    }

    static Branch resolvePrimaryBranch(PlayerProfile profile, XPManager xp) {
        if (profile == null) return null;
        Set<Branch> branches = profile.getBranches();
        if (branches.isEmpty()) return null;

        Branch best = null;
        long bestXp = -1L;
        // Prefer combat branches with the highest XP; if no combat branch, fall back to trade.
        for (Branch b : branches) {
            if (!b.isCombat()) continue;
            long bx = profile.getBranchXP(b);
            if (bx > bestXp) {
                bestXp = bx;
                best = b;
            }
        }
        if (best != null) return best;

        for (Branch b : branches) {
            long bx = profile.getBranchXP(b);
            if (bx > bestXp) {
                bestXp = bx;
                best = b;
            }
        }
        return best;
    }

    private String resolveGuildTag(UUID uuid) {
        GuildsAPI guilds = WalhallaAPI.get().getGuilds();
        if (guilds == null) return null;
        return guilds.getPlayerGuildTag(uuid);
    }

    // ── Scoreboard team (hide vanilla nametag) ───────────────────────────────

    private void ensureHideTeam() {
        Scoreboard board = plugin.getServer().getScoreboardManager().getMainScoreboard();
        Team team = board.getTeam(HIDE_TEAM);
        if (team == null) {
            team = board.registerNewTeam(HIDE_TEAM);
        }
        team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
        // Belt + suspenders for older clients.
        try {
            team.setNameTagVisibility(NameTagVisibility.NEVER);
        } catch (Throwable ignored) {
            // NameTagVisibility may be deprecated on newer Paper — Option above is authoritative.
        }
    }

    private void addToHideTeam(Player player) {
        Scoreboard board = plugin.getServer().getScoreboardManager().getMainScoreboard();
        Team team = board.getTeam(HIDE_TEAM);
        if (team == null) return;
        if (!team.hasEntry(player.getName())) {
            team.addEntry(player.getName());
        }
    }

    private void removeFromHideTeam(Player player) {
        Scoreboard board = plugin.getServer().getScoreboardManager().getMainScoreboard();
        Team team = board.getTeam(HIDE_TEAM);
        if (team == null) return;
        if (team.hasEntry(player.getName())) {
            team.removeEntry(player.getName());
        }
    }

    private void removeAllFromHideTeam() {
        Scoreboard board = plugin.getServer().getScoreboardManager().getMainScoreboard();
        Team team = board.getTeam(HIDE_TEAM);
        if (team == null) return;
        for (String entry : team.getEntries()) {
            team.removeEntry(entry);
        }
    }
}
