package walhalla.mmo.zones.commands;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import walhalla.mmo.zones.WalhallaZonesPlugin;
import walhalla.mmo.zones.api.Zone;
import walhalla.mmo.zones.api.ZoneType;
import walhalla.mmo.zones.listeners.ZoneAdminToolListener;
import walhalla.mmo.zones.managers.PvPManager;
import walhalla.mmo.zones.managers.ZoneEncounterDirector;
import walhalla.mmo.zones.managers.ZoneManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class ZonesCommand implements CommandExecutor, TabCompleter {

    private final WalhallaZonesPlugin plugin;
    private final ZoneManager zoneManager;
    private final PvPManager pvpManager;
    private final ZoneEncounterDirector encounterDirector;
    private final ZoneAdminToolListener adminTools;

    public ZonesCommand(WalhallaZonesPlugin plugin, ZoneManager zoneManager, PvPManager pvpManager,
                        ZoneEncounterDirector encounterDirector, ZoneAdminToolListener adminTools) {
        this.plugin = plugin;
        this.zoneManager = zoneManager;
        this.pvpManager = pvpManager;
        this.encounterDirector = encounterDirector;
        this.adminTools = adminTools;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        return switch (args[0].toLowerCase(Locale.ROOT)) {
            case "where" -> cmdWhere(sender);
            case "reload" -> cmdReload(sender);
            case "encounters" -> cmdEncounters(sender, args);
            case "city" -> cmdCity(sender, args);
            case "reset" -> cmdReset(sender, args);
            case "spawn" -> cmdSpawn(sender, args);
            default -> {
                sendHelp(sender);
                yield true;
            }
        };
    }

    private boolean cmdWhere(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cPlayer only.");
            return true;
        }
        Zone zone = zoneManager.getPlayerZone(player);
        sender.sendMessage("§6[Walhalla] §eZone: §f" + zone.getName()
                + " §7(" + zone.getType() + ")"
                + " §eFame: §fx" + zone.getType().getFameMultiplier()
                + " §eLoot: §fx" + zone.getType().getLootMultiplier());
        if (zone.isRadial()) {
            sender.sendMessage("§7City: §f" + (zone.getCityName() == null ? "-" : zone.getCityName())
                    + " §8| §7Center: §f" + zone.getCenterX() + ", " + zone.getCenterZ()
                    + " §8| §7Band: §f" + zone.getInnerRadius() + ".." + zone.getOuterRadius());
        } else if (zone.isPolygon()) {
            sender.sendMessage("§7Polygon: §f" + zone.getPolygonPoints().size() + " puntos"
                    + " §8| §7Y: §f" + zone.getMinY() + ".." + zone.getMaxY());
        } else if (zone.isCuboid()) {
            sender.sendMessage("§7Cuboid: §f[" + zone.getMinX() + "," + zone.getMinY() + "," + zone.getMinZ()
                    + "] §8→ §f[" + zone.getMaxX() + "," + zone.getMaxY() + "," + zone.getMaxZ() + "]");
        }
        return true;
    }

    private boolean cmdReload(CommandSender sender) {
        if (!isAdmin(sender)) {
            sender.sendMessage("§cNo permission.");
            return true;
        }
        plugin.reloadConfig();
        zoneManager.loadZones();
        encounterDirector.reloadFromConfig();
        sender.sendMessage("§a[Walhalla] Zones reloaded.");
        return true;
    }

    private boolean cmdCity(CommandSender sender, String[] args) {
        if (!isAdmin(sender)) {
            sender.sendMessage("§cNo permission.");
            return true;
        }
        if (args.length < 2) {
            sendCityHelp(sender);
            return true;
        }

        return switch (args[1].toLowerCase(Locale.ROOT)) {
            case "create" -> cmdCityCreate(sender, args);
            case "save" -> cmdCitySave(sender, args);
            case "createhere" -> cmdCityCreateHere(sender, args);
            case "intramuros" -> cmdCityIntramuros(sender, args);
            case "intramurosapply" -> cmdCityIntramurosApply(sender, args);
            case "wand" -> cmdCityWand(sender, args);
            case "center" -> cmdCityCenter(sender);
            case "pos1" -> cmdCityPos1(sender);
            case "pos2" -> cmdCityPos2(sender);
            case "sel" -> cmdCitySelection(sender);
            case "preview" -> cmdCityPreview(sender, args);
            case "clear" -> cmdCityClear(sender);
            case "list" -> {
                cmdCityList(sender);
                yield true;
            }
            case "delete", "remove", "reset" -> cmdCityDelete(sender, args);
            default -> {
                sendCityHelp(sender);
                yield true;
            }
        };
    }

    private boolean cmdCityCreate(CommandSender sender, String[] args) {
        if (args.length < 8) {
            sender.sendMessage("§eUsage: /whzones city create <name> <world> <centerX> <centerZ> <safeRadius> <contestedAdditional>");
            return true;
        }
        String name = args[2];
        String worldName = args[3];
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            sender.sendMessage("§cUnknown world: " + worldName);
            return true;
        }
        try {
            int centerX = Integer.parseInt(args[4]);
            int centerZ = Integer.parseInt(args[5]);
            int safeRadius = Integer.parseInt(args[6]);
            int contestedAdditional = Integer.parseInt(args[7]);
            zoneManager.upsertRadialCity(name, world.getName(), centerX, centerZ, safeRadius, contestedAdditional);
            sender.sendMessage("§a[Walhalla] Ciudad radial creada/actualizada: §f" + name);
            sender.sendMessage("§7SAFE: §f0.." + safeRadius + " §8| §7CONTESTED: §f"
                    + (safeRadius + 1) + ".." + (safeRadius + contestedAdditional));
            sender.sendMessage("§7Fuera de toda ciudad en overworld: §fDANGEROUS");
            return true;
        } catch (NumberFormatException ex) {
            sender.sendMessage("§cCoordinates and radii must be numbers.");
            return true;
        } catch (IOException ex) {
            sender.sendMessage("§cCould not save city: " + ex.getMessage());
            return true;
        }
    }

    private boolean cmdCitySave(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender);
        if (player == null) return true;
        if (args.length < 5) {
            sender.sendMessage("§eUsage: /whzones city save <name> <safeRadius> <contestedAdditional>");
            return true;
        }
        try {
            String name = args[2];
            int safeRadius = Integer.parseInt(args[3]);
            int contestedAdditional = Integer.parseInt(args[4]);
            Location center = adminTools.getCenter(player);
            if (center == null) {
                center = player.getLocation().getBlock().getLocation();
                adminTools.setCenter(player, center);
                sender.sendMessage("§7No había centro guardado; se usa tu posición actual.");
            }
            zoneManager.upsertRadialCity(name, center.getWorld().getName(), center.getBlockX(), center.getBlockZ(), safeRadius, contestedAdditional);
            sender.sendMessage("§a[Walhalla] Ciudad radial creada desde selección admin: §f" + name);
            sender.sendMessage("§7Centro: §f" + center.getBlockX() + ", " + center.getBlockZ()
                    + " §8| §7Mundo: §f" + center.getWorld().getName());
            sender.sendMessage("§7SAFE: §f0.." + safeRadius + " §8| §7CONTESTED: §f"
                    + (safeRadius + 1) + ".." + (safeRadius + contestedAdditional));
            return true;
        } catch (NumberFormatException ex) {
            sender.sendMessage("§cRadii must be numbers.");
            return true;
        } catch (IOException ex) {
            sender.sendMessage("§cCould not save city: " + ex.getMessage());
            return true;
        }
    }

    private boolean cmdCityCreateHere(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender);
        if (player == null) return true;
        if (args.length < 5) {
            sender.sendMessage("§eUsage: /whzones city createhere <name> <safeRadius> <contestedAdditional>");
            return true;
        }
        try {
            String name = args[2];
            int safeRadius = Integer.parseInt(args[3]);
            int contestedAdditional = Integer.parseInt(args[4]);
            Location center = player.getLocation().getBlock().getLocation();
            adminTools.setCenter(player, center);
            zoneManager.upsertRadialCity(name, center.getWorld().getName(), center.getBlockX(), center.getBlockZ(), safeRadius, contestedAdditional);
            sender.sendMessage("§a[Walhalla] Ciudad radial creada desde tu posición: §f" + name);
            sender.sendMessage("§7Centro: §f" + center.getBlockX() + ", " + center.getBlockZ());
            return true;
        } catch (NumberFormatException ex) {
            sender.sendMessage("§cRadii must be numbers.");
            return true;
        } catch (IOException ex) {
            sender.sendMessage("§cCould not save city: " + ex.getMessage());
            return true;
        }
    }

    private boolean cmdCityIntramuros(CommandSender sender, String[] args) {
        if (args.length < 10) {
            sender.sendMessage("§eUsage: /whzones city intramuros <name> <world> <minX> <minY> <minZ> <maxX> <maxY> <maxZ>");
            return true;
        }
        String name = args[2];
        String worldName = args[3];
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            sender.sendMessage("§cUnknown world: " + worldName);
            return true;
        }
        try {
            int minX = Integer.parseInt(args[4]);
            int minY = Integer.parseInt(args[5]);
            int minZ = Integer.parseInt(args[6]);
            int maxX = Integer.parseInt(args[7]);
            int maxY = Integer.parseInt(args[8]);
            int maxZ = Integer.parseInt(args[9]);
            zoneManager.upsertIntramuros(name, world.getName(), minX, minY, minZ, maxX, maxY, maxZ);
            sender.sendMessage("§a[Walhalla] Intramuros creado/actualizado para §f" + name);
            return true;
        } catch (NumberFormatException ex) {
            sender.sendMessage("§cBounds must be numbers.");
            return true;
        } catch (IOException ex) {
            sender.sendMessage("§cCould not save intramuros: " + ex.getMessage());
            return true;
        }
    }

    private boolean cmdCityIntramurosApply(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender);
        if (player == null) return true;
        if (args.length < 3) {
            sender.sendMessage("§eUsage: /whzones city intramurosapply <name>");
            return true;
        }
        try {
            if (adminTools.isPerimeterClosed(player)) {
                World world = adminTools.getPerimeterWorld(player);
                if (world == null) {
                    sender.sendMessage("§cNo valid perimeter world.");
                    return true;
                }
                List<Zone.PolygonPoint> points = adminTools.getPerimeterPoints(player);
                zoneManager.upsertIntramurosPolygon(args[2], world.getName(), world.getMinHeight(), world.getMaxHeight(), points);
                sender.sendMessage("§a[Walhalla] Intramuros poligonal aplicado para §f" + args[2]);
                sender.sendMessage("§7Puntos: §f" + points.size() + " §8| §7Altura: §f" + world.getMinHeight() + ".." + world.getMaxHeight());
                return true;
            }

            int[] bounds = adminTools.getSelectionBounds(player);
            World world = adminTools.getSelectionWorld(player);
            if (bounds == null || world == null) {
                sender.sendMessage("§cNo valid intramuros selection. Cierra un perímetro con el wand o usa Pos1/Pos2.");
                return true;
            }
            zoneManager.upsertIntramuros(args[2], world.getName(), bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5]);
            sender.sendMessage("§a[Walhalla] Intramuros cuboide aplicado desde Pos1/Pos2 para §f" + args[2]);
            sender.sendMessage("§7Selección: §f[" + bounds[0] + "," + bounds[1] + "," + bounds[2]
                    + "] §8→ §f[" + bounds[3] + "," + bounds[4] + "," + bounds[5] + "]");
            return true;
        } catch (IOException ex) {
            sender.sendMessage("§cCould not save intramuros: " + ex.getMessage());
            return true;
        }
    }

    private boolean cmdCityWand(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender);
        if (player == null) return true;
        if (args.length < 3) {
            sender.sendMessage("§eUsage: /whzones city wand <radial|perimeter|intramuros|all>");
            return true;
        }
        switch (args[2].toLowerCase(Locale.ROOT)) {
            case "radial", "center" -> {
                player.getInventory().addItem(adminTools.createRadialWand());
                sender.sendMessage("§a[Walhalla] Wand radial entregado.");
            }
            case "perimeter", "intramuros", "perim", "selection" -> {
                player.getInventory().addItem(adminTools.createPerimeterWand());
                sender.sendMessage("§a[Walhalla] Wand perímetro entregado.");
            }
            case "all", "both" -> {
                player.getInventory().addItem(adminTools.createRadialWand(), adminTools.createPerimeterWand());
                sender.sendMessage("§a[Walhalla] Wands radial + perímetro entregados.");
            }
            default -> sender.sendMessage("§eUsage: /whzones city wand <radial|perimeter|intramuros|all>");
        }
        return true;
    }

    private boolean cmdCityCenter(CommandSender sender) {
        Player player = requirePlayer(sender);
        if (player == null) return true;
        Location center = player.getLocation().getBlock().getLocation();
        adminTools.setCenter(player, center);
        sender.sendMessage("§a[Walhalla] Centro guardado desde tu posición: §f"
                + center.getBlockX() + ", " + center.getBlockZ());
        return true;
    }

    private boolean cmdCityPos1(CommandSender sender) {
        Player player = requirePlayer(sender);
        if (player == null) return true;
        Location pos = player.getLocation().getBlock().getLocation();
        adminTools.setPos1(player, pos);
        sender.sendMessage("§a[Walhalla] Pos1 guardada: §f" + pos.getBlockX() + ", " + pos.getBlockY() + ", " + pos.getBlockZ());
        return true;
    }

    private boolean cmdCityPos2(CommandSender sender) {
        Player player = requirePlayer(sender);
        if (player == null) return true;
        Location pos = player.getLocation().getBlock().getLocation();
        adminTools.setPos2(player, pos);
        sender.sendMessage("§a[Walhalla] Pos2 guardada: §f" + pos.getBlockX() + ", " + pos.getBlockY() + ", " + pos.getBlockZ());
        return true;
    }

    private boolean cmdCitySelection(CommandSender sender) {
        Player player = requirePlayer(sender);
        if (player == null) return true;
        adminTools.sendSelectionSummary(player);
        return true;
    }

    private boolean cmdCityPreview(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender);
        if (player == null) return true;
        if (args.length < 4) {
            sender.sendMessage("§eUsage: /whzones city preview <safeRadius> <contestedAdditional>");
            return true;
        }
        try {
            int safeRadius = Integer.parseInt(args[2]);
            int contestedAdditional = Integer.parseInt(args[3]);
            adminTools.preview(player, safeRadius, contestedAdditional);
            return true;
        } catch (NumberFormatException ex) {
            sender.sendMessage("§cRadii must be numbers.");
            return true;
        }
    }

    private boolean cmdCityClear(CommandSender sender) {
        Player player = requirePlayer(sender);
        if (player == null) return true;
        adminTools.clear(player);
        sender.sendMessage("§a[Walhalla] Selección admin limpiada.");
        return true;
    }

    private void cmdCityList(CommandSender sender) {
        sender.sendMessage("§6[Walhalla] Loaded zone entries: §f" + zoneManager.getZoneCount());
        for (Zone zone : zoneManager.getZones()) {
            sender.sendMessage("§8- §f" + zone.getId() + " §7→ §e" + zone.getType()
                    + (zone.getCityName() != null ? " §8(" + zone.getCityName() + ")" : ""));
        }
    }

    private boolean cmdCityDelete(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage("§eUsage: /whzones city delete <name>");
            return true;
        }
        try {
            int removed = zoneManager.removeCity(args[2]);
            if (removed <= 0) {
                sender.sendMessage("§e[Walhalla] No se encontraron entradas para la ciudad: §f" + args[2]);
            } else {
                sender.sendMessage("§a[Walhalla] Ciudad eliminada: §f" + args[2] + " §8(" + removed + " zona(s))");
            }
            return true;
        } catch (IOException ex) {
            sender.sendMessage("§cCould not delete city: " + ex.getMessage());
            return true;
        }
    }

    private boolean cmdReset(CommandSender sender, String[] args) {
        if (!isAdmin(sender)) {
            sender.sendMessage("§cNo permission.");
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage("§eUsage: /whzones reset all confirm §7or §e/whzones reset city <name>");
            return true;
        }

        if (args[1].equalsIgnoreCase("all")) {
            if (args.length < 3 || !args[2].equalsIgnoreCase("confirm")) {
                sender.sendMessage("§cThis will wipe all configured zones.");
                sender.sendMessage("§eRun: /whzones reset all confirm");
                return true;
            }
            try {
                zoneManager.resetZones();
                sender.sendMessage("§a[Walhalla] Todas las zonas han sido reseteadas.");
                sender.sendMessage("§7Overworld fuera de ciudades ahora resuelve a §fDANGEROUS§7.");
                return true;
            } catch (IOException ex) {
                sender.sendMessage("§cCould not reset zones: " + ex.getMessage());
                return true;
            }
        }

        if (args[1].equalsIgnoreCase("city")) {
            if (args.length < 3) {
                sender.sendMessage("§eUsage: /whzones reset city <name>");
                return true;
            }
            try {
                int removed = zoneManager.removeCity(args[2]);
                if (removed <= 0) {
                    sender.sendMessage("§e[Walhalla] No se encontraron entradas para la ciudad: §f" + args[2]);
                } else {
                    sender.sendMessage("§a[Walhalla] Ciudad reseteada: §f" + args[2] + " §8(" + removed + " zona(s))");
                }
                return true;
            } catch (IOException ex) {
                sender.sendMessage("§cCould not reset city: " + ex.getMessage());
                return true;
            }
        }

        sender.sendMessage("§eUsage: /whzones reset all confirm §7or §e/whzones reset city <name>");
        return true;
    }

    private boolean cmdSpawn(CommandSender sender, String[] args) {
        if (!isAdmin(sender) && !(args.length >= 2 && (args[1].equalsIgnoreCase("show") || args[1].equalsIgnoreCase("tp")))) {
            sender.sendMessage("§cNo permission.");
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage("§eUsage: /whzones spawn <set|show|tp|clear>");
            return true;
        }

        return switch (args[1].toLowerCase(Locale.ROOT)) {
            case "set", "here" -> {
                Player player = requirePlayer(sender);
                if (player == null) yield true;
                Location location = player.getLocation().getBlock().getLocation().add(0.5D, 0.0D, 0.5D);
                location.setYaw(player.getLocation().getYaw());
                location.setPitch(player.getLocation().getPitch());
                plugin.saveConfiguredSpawn(location);
                sender.sendMessage("§a[Walhalla] Spawn de jugadores guardado en §f"
                        + location.getWorld().getName() + " §7("
                        + location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ() + "§7)");
                yield true;
            }
            case "show", "info" -> {
                Location spawn = plugin.getConfiguredSpawn();
                if (spawn == null || spawn.getWorld() == null) {
                    sender.sendMessage("§e[Walhalla] No hay spawn de jugadores configurado en WalhallaZones.");
                } else {
                    sender.sendMessage("§6[Walhalla] Spawn actual: §f" + spawn.getWorld().getName() + " §7("
                            + spawn.getBlockX() + ", " + spawn.getBlockY() + ", " + spawn.getBlockZ() + "§7)");
                }
                yield true;
            }
            case "tp", "teleport" -> {
                Player player = requirePlayer(sender);
                if (player == null) yield true;
                Location spawn = plugin.getConfiguredSpawn();
                if (spawn == null || spawn.getWorld() == null) {
                    sender.sendMessage("§e[Walhalla] No hay spawn configurado.");
                } else {
                    player.teleport(spawn);
                    sender.sendMessage("§a[Walhalla] Teleportado al spawn configurado.");
                }
                yield true;
            }
            case "clear" -> {
                plugin.clearConfiguredSpawn();
                sender.sendMessage("§a[Walhalla] Spawn personalizado eliminado. Vanilla/world spawn volverá a mandar.");
                yield true;
            }
            default -> {
                sender.sendMessage("§eUsage: /whzones spawn <set|show|tp|clear>");
                yield true;
            }
        };
    }

    private boolean cmdEncounters(CommandSender sender, String[] args) {
        if (!isAdmin(sender)) {
            sender.sendMessage("§cNo permission.");
            return true;
        }
        if (args.length < 2) {
            sendEncounterHelp(sender);
            return true;
        }

        return switch (args[1].toLowerCase(Locale.ROOT)) {
            case "status" -> {
                cmdEncountersStatus(sender);
                yield true;
            }
            case "enable" -> {
                encounterDirector.setEnabled(true);
                sender.sendMessage("§a[Walhalla] Encounter director enabled.");
                yield true;
            }
            case "disable" -> {
                encounterDirector.setEnabled(false);
                sender.sendMessage("§e[Walhalla] Encounter director disabled.");
                yield true;
            }
            case "reload" -> {
                plugin.reloadConfig();
                encounterDirector.reloadFromConfig();
                sender.sendMessage("§a[Walhalla] Encounter configuration reloaded.");
                yield true;
            }
            case "clear" -> {
                encounterDirector.clearEncounters(true);
                sender.sendMessage("§a[Walhalla] Active encounters cleared.");
                yield true;
            }
            case "spawn" -> cmdEncounterSpawn(sender, args);
            default -> {
                sendEncounterHelp(sender);
                yield true;
            }
        };
    }

    private boolean cmdEncounterSpawn(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cPlayer only.");
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage("§eUsage: /whzones encounters spawn <contested|dangerous|black> [count]");
            return true;
        }
        ZoneType requested = parseZoneType(args[2]);
        if (requested == null || requested == ZoneType.SAFE || requested == ZoneType.INTRAMUROS) {
            sender.sendMessage("§cUnsupported encounter zone type.");
            return true;
        }
        int count = 1;
        if (args.length >= 4) {
            try {
                count = Math.max(1, Integer.parseInt(args[3]));
            } catch (NumberFormatException ex) {
                sender.sendMessage("§cCount must be numeric.");
                return true;
            }
        }
        int spawned = encounterDirector.forceSpawn(player, requested, count);
        sender.sendMessage("§a[Walhalla] Spawned §f" + spawned + " §aencounter mobs for §f" + requested + "§a.");
        return true;
    }

    private void cmdEncountersStatus(CommandSender sender) {
        Map<ZoneType, Integer> byZone = encounterDirector.snapshotByZone();
        sender.sendMessage("§6[Walhalla] Encounter director: "
                + (encounterDirector.isEnabled() ? "§aENABLED" : "§cDISABLED"));
        sender.sendMessage("§7Active total: §f" + encounterDirector.getActiveCount());
        sender.sendMessage("§7Contested: §f" + byZone.getOrDefault(ZoneType.CONTESTED, 0)
                + " §8| §7Dangerous: §f" + byZone.getOrDefault(ZoneType.DANGEROUS, 0)
                + " §8| §7Black: §f" + byZone.getOrDefault(ZoneType.BLACK, 0));
    }

    private ZoneType parseZoneType(String raw) {
        try {
            return ZoneType.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private boolean isAdmin(CommandSender sender) {
        return sender.hasPermission("walhalla.admin") || sender.hasPermission("walhalla.admin.zones");
    }

    private Player requirePlayer(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cPlayer only.");
            return null;
        }
        return player;
    }

    private void sendHelp(CommandSender s) {
        s.sendMessage("§6/whzones where §7— Show your current zone");
        s.sendMessage("§6/whzones reload §7— Reload zone config (admin)");
        s.sendMessage("§6/whzones reset all confirm §7— Wipe all configured zones (admin)");
        s.sendMessage("§6/whzones reset city <name> §7— Delete one city and its rings/intramuros (admin)");
        s.sendMessage("§6/whzones spawn <set|show|tp|clear> §7— Manage player spawn (admin)");
        s.sendMessage("§6/whzones city create <name> <world> <x> <z> <safe> <contestedAdd> §7— create/update radial city");
        s.sendMessage("§6/whzones city createhere <name> <safe> <contestedAdd> §7— create radial city from your location");
        s.sendMessage("§6/whzones city save <name> <safe> <contestedAdd> §7— create radial city from saved center");
        s.sendMessage("§6/whzones city intramuros <name> <world> <minX> <minY> <minZ> <maxX> <maxY> <maxZ> §7— set protected core");
        s.sendMessage("§6/whzones city intramurosapply <name> §7— apply intramuros from closed perimeter or Pos1/Pos2");
        s.sendMessage("§6/whzones city wand <radial|perimeter|all> §7— get admin wands");
        s.sendMessage("§6/whzones city center|pos1|pos2|sel|preview|clear §7— admin helpers");
        s.sendMessage("§6/whzones encounters <status|enable|disable|reload|clear|spawn> §7— Encounter director");
    }

    private void sendCityHelp(CommandSender s) {
        s.sendMessage("§6/whzones city wand <radial|perimeter|all>");
        s.sendMessage("§6/whzones city center §7— save current block as radial center");
        s.sendMessage("§6/whzones city pos1 / pos2 §7— legacy cuboid fallback; primary flow uses perimeter wand");
        s.sendMessage("§6/whzones city sel §7— show current admin selection");
        s.sendMessage("§6/whzones city preview <safeRadius> <contestedAdditional>");
        s.sendMessage("§6/whzones city save <name> <safeRadius> <contestedAdditional>");
        s.sendMessage("§6/whzones city createhere <name> <safeRadius> <contestedAdditional>");
        s.sendMessage("§6/whzones city intramurosapply <name> §7— uses closed perimeter first, Pos1/Pos2 otherwise");
        s.sendMessage("§6/whzones city create <name> <world> <centerX> <centerZ> <safeRadius> <contestedAdditional>");
        s.sendMessage("§6/whzones city intramuros <name> <world> <minX> <minY> <minZ> <maxX> <maxY> <maxZ>");
        s.sendMessage("§6/whzones city list");
    }

    private void sendEncounterHelp(CommandSender s) {
        s.sendMessage("§6/whzones encounters status §7— show active encounter counts");
        s.sendMessage("§6/whzones encounters enable|disable §7— toggle encounter spawning");
        s.sendMessage("§6/whzones encounters reload §7— reload encounter config");
        s.sendMessage("§6/whzones encounters clear §7— remove active encounter mobs");
        s.sendMessage("§6/whzones encounters spawn <zoneType> [count] §7— force spawn near you");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) return List.of("where", "reload", "city", "reset", "spawn", "encounters");
        if (args.length == 2 && args[0].equalsIgnoreCase("encounters")) {
            return List.of("status", "enable", "disable", "reload", "clear", "spawn");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("city")) {
            return List.of("create", "createhere", "save", "intramuros", "intramurosapply", "wand", "center", "pos1", "pos2", "sel", "preview", "clear", "list", "delete", "reset");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("reset")) {
            return List.of("all", "city");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("spawn")) {
            return List.of("set", "show", "tp", "clear");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("city") && args[1].equalsIgnoreCase("wand")) {
            return List.of("radial", "perimeter", "intramuros", "all");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("encounters") && args[1].equalsIgnoreCase("spawn")) {
            return List.of("contested", "dangerous", "black");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("reset") && args[1].equalsIgnoreCase("all")) {
            return List.of("confirm");
        }
        if (args.length == 3 && ((args[0].equalsIgnoreCase("city") && (args[1].equalsIgnoreCase("delete") || args[1].equalsIgnoreCase("reset"))) || (args[0].equalsIgnoreCase("reset") && args[1].equalsIgnoreCase("city")))) {
            List<String> names = new ArrayList<>();
            for (Zone zone : zoneManager.getZones()) {
                if (zone.getCityName() != null && !names.contains(zone.getCityName())) names.add(zone.getCityName());
            }
            return names;
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("city")
                && (args[1].equalsIgnoreCase("create") || args[1].equalsIgnoreCase("intramuros"))) {
            List<String> worlds = new ArrayList<>();
            for (World world : Bukkit.getWorlds()) worlds.add(world.getName());
            return worlds;
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("encounters") && args[1].equalsIgnoreCase("spawn")) {
            return List.of("1", "3", "5", "10");
        }
        return List.of();
    }
}
