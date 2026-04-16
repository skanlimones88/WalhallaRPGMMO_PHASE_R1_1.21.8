package walhalla.mmo.dungeons;

import org.bukkit.event.EventPriority;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.dungeons.model.DungeonSession;
import walhalla.mmo.zones.api.ZoneType;

public class DungeonListener implements Listener {

    private final JavaPlugin plugin;
    private final DungeonManager dungeonManager;
    private final KeyDropManager keyDropManager;
    private final DungeonPortalManager portalManager;
    private final Type2StaticDungeonManager staticDungeonManager;
    private final Type3TowerManager towerManager;

    public DungeonListener(
        JavaPlugin plugin,
        DungeonManager dungeonManager,
        KeyDropManager keyDropManager,
        DungeonPortalManager portalManager,
        Type2StaticDungeonManager staticDungeonManager,
        Type3TowerManager towerManager
    ) {
        this.plugin = plugin;
        this.dungeonManager = dungeonManager;
        this.keyDropManager = keyDropManager;
        this.portalManager = portalManager;
        this.staticDungeonManager = staticDungeonManager;
        this.towerManager = towerManager;
    }

    /** Remove player from their active session when they disconnect. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        dungeonManager.removePlayerFromSession(event.getPlayer().getUniqueId());
        portalManager.clearPlayerState(event.getPlayer().getUniqueId());
        if (staticDungeonManager != null) {
            staticDungeonManager.clearPlayerState(event.getPlayer().getUniqueId());
        }
        if (towerManager != null) {
            towerManager.clearPlayerState(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        plugin.getServer().getScheduler().runTask(plugin, () -> dungeonManager.enforceInstanceIsolation(event.getPlayer()));
    }

    /** Chance to drop a dungeon key from elite mobs. */
    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof org.bukkit.entity.LivingEntity le)) return;
        dungeonManager.handleEncounterMobDeath(le);
        if (staticDungeonManager != null) {
            staticDungeonManager.handleEntityDeath(le);
        }
        if (towerManager != null) {
            towerManager.handleEntityDeath(le);
        }
        ItemStack key = keyDropManager.tryDropKey(le);
        if (key != null) event.getDrops().add(key);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerDamage(EntityDamageEvent event) {
        if (towerManager == null) return;
        if (!(event.getEntity() instanceof Player player)) return;
        if (towerManager.handlePotentialLethalDamage(player, event.getFinalDamage())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerInteractAtEntity(PlayerInteractAtEntityEvent event) {
        if (towerManager == null) return;
        if (towerManager.handleCorpseInteract(event.getPlayer(), event.getRightClicked())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (towerManager == null) return;
        if (towerManager.handleExitMenuClick(event)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (towerManager == null) return;
        towerManager.handleExitMenuClose(event);
    }

    /**
     * Keep instance worlds deterministic: block natural/ambient spawns and
     * remove unexpected custom entities that are not tracked by dungeon sessions.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (!dungeonManager.isDungeonInstanceWorld(event.getLocation().getWorld())) {
            return;
        }

        CreatureSpawnEvent.SpawnReason reason = event.getSpawnReason();
        boolean allowedReason = reason == CreatureSpawnEvent.SpawnReason.CUSTOM
            || reason == CreatureSpawnEvent.SpawnReason.COMMAND
            || reason == CreatureSpawnEvent.SpawnReason.SPAWNER_EGG;
        if (!allowedReason) {
            event.setCancelled(true);
            return;
        }

        org.bukkit.entity.LivingEntity entity = event.getEntity();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!entity.isValid() || entity.isDead()) return;
            if (dungeonManager.isTrackedDungeonEntity(entity.getUniqueId())) return;
            if (entity.getScoreboardTags().contains("walhalla_dungeon_mob")) return;
            if (entity.getScoreboardTags().contains("walhalla_dungeon_boss")) return;
            entity.remove();
        });
    }

    /** Clicking on portal structure triggers dungeon entry. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (dungeonManager.enforceInstanceIsolation(event.getPlayer())) {
            event.setCancelled(true);
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_BLOCK
            && action != Action.RIGHT_CLICK_AIR
            && action != Action.LEFT_CLICK_BLOCK
            && action != Action.LEFT_CLICK_AIR) {
            return;
        }
        if (towerManager != null && towerManager.handlePlayerInteract(event)) {
            event.setCancelled(true);
            return;
        }
        if (portalManager.handleInteract(event.getPlayer(), event.getClickedBlock())) {
            event.setCancelled(true);
        }
    }

    /** Lightweight actionbar hint near portal entrances. */
    @EventHandler(ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (event.getTo() == null) {
            return;
        }
        if (event.getFrom().getBlockX() == event.getTo().getBlockX()
            && event.getFrom().getBlockY() == event.getTo().getBlockY()
            && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) {
            return;
        }
        if (dungeonManager.enforceInstanceIsolation(event.getPlayer())) {
            return;
        }
        portalManager.handleProximityHint(event.getPlayer());
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        if (staticDungeonManager != null) {
            staticDungeonManager.handlePlayerRelocation(event.getPlayer());
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> dungeonManager.enforceInstanceIsolation(event.getPlayer()));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (staticDungeonManager == null) return;
        boolean cancel = staticDungeonManager.handleBlockPlace(event.getPlayer(), event.getBlockPlaced(), event.getBlockReplacedState().getBlock());
        if (cancel) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (staticDungeonManager == null) return;
        boolean cancel = staticDungeonManager.handleBlockBreak(event.getPlayer(), event.getBlock());
        if (cancel) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (staticDungeonManager == null) return;
        staticDungeonManager.filterExplosion(event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (staticDungeonManager == null) return;
        staticDungeonManager.filterExplosion(event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        if (staticDungeonManager == null) return;
        if (staticDungeonManager.handleEntityChangeBlock(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        if (towerManager != null && towerManager.handleDropItem(event)) {
            event.setCancelled(true);
            return;
        }
        if (staticDungeonManager == null) return;
        staticDungeonManager.trackDroppedItem(event.getPlayer(), event.getItemDrop());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerVsPlayer(EntityDamageByEntityEvent event) {
        if (staticDungeonManager == null) return;
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = resolveDamager(event.getDamager());
        if (attacker == null) return;
        if (staticDungeonManager.shouldBlockPvp(attacker, victim)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();

        // Static dungeons (Type 2/3): always keep inventory
        if (staticDungeonManager != null && staticDungeonManager.shouldKeepInventoryOnDeath(victim)) {
            event.setKeepInventory(true);
            event.setKeepLevel(true);
            event.setDroppedExp(0);
            event.getDrops().clear();
            return;
        }

        // Open-world dungeon sessions (Type 1): zone-based death rules
        DungeonSession session = dungeonManager.getSessionOf(victim.getUniqueId());
        if (session == null) return;

        ZoneType zone = session.getOriginZone();
        if (zone == null || zone == ZoneType.SAFE || zone == ZoneType.INTRAMUROS) {
            // Safe zone: no loss
            event.setKeepInventory(true);
            event.setKeepLevel(true);
            event.setDroppedExp(0);
            event.getDrops().clear();
        } else if (zone == ZoneType.CONTESTED) {
            // Contested: durability loss only, no drops
            event.setKeepInventory(true);
            event.setKeepLevel(true);
            event.setDroppedExp(0);
            event.getDrops().clear();
            applyDurabilityLoss(victim, zone.getDurabilityLossOnDeath());
        }
        // DANGEROUS / BLACK: vanilla death (drops + durability) — no override needed
    }

    private void applyDurabilityLoss(Player player, double fraction) {
        if (fraction <= 0) return;
        for (ItemStack item : player.getInventory().getArmorContents()) {
            applyDurabilityToItem(item, fraction);
        }
        applyDurabilityToItem(player.getInventory().getItemInMainHand(), fraction);
        applyDurabilityToItem(player.getInventory().getItemInOffHand(), fraction);
    }

    private void applyDurabilityToItem(ItemStack item, double fraction) {
        if (item == null || item.getType().isAir()) return;
        short max = item.getType().getMaxDurability();
        if (max <= 0) return;
        if (!(item.getItemMeta() instanceof Damageable meta)) return;
        int newDamage = Math.min(max - 1, meta.getDamage() + (int) (max * fraction));
        meta.setDamage(newDamage);
        item.setItemMeta(meta);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        if (staticDungeonManager != null) {
            staticDungeonManager.clearPlayerState(event.getPlayer().getUniqueId());
        }
        if (towerManager != null) {
            towerManager.clearPlayerState(event.getPlayer().getUniqueId());
        }
    }

    private Player resolveDamager(org.bukkit.entity.Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player player) {
            return player;
        }
        return null;
    }
}
