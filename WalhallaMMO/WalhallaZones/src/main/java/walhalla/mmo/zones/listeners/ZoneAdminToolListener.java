package walhalla.mmo.zones.listeners;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import walhalla.mmo.zones.WalhallaZonesPlugin;
import walhalla.mmo.zones.api.Zone;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Admin tooling for defining radial cities and real polygonal intramuros,
 * aligned with the flow used in the modern Walhalla project.
 */
public class ZoneAdminToolListener implements Listener {

    public static final String ADMIN_PERM = "walhalla.admin.zones";
    private static final String PDC_WAND = "walhalla_zone_admin_wand";
    private static final String WAND_RADIAL = "RADIAL";
    private static final String WAND_PERIMETER = "PERIMETER";

    private final NamespacedKey wandKey;
    private final Map<UUID, AdminSelection> selections = new ConcurrentHashMap<>();

    public ZoneAdminToolListener(WalhallaZonesPlugin plugin) {
        this.wandKey = new NamespacedKey(plugin, PDC_WAND);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.LEFT_CLICK_BLOCK) {
            return;
        }

        Player player = event.getPlayer();
        if (!player.hasPermission(ADMIN_PERM) && !player.hasPermission("walhalla.admin")) {
            return;
        }

        ItemStack item = event.getItem();
        String wandType = readWandType(item);
        if (wandType == null) {
            return;
        }

        Block clicked = event.getClickedBlock();
        if (clicked == null) {
            return;
        }

        event.setCancelled(true);
        Location blockLoc = clicked.getLocation();
        if (WAND_RADIAL.equals(wandType) && action == Action.RIGHT_CLICK_BLOCK) {
            setCenter(player, blockLoc);
            player.sendMessage("§a[Walhalla] Centro radial establecido en §f"
                    + blockLoc.getBlockX() + "§7, §f" + blockLoc.getBlockZ()
                    + " §8(§f" + blockLoc.getWorld().getName() + "§8)");
            spawnMarker(player, blockLoc, Particle.END_ROD);
            return;
        }

        if (WAND_PERIMETER.equals(wandType)) {
            if (action == Action.RIGHT_CLICK_BLOCK) {
                if (addPerimeterPoint(player, blockLoc)) {
                    player.sendMessage("§6[Walhalla] Perímetro cerrado con §f"
                            + getPerimeterPoints(player).size() + " §6puntos.");
                    spawnMarker(player, blockLoc, Particle.END_ROD);
                } else {
                    player.sendMessage("§6[Walhalla] Punto de perímetro §f" + getPerimeterPoints(player).size()
                            + "§6 = §f" + printableXZ(blockLoc));
                    spawnMarker(player, blockLoc, Particle.FLAME);
                }
            } else if (action == Action.LEFT_CLICK_BLOCK) {
                Zone.PolygonPoint removed = removeLastPerimeterPoint(player);
                if (removed != null) {
                    player.sendMessage("§e[Walhalla] Último punto eliminado: §f" + removed.getX() + ", " + removed.getZ());
                } else {
                    player.sendMessage("§e[Walhalla] No hay puntos de perímetro para eliminar.");
                }
            }
            maybeShowSelectionSummary(player);
        }
    }

    public void clear(Player player) {
        if (player == null) return;
        selections.remove(player.getUniqueId());
    }

    public void setCenter(Player player, Location location) {
        if (player == null || location == null || location.getWorld() == null) return;
        AdminSelection selection = selections.computeIfAbsent(player.getUniqueId(), key -> new AdminSelection());
        selection.center = blockLocation(location);
    }

    public void setPos1(Player player, Location location) {
        if (player == null || location == null || location.getWorld() == null) return;
        AdminSelection selection = selections.computeIfAbsent(player.getUniqueId(), key -> new AdminSelection());
        selection.pos1 = blockLocation(location);
    }

    public void setPos2(Player player, Location location) {
        if (player == null || location == null || location.getWorld() == null) return;
        AdminSelection selection = selections.computeIfAbsent(player.getUniqueId(), key -> new AdminSelection());
        selection.pos2 = blockLocation(location);
    }

    public boolean addPerimeterPoint(Player player, Location location) {
        if (player == null || location == null || location.getWorld() == null) return false;
        AdminSelection selection = selections.computeIfAbsent(player.getUniqueId(), key -> new AdminSelection());
        Location block = blockLocation(location);
        if (!selection.perimeterPoints.isEmpty()) {
            Location first = selection.perimeterPoints.get(0);
            if (sameWorld(first, block) && selection.perimeterPoints.size() >= 3 && first.distanceSquared(block) <= 2.25D) {
                selection.perimeterClosed = true;
                return true;
            }
            if (!sameWorld(first, block)) {
                selection.perimeterPoints.clear();
                selection.perimeterClosed = false;
            }
        }
        selection.perimeterPoints.add(block);
        selection.perimeterClosed = false;
        return false;
    }

    public Zone.PolygonPoint removeLastPerimeterPoint(Player player) {
        AdminSelection selection = player == null ? null : selections.get(player.getUniqueId());
        if (selection == null || selection.perimeterPoints.isEmpty()) {
            return null;
        }
        Location removed = selection.perimeterPoints.remove(selection.perimeterPoints.size() - 1);
        selection.perimeterClosed = false;
        return new Zone.PolygonPoint(removed.getBlockX(), removed.getBlockZ());
    }

    public void clearPerimeter(Player player) {
        if (player == null) return;
        AdminSelection selection = selections.computeIfAbsent(player.getUniqueId(), key -> new AdminSelection());
        selection.perimeterPoints.clear();
        selection.perimeterClosed = false;
    }

    public boolean hasPerimeter(Player player) {
        AdminSelection selection = player == null ? null : selections.get(player.getUniqueId());
        return selection != null && selection.perimeterPoints.size() >= 3;
    }

    public boolean isPerimeterClosed(Player player) {
        AdminSelection selection = player == null ? null : selections.get(player.getUniqueId());
        return selection != null && selection.perimeterClosed && selection.perimeterPoints.size() >= 3;
    }

    public List<Zone.PolygonPoint> getPerimeterPoints(Player player) {
        AdminSelection selection = player == null ? null : selections.get(player.getUniqueId());
        if (selection == null || selection.perimeterPoints.isEmpty()) return List.of();
        List<Zone.PolygonPoint> out = new ArrayList<>();
        for (Location loc : selection.perimeterPoints) {
            out.add(new Zone.PolygonPoint(loc.getBlockX(), loc.getBlockZ()));
        }
        return out;
    }

    public World getPerimeterWorld(Player player) {
        AdminSelection selection = player == null ? null : selections.get(player.getUniqueId());
        if (selection == null || selection.perimeterPoints.isEmpty()) return null;
        return selection.perimeterPoints.get(0).getWorld();
    }

    public Location getCenter(Player player) {
        AdminSelection selection = player == null ? null : selections.get(player.getUniqueId());
        return selection == null || selection.center == null ? null : selection.center.clone();
    }

    public Location getPos1(Player player) {
        AdminSelection selection = player == null ? null : selections.get(player.getUniqueId());
        return selection == null || selection.pos1 == null ? null : selection.pos1.clone();
    }

    public Location getPos2(Player player) {
        AdminSelection selection = player == null ? null : selections.get(player.getUniqueId());
        return selection == null || selection.pos2 == null ? null : selection.pos2.clone();
    }

    public boolean hasSelection(Player player) {
        return getPos1(player) != null && getPos2(player) != null;
    }

    public int[] getSelectionBounds(Player player) {
        Location pos1 = getPos1(player);
        Location pos2 = getPos2(player);
        if (pos1 == null || pos2 == null) {
            return null;
        }
        if (pos1.getWorld() == null || pos2.getWorld() == null) {
            return null;
        }
        if (!pos1.getWorld().getName().equalsIgnoreCase(pos2.getWorld().getName())) {
            return null;
        }
        return new int[] {
                Math.min(pos1.getBlockX(), pos2.getBlockX()),
                Math.min(pos1.getBlockY(), pos2.getBlockY()),
                Math.min(pos1.getBlockZ(), pos2.getBlockZ()),
                Math.max(pos1.getBlockX(), pos2.getBlockX()),
                Math.max(pos1.getBlockY(), pos2.getBlockY()),
                Math.max(pos1.getBlockZ(), pos2.getBlockZ())
        };
    }

    public World getSelectionWorld(Player player) {
        Location pos1 = getPos1(player);
        Location pos2 = getPos2(player);
        if (pos1 != null && pos1.getWorld() != null && pos2 != null && pos2.getWorld() != null
                && pos1.getWorld().getName().equalsIgnoreCase(pos2.getWorld().getName())) {
            return pos1.getWorld();
        }
        World perimeterWorld = getPerimeterWorld(player);
        if (perimeterWorld != null) return perimeterWorld;
        Location center = getCenter(player);
        return center != null ? center.getWorld() : null;
    }

    public void sendSelectionSummary(Player player) {
        if (player == null) return;
        Location center = getCenter(player);
        Location pos1 = getPos1(player);
        Location pos2 = getPos2(player);
        List<Zone.PolygonPoint> perimeter = getPerimeterPoints(player);
        player.sendMessage("§6[Walhalla] Herramientas de ciudad");
        player.sendMessage("§7Centro: " + (center == null ? "§cno definido" : "§f" + printableXZ(center)));
        player.sendMessage("§7Pos1: " + (pos1 == null ? "§cno definida" : "§f" + printable(pos1)));
        player.sendMessage("§7Pos2: " + (pos2 == null ? "§cno definida" : "§f" + printable(pos2)));
        player.sendMessage("§7Perímetro: §f" + perimeter.size() + " §7puntos"
                + (perimeter.isEmpty() ? "" : (isPerimeterClosed(player) ? " §a(cerrado)" : " §e(abierto)")));
        int[] bounds = getSelectionBounds(player);
        if (bounds != null) {
            player.sendMessage("§7Selección cuboide: §f[" + bounds[0] + "," + bounds[1] + "," + bounds[2]
                    + "] §8→ §f[" + bounds[3] + "," + bounds[4] + "," + bounds[5] + "]");
        }
    }

    public void preview(Player player, int safeRadius, int contestedAdditional) {
        if (player == null) return;
        Location center = getCenter(player);
        if (center == null) {
            center = blockLocation(player.getLocation());
        }
        previewCircle(player, center, Math.max(0, safeRadius), Particle.HAPPY_VILLAGER);
        previewCircle(player, center, Math.max(0, safeRadius + Math.max(0, contestedAdditional)), Particle.FLAME);
        previewSelection(player);
        player.sendMessage("§a[Walhalla] Preview enviada. §7Verde=SAFE, naranja=CONTESTED, azul=perímetro intramuros.");
    }

    public ItemStack createRadialWand() {
        ItemStack item = new ItemStack(Material.COMPASS);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§b[WAND RADIAL] §7Centro de ciudad");
            meta.setLore(List.of(
                    "§8Clic derecho en un bloque para fijar el centro",
                    "§8Luego usa /whzones city save <nombre> <safe> <contestedAdd>"
            ));
            meta.getPersistentDataContainer().set(wandKey, PersistentDataType.STRING, WAND_RADIAL);
            item.setItemMeta(meta);
        }
        return item;
    }

    public ItemStack createPerimeterWand() {
        ItemStack item = new ItemStack(Material.GOLDEN_HOE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§6[WAND PERÍMETRO] §7INTRAMUROS");
            meta.setLore(List.of(
                    "§8Derecho = añadir punto",
                    "§8Derecho sobre el primer punto = cerrar",
                    "§8Izquierdo = borrar último punto",
                    "§8Luego usa /whzones city intramurosapply <nombre>"
            ));
            meta.getPersistentDataContainer().set(wandKey, PersistentDataType.STRING, WAND_PERIMETER);
            item.setItemMeta(meta);
        }
        return item;
    }

    private void maybeShowSelectionSummary(Player player) {
        List<Zone.PolygonPoint> perimeter = getPerimeterPoints(player);
        if (!perimeter.isEmpty()) {
            player.sendMessage("§7Perímetro actual: §f" + perimeter.size() + " §7puntos"
                    + (isPerimeterClosed(player) ? " §a(cerrado)" : " §e(abierto, cierra clicando cerca del primer punto)"));
            return;
        }
        int[] bounds = getSelectionBounds(player);
        if (bounds != null) {
            player.sendMessage("§7Selección cuboide lista: §f[" + bounds[0] + "," + bounds[1] + "," + bounds[2]
                    + "] §8→ §f[" + bounds[3] + "," + bounds[4] + "," + bounds[5] + "]");
        }
    }

    private String readWandType(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return null;
        }
        if (item.getType() != Material.COMPASS && item.getType() != Material.GOLDEN_HOE) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return null;
        }
        return meta.getPersistentDataContainer().get(wandKey, PersistentDataType.STRING);
    }

    private void spawnMarker(Player player, Location location, Particle particle) {
        Location fx = location.clone().add(0.5, 1.05, 0.5);
        player.spawnParticle(particle, fx, 14, 0.15, 0.25, 0.15, 0.01);
    }

    private void previewSelection(Player player) {
        previewPerimeter(player);
        previewCuboidSelection(player);
    }

    private void previewCuboidSelection(Player player) {
        int[] bounds = getSelectionBounds(player);
        World world = getSelectionWorld(player);
        if (bounds == null || world == null) {
            return;
        }

        List<Location> samples = new ArrayList<>();
        int minX = bounds[0];
        int minY = bounds[1];
        int minZ = bounds[2];
        int maxX = bounds[3];
        int maxY = bounds[4];
        int maxZ = bounds[5];

        for (int x = minX; x <= maxX; x += Math.max(1, (maxX - minX) / 8)) {
            samples.add(new Location(world, x + 0.5, minY + 0.5, minZ + 0.5));
            samples.add(new Location(world, x + 0.5, minY + 0.5, maxZ + 0.5));
            samples.add(new Location(world, x + 0.5, maxY + 0.5, minZ + 0.5));
            samples.add(new Location(world, x + 0.5, maxY + 0.5, maxZ + 0.5));
        }
        for (int z = minZ; z <= maxZ; z += Math.max(1, (maxZ - minZ) / 8)) {
            samples.add(new Location(world, minX + 0.5, minY + 0.5, z + 0.5));
            samples.add(new Location(world, maxX + 0.5, minY + 0.5, z + 0.5));
            samples.add(new Location(world, minX + 0.5, maxY + 0.5, z + 0.5));
            samples.add(new Location(world, maxX + 0.5, maxY + 0.5, z + 0.5));
        }
        for (int y = minY; y <= maxY; y += Math.max(1, Math.max(1, (maxY - minY) / 6))) {
            samples.add(new Location(world, minX + 0.5, y + 0.5, minZ + 0.5));
            samples.add(new Location(world, minX + 0.5, y + 0.5, maxZ + 0.5));
            samples.add(new Location(world, maxX + 0.5, y + 0.5, minZ + 0.5));
            samples.add(new Location(world, maxX + 0.5, y + 0.5, maxZ + 0.5));
        }
        for (Location sample : samples) {
            player.spawnParticle(Particle.END_ROD, sample, 1, 0, 0, 0, 0);
        }
    }

    private void previewPerimeter(Player player) {
        List<Zone.PolygonPoint> points = getPerimeterPoints(player);
        World world = getPerimeterWorld(player);
        if (points.size() < 2 || world == null) {
            return;
        }
        for (int i = 0; i < points.size() - 1; i++) {
            drawLine(player, world, points.get(i), points.get(i + 1), Particle.SOUL_FIRE_FLAME);
        }
        if (isPerimeterClosed(player)) {
            drawLine(player, world, points.get(points.size() - 1), points.get(0), Particle.SOUL_FIRE_FLAME);
        }
        for (Zone.PolygonPoint point : points) {
            player.spawnParticle(Particle.END_ROD,
                    new Location(world, point.getX() + 0.5, player.getLocation().getY() + 0.2, point.getZ() + 0.5),
                    1, 0, 0, 0, 0);
        }
    }

    private void drawLine(Player player, World world, Zone.PolygonPoint a, Zone.PolygonPoint b, Particle particle) {
        double ax = a.getX() + 0.5D;
        double az = a.getZ() + 0.5D;
        double bx = b.getX() + 0.5D;
        double bz = b.getZ() + 0.5D;
        double dx = bx - ax;
        double dz = bz - az;
        double length = Math.sqrt(dx * dx + dz * dz);
        int steps = Math.max(1, (int) Math.ceil(length));
        double y = player.getLocation().getY() + 0.2D;
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / (double) steps;
            player.spawnParticle(particle, new Location(world, ax + dx * t, y, az + dz * t), 1, 0, 0, 0, 0);
        }
    }

    private void previewCircle(Player player, Location center, int radius, Particle particle) {
        if (radius <= 0 || center == null || center.getWorld() == null) {
            return;
        }
        World world = center.getWorld();
        int points = Math.max(36, Math.min(144, radius / 8 + 36));
        double y = center.getBlockY() + 0.2;
        for (int i = 0; i < points; i++) {
            double angle = (Math.PI * 2D * i) / points;
            double x = center.getBlockX() + 0.5 + (Math.cos(angle) * radius);
            double z = center.getBlockZ() + 0.5 + (Math.sin(angle) * radius);
            player.spawnParticle(particle, new Location(world, x, y, z), 1, 0, 0, 0, 0);
        }
    }

    private boolean sameWorld(Location a, Location b) {
        return a != null && b != null && a.getWorld() != null && b.getWorld() != null
                && a.getWorld().getName().equalsIgnoreCase(b.getWorld().getName());
    }

    private Location blockLocation(Location location) {
        return new Location(location.getWorld(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }

    private String printable(Location location) {
        return location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ()
                + " §8(§f" + location.getWorld().getName() + "§8)";
    }

    private String printableXZ(Location location) {
        return location.getBlockX() + ", " + location.getBlockZ()
                + " §8(§f" + location.getWorld().getName() + "§8)";
    }

    private static final class AdminSelection {
        private Location center;
        private Location pos1;
        private Location pos2;
        private final List<Location> perimeterPoints = new ArrayList<>();
        private boolean perimeterClosed;
    }
}
