package walhalla.mmo.professions.gui;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.professions.crafting.CraftingRecipe;
import walhalla.mmo.professions.crafting.CraftingService;
import walhalla.mmo.professions.crafting.CraftingStation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

public final class CraftingGui implements Listener {

    private static final String TITLE_TREE = c("&0* &e&lCrafting Tree");
    private static final String TITLE_STATIONS = c("&0* &6&lStations");
    private static final String TITLE_RECIPES_PREFIX = c("&0* &f&l");
    private static final String TITLE_CONFIRM = c("&0* &a&lCraft Confirm");

    private static final int[] GRID_21 = {
        10, 11, 12, 13, 14, 15, 16,
        19, 20, 21, 22, 23, 24, 25,
        28, 29, 30, 31, 32, 33, 34
    };

    private final JavaPlugin plugin;
    private final CraftingService craftingService;

    public CraftingGui(JavaPlugin plugin, CraftingService craftingService) {
        this.plugin = plugin;
        this.craftingService = craftingService;
    }

    public void openTree(Player player) {
        TreeHolder holder = new TreeHolder();
        Inventory inv = Bukkit.createInventory(holder, 54, TITLE_TREE);
        holder.setInventory(inv);
        paint(inv);

        inv.setItem(4, button(
            Material.KNOWLEDGE_BOOK,
            "&6&lAlbion Crafting",
            List.of(
                "&7Gather -> refine -> craft -> sell.",
                "&7Use station tables in the world.",
                "&8Sneak + Right Click = vanilla table."
            )
        ));

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        Branch[] trade = {Branch.LENYADOR, Branch.MINERO, Branch.HERRERO, Branch.PESCADOR, Branch.DON_HIERBAS};
        int[] slots = {10, 12, 14, 30, 32};
        for (int i = 0; i < trade.length; i++) {
            Branch branch = trade[i];
            int unlocked = profile == null ? 1 : craftingService.unlockedTier(profile, branch);
            boolean owned = profile != null && profile.hasBranch(branch);
            List<String> lore = new ArrayList<>();
            lore.add("&7Type: &fTrade branch");
            lore.add("&7Unlocked tier: &fT" + unlocked);
            lore.add("&7Status: " + (owned ? "&aUnlocked" : "&cLocked"));
            lore.add("&8--------------------");
            lore.add(owned ? "&aClick to open branch stations" : "&cYou need this branch first");
            inv.setItem(slots[i], branchItem(branch, owned, unlocked, lore));
        }

        inv.setItem(49, button(Material.CRAFTING_TABLE, "&bOpen All Stations", List.of("&7Browse all stations available.")));
        inv.setItem(53, button(Material.BARRIER, "&cClose", List.of("&7Exit crafting menu.")));
        player.openInventory(inv);
    }

    public void openStations(Player player, Branch filter, int page) {
        StationsHolder holder = new StationsHolder(filter, page);
        Inventory inv = Bukkit.createInventory(holder, 54, TITLE_STATIONS);
        holder.setInventory(inv);
        paint(inv);

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        List<CraftingStation> stations = new ArrayList<>(craftingService.getStations().values());
        stations.sort(Comparator.comparing(CraftingStation::getId));
        if (filter != null) {
            stations.removeIf(station -> station.getBranch() != filter);
        }

        int totalPages = Math.max(1, (int) Math.ceil(stations.size() / (double) GRID_21.length));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));
        holder.page = safePage;

        inv.setItem(4, button(
            Material.SMITHING_TABLE,
            "&6Station Directory",
            List.of(
                "&7Filter: &f" + (filter == null ? "All branches" : filter.getDisplayName()),
                "&7Page: &f" + (safePage + 1) + "&7/&f" + totalPages,
                "&7Stations found: &f" + stations.size()
            )
        ));

        int from = safePage * GRID_21.length;
        int to = Math.min(stations.size(), from + GRID_21.length);
        for (int i = from; i < to; i++) {
            CraftingStation station = stations.get(i);
            int slot = GRID_21[i - from];
            boolean owned = profile != null && profile.hasBranch(station.getBranch());
            int unlocked = profile == null ? 1 : craftingService.unlockedTier(profile, station.getBranch());
            int recipeCount = craftingService.getRecipesForStation(station.getId()).size();
            int unlockedCount = profile == null
                ? 0
                : craftingService.getAccessibleRecipes(profile, station.getId()).size();

            List<String> lore = new ArrayList<>();
            lore.add("&7Branch: &f" + station.getBranch().getDisplayName());
            lore.add("&7Unlocked tier: &fT" + unlocked);
            lore.add("&7Recipes: &f" + unlockedCount + "&8/&f" + recipeCount);
            lore.add("&8--------------------");
            lore.add(owned ? "&aClick to open recipes" : "&cBranch required");

            inv.setItem(slot, button(
                stationIcon(station.getId()),
                (owned ? "&a" : "&7") + station.getDisplayName(),
                lore
            ));
            holder.slotToStation.put(slot, station.getId());
        }

        inv.setItem(45, button(Material.ARROW, "&7Back", List.of("&7Return to crafting tree.")));
        inv.setItem(48, button(Material.YELLOW_DYE, "&ePrev Page", List.of("&7Go to previous page.")));
        inv.setItem(50, button(Material.YELLOW_DYE, "&eNext Page", List.of("&7Go to next page.")));
        inv.setItem(53, button(Material.BARRIER, "&cClose", List.of("&7Exit crafting menu.")));
        player.openInventory(inv);
    }

    public void openRecipes(Player player, String stationId, int page) {
        CraftingStation station = craftingService.getStation(stationId);
        if (station == null) {
            player.sendMessage(c("&cUnknown station: &f" + stationId));
            openStations(player, null, 0);
            return;
        }

        RecipesHolder holder = new RecipesHolder(station.getId(), page);
        Inventory inv = Bukkit.createInventory(holder, 54, TITLE_RECIPES_PREFIX + station.getDisplayName());
        holder.setInventory(inv);
        paint(inv);

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        boolean owned = profile != null && profile.hasBranch(station.getBranch());
        int unlockedTier = profile == null ? 1 : craftingService.unlockedTier(profile, station.getBranch());

        List<CraftingRecipe> recipes = craftingService.getRecipesForStation(station.getId());
        recipes.sort(Comparator.comparingInt(CraftingRecipe::getTier).thenComparing(CraftingRecipe::getId));

        int totalPages = Math.max(1, (int) Math.ceil(recipes.size() / (double) GRID_21.length));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));
        holder.page = safePage;

        inv.setItem(4, button(
            stationIcon(station.getId()),
            "&f" + station.getDisplayName(),
            List.of(
                "&7Branch: &f" + station.getBranch().getDisplayName(),
                "&7Unlocked tier: &fT" + unlockedTier,
                "&7Status: " + (owned ? "&aUnlocked" : "&cLocked"),
                "&7Page: &f" + (safePage + 1) + "&7/&f" + totalPages
            )
        ));

        int from = safePage * GRID_21.length;
        int to = Math.min(recipes.size(), from + GRID_21.length);
        for (int i = from; i < to; i++) {
            CraftingRecipe recipe = recipes.get(i);
            int slot = GRID_21[i - from];
            boolean canCraft = owned && unlockedTier >= recipe.getTier();
            int maxByInputs = canCraft ? craftingService.maxCraftsByInputs(player, recipe) : 0;
            int maxByWcraft = canCraft && profile != null ? craftingService.maxCraftsByWcraft(profile, recipe) : 0;
            int craftable = Math.max(0, Math.min(maxByInputs, maxByWcraft));

            List<String> lore = new ArrayList<>();
            lore.add("&7Recipe: &f" + recipe.getId());
            lore.add("&7Tier required: &fT" + recipe.getTier());
            lore.add("&7Output: &f" + recipe.getOutputAmount() + "x " + craftingService.prettyMaterial(recipe.getOutputMaterial()));
            lore.add("&7WCRAFT cost: &f" + recipe.getWcraftCost());
            lore.add("&7Craftable now: &f" + craftable);
            lore.add("&8--------------------");
            lore.add("&7Inputs:");
            for (Map.Entry<Material, Integer> req : recipe.getInputs().entrySet()) {
                lore.add("  &8- &f" + req.getValue() + "x " + craftingService.prettyMaterial(req.getKey()));
            }
            lore.add("&8--------------------");
            lore.add(canCraft ? "&aClick to choose amount" : "&cLocked by branch/tier");

            ItemStack icon = new ItemStack(recipe.getOutputMaterial(), Math.min(64, Math.max(1, recipe.getOutputAmount())));
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(c((canCraft ? "&a" : "&7") + craftingService.prettyMaterial(recipe.getOutputMaterial())));
                meta.setLore(colorLore(lore));
                if (!canCraft) {
                    meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                }
                icon.setItemMeta(meta);
            }
            inv.setItem(slot, icon);
            holder.slotToRecipe.put(slot, recipe.getId());
        }

        inv.setItem(45, button(Material.ARROW, "&7Back", List.of("&7Return to station list.")));
        inv.setItem(48, button(Material.YELLOW_DYE, "&ePrev Page", List.of("&7Go to previous page.")));
        inv.setItem(50, button(Material.YELLOW_DYE, "&eNext Page", List.of("&7Go to next page.")));
        inv.setItem(53, button(Material.BARRIER, "&cClose", List.of("&7Exit crafting menu.")));
        player.openInventory(inv);
    }

    private void openConfirm(Player player, String stationId, int returnPage, CraftingRecipe recipe) {
        ConfirmHolder holder = new ConfirmHolder(stationId, returnPage, recipe.getId());
        Inventory inv = Bukkit.createInventory(holder, 27, TITLE_CONFIRM);
        holder.setInventory(inv);
        paint(inv);

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        int maxByInputs = craftingService.maxCraftsByInputs(player, recipe);
        int maxByWcraft = craftingService.maxCraftsByWcraft(profile, recipe);
        int maxCraftable = Math.max(0, Math.min(maxByInputs, maxByWcraft));

        List<String> lore = new ArrayList<>();
        lore.add("&7Recipe: &f" + recipe.getId());
        lore.add("&7Output: &f" + recipe.getOutputAmount() + "x " + craftingService.prettyMaterial(recipe.getOutputMaterial()));
        lore.add("&7Tier required: &fT" + recipe.getTier());
        lore.add("&7WCRAFT per craft: &f" + recipe.getWcraftCost());
        lore.add("&7Max craftable now: &f" + maxCraftable);
        lore.add("&8--------------------");
        lore.add("&7Inputs:");
        for (Map.Entry<Material, Integer> req : recipe.getInputs().entrySet()) {
            lore.add("  &8- &f" + req.getValue() + "x " + craftingService.prettyMaterial(req.getKey()));
        }
        inv.setItem(13, button(recipe.getOutputMaterial(), "&fCraft " + craftingService.prettyMaterial(recipe.getOutputMaterial()), lore));

        inv.setItem(10, amountButton("&aCraft x1", 1, maxCraftable));
        inv.setItem(11, amountButton("&aCraft x5", 5, maxCraftable));
        inv.setItem(12, amountButton("&aCraft x10", 10, maxCraftable));
        inv.setItem(14, amountButton("&aCraft x32", 32, maxCraftable));
        inv.setItem(15, amountButton("&aCraft MAX", Math.max(1, maxCraftable), maxCraftable));
        inv.setItem(16, button(Material.ARROW, "&7Back", List.of("&7Return to station recipes.")));
        player.openInventory(inv);
    }

    private ItemStack amountButton(String name, int amount, int maxCraftable) {
        List<String> lore = new ArrayList<>();
        lore.add("&7Requested amount: &f" + amount);
        lore.add("&7Max available now: &f" + maxCraftable);
        lore.add("&8--------------------");
        if (maxCraftable <= 0) {
            lore.add("&cNot craftable right now");
        } else {
            lore.add("&aClick to craft");
        }
        ItemStack item = button(Material.LIME_DYE, name, lore);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(CraftingGuiKeys.AMOUNT_KEY, CraftingGuiKeys.INT, amount);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        InventoryHolder holder = top.getHolder();
        if (!(holder instanceof BaseHolder baseHolder)) {
            return;
        }

        event.setCancelled(true);
        if (event.getClickedInventory() == null || event.getClickedInventory() != top) {
            return;
        }

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= top.getSize()) {
            return;
        }

        if (baseHolder instanceof TreeHolder) {
            if (slot == 53) {
                player.closeInventory();
                return;
            }
            if (slot == 49) {
                openStations(player, null, 0);
                return;
            }

            Branch branch = switch (slot) {
                case 10 -> Branch.LENYADOR;
                case 12 -> Branch.MINERO;
                case 14 -> Branch.HERRERO;
                case 30 -> Branch.PESCADOR;
                case 32 -> Branch.DON_HIERBAS;
                default -> null;
            };
            if (branch == null) {
                return;
            }

            PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
            if (profile == null || !profile.hasBranch(branch)) {
                player.sendMessage(c("&cYou do not have this branch unlocked."));
                return;
            }
            openStations(player, branch, 0);
            return;
        }

        if (baseHolder instanceof StationsHolder stationsHolder) {
            if (slot == 53) {
                player.closeInventory();
                return;
            }
            if (slot == 45) {
                openTree(player);
                return;
            }
            if (slot == 48) {
                openStations(player, stationsHolder.filter, stationsHolder.page - 1);
                return;
            }
            if (slot == 50) {
                openStations(player, stationsHolder.filter, stationsHolder.page + 1);
                return;
            }

            String stationId = stationsHolder.slotToStation.get(slot);
            if (stationId == null) {
                return;
            }
            CraftingStation station = craftingService.getStation(stationId);
            if (station == null) {
                return;
            }

            PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
            if (profile == null || !profile.hasBranch(station.getBranch())) {
                player.sendMessage(c("&cBranch required: &f" + station.getBranch().getDisplayName()));
                return;
            }
            openRecipes(player, stationId, 0);
            return;
        }

        if (baseHolder instanceof RecipesHolder recipesHolder) {
            if (slot == 53) {
                player.closeInventory();
                return;
            }
            if (slot == 45) {
                CraftingStation station = craftingService.getStation(recipesHolder.stationId);
                openStations(player, station == null ? null : station.getBranch(), 0);
                return;
            }
            if (slot == 48) {
                openRecipes(player, recipesHolder.stationId, recipesHolder.page - 1);
                return;
            }
            if (slot == 50) {
                openRecipes(player, recipesHolder.stationId, recipesHolder.page + 1);
                return;
            }

            String recipeId = recipesHolder.slotToRecipe.get(slot);
            if (recipeId == null) {
                return;
            }
            CraftingRecipe recipe = craftingService.findRecipe(recipeId);
            if (recipe == null) {
                return;
            }

            PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
            if (profile == null || !profile.hasBranch(recipe.getBranch())) {
                player.sendMessage(c("&cBranch required: &f" + recipe.getBranch().getDisplayName()));
                return;
            }
            if (craftingService.unlockedTier(profile, recipe.getBranch()) < recipe.getTier()) {
                player.sendMessage(c("&cTier locked for this recipe."));
                return;
            }
            openConfirm(player, recipesHolder.stationId, recipesHolder.page, recipe);
            return;
        }

        if (baseHolder instanceof ConfirmHolder confirmHolder) {
            if (slot == 16) {
                openRecipes(player, confirmHolder.stationId, confirmHolder.returnPage);
                return;
            }
            if (!(slot >= 10 && slot <= 15)) {
                return;
            }

            CraftingRecipe recipe = craftingService.findRecipe(confirmHolder.recipeId);
            if (recipe == null) {
                player.sendMessage(c("&cRecipe no longer exists."));
                openRecipes(player, confirmHolder.stationId, confirmHolder.returnPage);
                return;
            }

            ItemStack clicked = event.getCurrentItem();
            if (clicked == null) {
                return;
            }
            ItemMeta meta = clicked.getItemMeta();
            if (meta == null) {
                return;
            }
            Integer requested = meta.getPersistentDataContainer().get(CraftingGuiKeys.AMOUNT_KEY, CraftingGuiKeys.INT);
            if (requested == null) {
                return;
            }

            CraftingService.CraftResult result = craftingService.craft(player, recipe, requested);
            player.sendMessage(c((result.success() ? "&a" : "&c") + result.message()));
            plugin.getServer().getScheduler().runTask(
                plugin,
                () -> openRecipes(player, confirmHolder.stationId, confirmHolder.returnPage)
            );
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof BaseHolder) {
            event.setCancelled(true);
        }
    }

    private ItemStack branchItem(Branch branch, boolean owned, int unlocked, List<String> lore) {
        Material icon = switch (branch) {
            case LENYADOR -> Material.IRON_AXE;
            case MINERO -> Material.IRON_PICKAXE;
            case HERRERO -> Material.ANVIL;
            case PESCADOR -> Material.FISHING_ROD;
            case DON_HIERBAS -> Material.WHEAT;
            default -> Material.CHEST;
        };
        return button(icon, (owned ? "&a" : "&7") + branch.getDisplayName() + " &8(T" + unlocked + ")", lore);
    }

    private Material stationIcon(String stationId) {
        return switch (stationId.toLowerCase(Locale.ROOT)) {
            case "forge" -> Material.SMITHING_TABLE;
            case "sawmill" -> Material.STRIPPED_OAK_LOG;
            case "smelter" -> Material.BLAST_FURNACE;
            case "alchemy" -> Material.BREWING_STAND;
            case "kitchen" -> Material.SMOKER;
            default -> Material.CRAFTING_TABLE;
        };
    }

    private ItemStack button(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(c(name));
            meta.setLore(colorLore(lore));
            item.setItemMeta(meta);
        }
        return item;
    }

    private List<String> colorLore(List<String> lore) {
        return lore.stream().map(CraftingGui::c).collect(Collectors.toList());
    }

    private void paint(Inventory inv) {
        ItemStack fill = button(Material.BLACK_STAINED_GLASS_PANE, "&0 ", List.of());
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, fill);
        }
    }

    private static String c(String text) {
        return text.replace('&', '\u00A7');
    }

    private abstract static class BaseHolder implements InventoryHolder {
        private Inventory inventory;

        void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class TreeHolder extends BaseHolder {
    }

    private static final class StationsHolder extends BaseHolder {
        private final Branch filter;
        private int page;
        private final Map<Integer, String> slotToStation = new LinkedHashMap<>();

        private StationsHolder(Branch filter, int page) {
            this.filter = filter;
            this.page = page;
        }
    }

    private static final class RecipesHolder extends BaseHolder {
        private final String stationId;
        private int page;
        private final Map<Integer, String> slotToRecipe = new LinkedHashMap<>();

        private RecipesHolder(String stationId, int page) {
            this.stationId = stationId;
            this.page = page;
        }
    }

    private static final class ConfirmHolder extends BaseHolder {
        private final String stationId;
        private final int returnPage;
        private final String recipeId;

        private ConfirmHolder(String stationId, int returnPage, String recipeId) {
            this.stationId = stationId;
            this.returnPage = returnPage;
            this.recipeId = recipeId;
        }
    }
}
