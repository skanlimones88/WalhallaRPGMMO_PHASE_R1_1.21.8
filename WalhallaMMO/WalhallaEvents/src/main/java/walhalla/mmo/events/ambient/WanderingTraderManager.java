package walhalla.mmo.events.ambient;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * "Mercader de Walhalla" — wandering trader ambient event.
 *
 * <p>Every N minutes, if ≥ 1 player is online, picks a random player, spawns a
 * named cartographer villager on safe ground within 40-80 blocks, gives it
 * 3 custom Walhalla-themed merchant recipes, tags it with a persistent data
 * flag, and auto-despawns the entity after the configured lifespan.
 *
 * <p>If the trader is killed before despawn, it drops an Emerald Block and
 * broadcasts its demise.
 */
public final class WanderingTraderManager implements Listener {

    private static final int MIN_RADIUS = 40;
    private static final int MAX_RADIUS = 80;
    private static final int SAFE_SPOT_ATTEMPTS = 20;

    private final Plugin plugin;
    private final AmbientEventsConfig config;
    private final NamespacedKey traderKey;
    private final Random rng = new Random();

    /** UUIDs of spawned traders — used to cancel despawn task if already dead. */
    private final ConcurrentMap<UUID, Integer> despawnTasks = new ConcurrentHashMap<>();

    private int schedulerTaskId = -1;

    public WanderingTraderManager(Plugin plugin, AmbientEventsConfig config) {
        this.plugin = plugin;
        this.config = config;
        this.traderKey = new NamespacedKey("walhalla", "trader");
    }

    public void start() {
        long periodTicks = (long) config.getTraderIntervalMinutes() * 60L * 20L;
        schedulerTaskId = Bukkit.getScheduler().runTaskTimer(plugin, this::trySpawnTrader, periodTicks, periodTicks).getTaskId();
    }

    public void stop() {
        if (schedulerTaskId != -1) {
            Bukkit.getScheduler().cancelTask(schedulerTaskId);
            schedulerTaskId = -1;
        }
        for (Integer id : despawnTasks.values()) {
            Bukkit.getScheduler().cancelTask(id);
        }
        despawnTasks.clear();
    }

    public NamespacedKey getTraderKey() { return traderKey; }

    // ── Spawn ──────────────────────────────────────────────────────────────────

    private void trySpawnTrader() {
        List<? extends Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        if (online.isEmpty()) return;

        Player anchor = online.get(rng.nextInt(online.size()));
        World world = anchor.getWorld();
        if (world == null) return;

        Location spawnAt = findSafeSpot(world, anchor.getLocation());
        if (spawnAt == null) return;

        Villager villager = world.spawn(spawnAt, Villager.class, v -> {
            v.setProfession(Villager.Profession.CARTOGRAPHER);
            v.setVillagerLevel(5);
            v.setRemoveWhenFarAway(false);
            v.setAware(true);
            v.setAI(true);
            v.setPersistent(true);
            v.customName(Component.text("Mercader de Walhalla", NamedTextColor.GOLD));
            v.setCustomNameVisible(true);

            PersistentDataContainer pdc = v.getPersistentDataContainer();
            pdc.set(traderKey, PersistentDataType.BYTE, (byte) 1);

            v.setRecipes(buildRecipes());
        });

        // Broadcast appearance
        Component msg = Component.text("§6Un §eMercader de Walhalla §6ha aparecido cerca de §e" + anchor.getName());
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendActionBar(msg);
        }

        scheduleDespawn(villager);
    }

    private List<MerchantRecipe> buildRecipes() {
        List<MerchantRecipe> out = new ArrayList<>(3);

        // 8 emerald -> 1 enchanted golden apple
        MerchantRecipe r1 = new MerchantRecipe(new ItemStack(Material.ENCHANTED_GOLDEN_APPLE, 1), 0, Integer.MAX_VALUE, false);
        r1.addIngredient(new ItemStack(Material.EMERALD, 8));
        out.add(r1);

        // 16 emerald -> 1 totem of undying
        MerchantRecipe r2 = new MerchantRecipe(new ItemStack(Material.TOTEM_OF_UNDYING, 1), 0, Integer.MAX_VALUE, false);
        r2.addIngredient(new ItemStack(Material.EMERALD, 16));
        out.add(r2);

        // 32 emerald -> 1 netherite scrap
        MerchantRecipe r3 = new MerchantRecipe(new ItemStack(Material.NETHERITE_SCRAP, 1), 0, Integer.MAX_VALUE, false);
        r3.addIngredient(new ItemStack(Material.EMERALD, 32));
        out.add(r3);

        return out;
    }

    private Location findSafeSpot(World world, Location from) {
        for (int attempt = 0; attempt < SAFE_SPOT_ATTEMPTS; attempt++) {
            double angle = rng.nextDouble() * Math.PI * 2.0;
            double dist  = MIN_RADIUS + rng.nextDouble() * (MAX_RADIUS - MIN_RADIUS);
            int x = (int) (from.getX() + Math.cos(angle) * dist);
            int z = (int) (from.getZ() + Math.sin(angle) * dist);
            int y = world.getHighestBlockYAt(x, z);
            if (y <= world.getMinHeight() + 1) continue;

            Block ground = world.getBlockAt(x, y, z);
            Block above  = world.getBlockAt(x, y + 1, z);
            Material g = ground.getType();
            if (g == Material.LAVA || g == Material.FIRE || g == Material.MAGMA_BLOCK) continue;
            if (!ground.getType().isSolid()) continue;
            if (above.getType() != Material.AIR && above.getType() != Material.CAVE_AIR && above.getType() != Material.SNOW) continue;
            return new Location(world, x + 0.5, y + 1, z + 0.5);
        }
        return null;
    }

    private void scheduleDespawn(Villager villager) {
        long lifespanTicks = (long) config.getTraderLifespanMinutes() * 60L * 20L;
        UUID id = villager.getUniqueId();

        int taskId = new BukkitRunnable() {
            @Override
            public void run() {
                despawnTasks.remove(id);
                if (!villager.isValid() || villager.isDead()) return;
                PersistentDataContainer pdc = villager.getPersistentDataContainer();
                if (!pdc.has(traderKey, PersistentDataType.BYTE)) return;

                villager.getWorld().spawnParticle(
                    org.bukkit.Particle.CLOUD,
                    villager.getLocation().add(0, 1, 0),
                    20, 0.5, 0.5, 0.5, 0.02);
                villager.remove();
            }
        }.runTaskLater(plugin, lifespanTicks).getTaskId();

        despawnTasks.put(id, taskId);
    }

    // ── Death handler ──────────────────────────────────────────────────────────

    @EventHandler
    public void onTraderDeath(EntityDeathEvent event) {
        if (event.getEntityType() != EntityType.VILLAGER) return;
        if (!(event.getEntity() instanceof Villager villager)) return;

        PersistentDataContainer pdc = villager.getPersistentDataContainer();
        if (!pdc.has(traderKey, PersistentDataType.BYTE)) return;

        // Cancel pending despawn
        Integer pendingTask = despawnTasks.remove(villager.getUniqueId());
        if (pendingTask != null) Bukkit.getScheduler().cancelTask(pendingTask);

        // Special drop
        event.getDrops().clear();
        event.getDrops().add(new ItemStack(Material.EMERALD_BLOCK, 1));
        event.setDroppedExp(0);

        Component msg = Component.text("§c¡El §eMercader de Walhalla §cha caído! Un bloque de esmeralda yace en su lugar.");
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendMessage(msg);
        }
    }
}
