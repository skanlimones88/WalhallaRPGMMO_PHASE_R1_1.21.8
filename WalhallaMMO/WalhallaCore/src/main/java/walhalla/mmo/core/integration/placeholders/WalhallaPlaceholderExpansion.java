package walhalla.mmo.core.integration.placeholders;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.stream.Collectors;

/**
 * PlaceholderAPI expansion for cross-plugin HUD/scoreboard/chat integration.
 *
 * <p>Identifier: {@code %walhalla_*%}</p>
 */
public class WalhallaPlaceholderExpansion extends PlaceholderExpansion {

    private final JavaPlugin plugin;
    private final ConcurrentMap<String, Method> methodCache = new ConcurrentHashMap<>();

    public WalhallaPlaceholderExpansion(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "walhalla";
    }

    @Override
    public String getAuthor() {
        return "WalhallaMMO";
    }

    @Override
    public String getVersion() {
        return "1.6.0";
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onPlaceholderRequest(Player player, String params) {
        if (player == null) return "";
        String key = params == null ? "" : params.toLowerCase(Locale.ROOT);

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) return "";

        if (key.equals("wcoin")) return String.valueOf(profile.getWcoin());
        if (key.equals("wcraft")) return String.valueOf(profile.getWcraft());
        if (key.equals("branches_count")) return String.valueOf(profile.getBranches().size());
        if (key.equals("branches")) return branchesCsv(profile.getBranches());
        // %walhalla_branch% — primary branch name (short alias for scoreboards)
        if (key.equals("branch") || key.equals("branch_primary")) return primaryBranch(profile.getBranches());
        // %walhalla_total_xp% — sum of XP across all branches
        if (key.equals("total_xp")) return String.valueOf(WalhallaAPI.get().getXP().calculateGlobalXP(profile));
        // %walhalla_prestige% — prestige level (0 = no prestige yet)
        if (key.equals("prestige")) return String.valueOf(profile.getPrestigeLevel());
        if (key.equals("zone_name")) return reflectZone(player, "name", "Unknown");
        if (key.equals("zone_type")) return reflectZone(player, "type", "SAFE");
        if (key.equals("party_size")) return String.valueOf(reflectPartySize(player));
        if (key.equals("daily_status")) return reflectDailyStatus(player);

        if (key.startsWith("branch_xp_")) {
            String branchName = key.substring("branch_xp_".length()).toUpperCase(Locale.ROOT);
            try {
                Branch b = Branch.valueOf(branchName);
                return String.valueOf(profile.getBranchXP(b));
            } catch (IllegalArgumentException ignored) {
                return "0";
            }
        }
        // %walhalla_branch_level_<BRANCH>% — level (1-50) in a specific branch
        if (key.startsWith("branch_level_")) {
            String branchName = key.substring("branch_level_".length()).toUpperCase(Locale.ROOT);
            try {
                Branch b = Branch.valueOf(branchName);
                return String.valueOf(WalhallaAPI.get().getXP().getBranchLevel(profile, b));
            } catch (IllegalArgumentException ignored) {
                return "0";
            }
        }
        // %walhalla_branch_level% — highest branch level across all active branches
        if (key.equals("branch_level")) {
            int best = 0;
            for (Branch b : profile.getBranches()) {
                int lvl = WalhallaAPI.get().getXP().getBranchLevel(profile, b);
                if (lvl > best) best = lvl;
            }
            return String.valueOf(best);
        }
        if (key.startsWith("affinity_")) {
            String weaponKey = key.substring("affinity_".length()).toUpperCase(Locale.ROOT);
            return String.valueOf(profile.getWeaponAffinity(weaponKey));
        }
        return "";
    }

    private String branchesCsv(Set<Branch> branches) {
        if (branches.isEmpty()) return "None";
        return branches.stream()
            .map(Branch::name)
            .sorted()
            .collect(Collectors.joining(","));
    }

    private String primaryBranch(Set<Branch> branches) {
        if (branches.isEmpty()) return "None";
        return branches.stream()
            .sorted(Comparator.comparing(Branch::name))
            .map(Branch::name)
            .findFirst()
            .orElse("None");
    }

    private int reflectPartySize(Player player) {
        try {
            Plugin partyPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaParty");
            if (partyPlugin == null) return 1;

            Method getPartyManager = method(partyPlugin.getClass(), "getPartyManager");
            Object partyManager = getPartyManager.invoke(partyPlugin);
            if (partyManager == null) return 1;

            Method getMembers = method(partyManager.getClass(), "getPartyMembers", UUID.class);
            Object members = getMembers.invoke(partyManager, player.getUniqueId());
            if (members instanceof java.util.Collection<?> col) {
                return Math.max(1, col.size());
            }
        } catch (Exception ignored) {}
        return 1;
    }

    private String reflectZone(Player player, String field, String fallback) {
        try {
            Plugin zonesPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaZones");
            if (zonesPlugin == null) return fallback;

            Method getZoneManager = method(zonesPlugin.getClass(), "getZoneManager");
            Object zoneManager = getZoneManager.invoke(zonesPlugin);
            if (zoneManager == null) return fallback;

            Method getPlayerZone = method(zoneManager.getClass(), "getPlayerZone", Player.class);
            Object zone = getPlayerZone.invoke(zoneManager, player);
            if (zone == null) return fallback;

            if ("name".equals(field)) {
                Method getName = method(zone.getClass(), "getName");
                Object name = getName.invoke(zone);
                return name == null ? fallback : name.toString();
            }

            Method getType = method(zone.getClass(), "getType");
            Object type = getType.invoke(zone);
            return type == null ? fallback : type.toString();
        } catch (Exception ignored) {}
        return fallback;
    }

    private String reflectDailyStatus(Player player) {
        try {
            Plugin eventsPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaEvents");
            if (eventsPlugin == null) return "unavailable";

            Method getDailyManager = method(eventsPlugin.getClass(), "getDailyManager");
            Object dailyManager = getDailyManager.invoke(eventsPlugin);
            if (dailyManager == null) return "unavailable";

            Method getOrCreate = method(dailyManager.getClass(), "getOrCreate", UUID.class);
            Object dailyRecord = getOrCreate.invoke(dailyManager, player.getUniqueId());
            if (dailyRecord == null) return "none";

            Method progressM = method(dailyRecord.getClass(), "progress");
            Method targetM = method(dailyRecord.getClass(), "target");
            Method claimedM = method(dailyRecord.getClass(), "claimed");
            Method typeM = method(dailyRecord.getClass(), "objectiveType");

            int progress = ((Number) progressM.invoke(dailyRecord)).intValue();
            int target = ((Number) targetM.invoke(dailyRecord)).intValue();
            boolean claimed = (Boolean) claimedM.invoke(dailyRecord);
            String type = String.valueOf(typeM.invoke(dailyRecord));

            String state = claimed ? "claimed" : (progress >= target ? "complete" : "active");
            return type + ":" + progress + "/" + target + ":" + state;
        } catch (Exception ignored) {
            return "unavailable";
        }
    }

    private Method method(Class<?> owner, String name, Class<?>... args) throws NoSuchMethodException {
        String key = owner.getName() + "#" + name + signature(args);
        Method cached = methodCache.get(key);
        if (cached != null) {
            return cached;
        }
        Method resolved = owner.getMethod(name, args);
        Method previous = methodCache.putIfAbsent(key, resolved);
        return previous != null ? previous : resolved;
    }

    private String signature(Class<?>[] args) {
        if (args == null || args.length == 0) {
            return "()";
        }
        StringBuilder sb = new StringBuilder("(");
        for (int i = 0; i < args.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(args[i].getName());
        }
        sb.append(')');
        return sb.toString();
    }
}
