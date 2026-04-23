package walhalla.mmo.visuals.progression;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import walhalla.mmo.visuals.config.VisualsConfig;
import walhalla.mmo.zones.api.Zone;
import walhalla.mmo.zones.api.ZoneType;
import walhalla.mmo.zones.api.events.ZoneChangeEvent;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Title card shown when a player crosses into a new zone.
 *
 * <p>Colour and flavour text is derived from {@link ZoneType}. Task spec
 * vocabulary (safe / pve / danger / corrupted) maps to canonical zone types:
 * <ul>
 *   <li>{@code INTRAMUROS} and {@code SAFE} → safe (green)</li>
 *   <li>{@code CONTESTED} → pve (yellow)</li>
 *   <li>{@code DANGEROUS} → danger (red)</li>
 *   <li>{@code BLACK} → corrupted (dark purple)</li>
 * </ul>
 *
 * <p>Debounced per player: a repeat entry into the <em>same zone type</em>
 * within 10 seconds is silently skipped to avoid spam at zone borders.</p>
 */
public class ZoneEntryTitleCard implements Listener {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    private static final class LastSeen {
        final ZoneType type;
        final long atMillis;
        LastSeen(ZoneType type, long atMillis) { this.type = type; this.atMillis = atMillis; }
    }

    private final Map<UUID, LastSeen> lastByPlayer = new ConcurrentHashMap<>();
    private final VisualsConfig config;

    public ZoneEntryTitleCard(VisualsConfig config) {
        this.config = config;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onZoneChange(ZoneChangeEvent event) {
        if (config != null && !config.zoneTitleEnabled()) return;
        Player player = event.getPlayer();
        Zone to = event.getTo();
        if (player == null || to == null) return;

        ZoneType type = to.getType();
        if (type == null) return;

        if (config != null && !config.zoneTypeEnabled(type)) return;

        long debounceMs = config != null ? config.zoneDebounceMs() : VisualsConfig.DEFAULT_ZONE_DEBOUNCE_MS;
        long now = System.currentTimeMillis();
        LastSeen prev = lastByPlayer.get(player.getUniqueId());
        if (prev != null && prev.type == type && (now - prev.atMillis) < debounceMs) {
            return;
        }
        lastByPlayer.put(player.getUniqueId(), new LastSeen(type, now));

        String zoneColor = colorFor(type);
        String zoneDisplay = safeZoneName(to);
        String subtitle = subtitleFor(type);

        Title title = Title.title(
                LEGACY.deserialize(zoneColor + "§l" + zoneDisplay),
                LEGACY.deserialize(subtitle),
                Title.Times.times(
                        Duration.ofMillis(200),   //  4 ticks
                        Duration.ofMillis(1800),  // 36 ticks
                        Duration.ofMillis(400)    //  8 ticks
                )
        );
        player.showTitle(title);

        Location at = player.getLocation();
        Sound sound = soundFor(type);
        float volume = volumeFor(type);
        player.playSound(at, sound, volume, 1.0f);
    }

    public void clear(UUID uuid) {
        lastByPlayer.remove(uuid);
    }

    private static String safeZoneName(Zone zone) {
        String name = zone.getName();
        if (name == null || name.isBlank()) {
            name = zone.getId();
        }
        if (name == null || name.isBlank()) {
            name = zone.getType() == null ? "Zona" : zone.getType().name();
        }
        return name;
    }

    private static String colorFor(ZoneType type) {
        return switch (type) {
            case INTRAMUROS, SAFE -> "§a"; // green — safe
            case CONTESTED        -> "§e"; // yellow — pve
            case DANGEROUS        -> "§c"; // red — danger
            case BLACK            -> "§5"; // dark purple — corrupted
        };
    }

    private static String subtitleFor(ZoneType type) {
        return switch (type) {
            case INTRAMUROS -> "§a✓ Ciudad protegida";
            case SAFE       -> "§a✓ Zona segura";
            case CONTESTED  -> "§e⚔ Zona PvE disputada";
            case DANGEROUS  -> "§c⚠ Zona peligrosa";
            case BLACK      -> "§5☠ Zona corrupta";
        };
    }

    private static Sound soundFor(ZoneType type) {
        return switch (type) {
            case INTRAMUROS, SAFE -> Sound.BLOCK_BELL_USE;
            case CONTESTED        -> Sound.BLOCK_NOTE_BLOCK_PLING;
            case DANGEROUS        -> Sound.ENTITY_WOLF_GROWL;
            case BLACK            -> Sound.ENTITY_WITHER_AMBIENT;
        };
    }

    private static float volumeFor(ZoneType type) {
        return switch (type) {
            case BLACK      -> 0.35f;
            case DANGEROUS  -> 0.7f;
            case CONTESTED  -> 0.8f;
            case SAFE,
                 INTRAMUROS -> 1.0f;
        };
    }
}
