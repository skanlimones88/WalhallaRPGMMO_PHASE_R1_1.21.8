package walhalla.mmo.zones.integration;

import org.bukkit.Location;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.zones.api.Zone;
import walhalla.mmo.zones.api.ZoneType;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Optional WorldGuard -> Walhalla zone bridge.
 *
 * <p>Maps applicable WorldGuard region IDs to Walhalla ZoneType values via config.
 * Uses reflection so WalhallaZones does not require WorldGuard as a hard dependency.</p>
 */
public class WorldGuardZoneResolver {

    private final JavaPlugin plugin;
    private final Map<String, ZoneType> regionOverrides;
    private final boolean enabled;
    private boolean reflectionErrorLogged = false;

    public WorldGuardZoneResolver(JavaPlugin plugin, boolean enabled, Map<String, ZoneType> regionOverrides) {
        this.plugin = plugin;
        this.enabled = enabled;
        this.regionOverrides = new LinkedHashMap<>();
        regionOverrides.forEach((key, value) -> this.regionOverrides.put(key.toLowerCase(Locale.ROOT), value));
    }

    public Zone resolveOverride(Location location) {
        if (!enabled || location == null) return null;
        if (!plugin.getServer().getPluginManager().isPluginEnabled("WorldGuard")) return null;

        try {
            List<RegionRef> regions = applicableRegions(location);
            for (RegionRef region : regions) {
                ZoneType explicit = regionOverrides.get(region.id().toLowerCase(Locale.ROOT));
                if (explicit != null) {
                    return new Zone("wg:" + region.id(), "WG: " + region.id(), explicit);
                }

                ZoneType inferred = inferType(region.id());
                if (inferred != null) {
                    return new Zone("wg:" + region.id(), "WG: " + region.id(), inferred);
                }
            }
        } catch (Exception e) {
            if (!reflectionErrorLogged) {
                reflectionErrorLogged = true;
                plugin.getLogger().warning("[WalhallaZones] WorldGuard bridge failed, disabling overrides: " + e.getMessage());
            }
        }
        return null;
    }

    private ZoneType inferType(String regionId) {
        String id = regionId.toLowerCase(Locale.ROOT);
        if (id.contains("black")) return ZoneType.BLACK;
        if (id.contains("danger")) return ZoneType.DANGEROUS;
        if (id.contains("contest")) return ZoneType.CONTESTED;
        if (id.contains("safe")) return ZoneType.SAFE;
        return null;
    }

    private List<RegionRef> applicableRegions(Location location) throws Exception {
        Class<?> worldGuardClass = Class.forName("com.sk89q.worldguard.WorldGuard");
        Object worldGuard = worldGuardClass.getMethod("getInstance").invoke(null);
        Object platform = worldGuardClass.getMethod("getPlatform").invoke(worldGuard);
        Object regionContainer = platform.getClass().getMethod("getRegionContainer").invoke(platform);
        Object query = regionContainer.getClass().getMethod("createQuery").invoke(regionContainer);

        Class<?> bukkitAdapterClass = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter");
        Object wgLocation = bukkitAdapterClass.getMethod("adapt", Location.class).invoke(null, location);

        Method getApplicableRegions = query.getClass().getMethod("getApplicableRegions", wgLocation.getClass());
        Object applicableSet = getApplicableRegions.invoke(query, wgLocation);
        Object regions = applicableSet.getClass().getMethod("getRegions").invoke(applicableSet);
        if (!(regions instanceof Iterable<?> iterable)) return List.of();

        List<RegionRef> out = new ArrayList<>();
        for (Object region : iterable) {
            if (region == null) continue;
            String id = String.valueOf(region.getClass().getMethod("getId").invoke(region));
            int priority = ((Number) region.getClass().getMethod("getPriority").invoke(region)).intValue();
            out.add(new RegionRef(id, priority));
        }
        out.sort(Comparator.comparingInt(RegionRef::priority).reversed());
        return out;
    }

    private record RegionRef(String id, int priority) {}
}
