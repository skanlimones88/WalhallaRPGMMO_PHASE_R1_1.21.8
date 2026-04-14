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
import walhalla.mmo.core.api.i18n.GameplayI18n;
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
        Inventory inv = Bukkit.createInventory(holder, 54, titleTree(player));
        holder.setInventory(inv);
        paint(inv);

        inv.setItem(4, button(
            Material.KNOWLEDGE_BOOK,
            tr(player, "&6&lAlbion Crafting", "&6&lCrafteo Albion", "&6&lCraft Albion"),
            List.of(
                tr(player, "&7Gather -> refine -> craft -> sell.", "&7Recolecta -> refina -> craftea -> vende.", "&7Recolte -> affine -> craft -> vends."),
                tr(player, "&7Use station tables in the world.", "&7Usa las mesas de estacion del mundo.", "&7Utilise les tables de station dans le monde."),
                tr(player, "&8Sneak + Right Click = vanilla table.", "&8Agacharse + clic derecho = mesa vanilla.", "&8Sneak + clic droit = table vanilla.")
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
            lore.add(tr(player, "&7Type: &fTrade branch", "&7Tipo: &fRama de comercio", "&7Type: &fBranche de commerce"));
            lore.add(tr(player, "&7Unlocked tier: &fT", "&7Tier desbloqueado: &fT", "&7Tier debloque: &fT") + unlocked);
            lore.add(tr(player, "&7Status: ", "&7Estado: ", "&7Statut: ") + (owned
                ? tr(player, "&aUnlocked", "&aDesbloqueada", "&aDebloquee")
                : tr(player, "&cLocked", "&cBloqueada", "&cVerrouillee")));
            lore.add("&8--------------------");
            lore.add(owned
                ? tr(player, "&aClick to open branch stations", "&aClic para abrir estaciones de rama", "&aClique pour ouvrir les stations de branche")
                : tr(player, "&cYou need this branch first", "&cNecesitas esta rama primero", "&cTu as besoin de cette branche d'abord"));
            inv.setItem(slots[i], branchItem(branch, owned, unlocked, lore));
        }

        inv.setItem(49, button(
            Material.CRAFTING_TABLE,
            tr(player, "&bOpen All Stations", "&bAbrir todas las estaciones", "&bOuvrir toutes les stations"),
            List.of(tr(player, "&7Browse all stations available.", "&7Explora todas las estaciones disponibles.", "&7Parcourir toutes les stations disponibles."))
        ));
        inv.setItem(53, button(
            Material.BARRIER,
            tr(player, "&cClose", "&cCerrar", "&cFermer"),
            List.of(tr(player, "&7Exit crafting menu.", "&7Salir del menu de crafteo.", "&7Quitter le menu de craft."))
        ));
        player.openInventory(inv);
    }

    public void openStations(Player player, Branch filter, int page) {
        StationsHolder holder = new StationsHolder(filter, page);
        Inventory inv = Bukkit.createInventory(holder, 54, titleStations(player));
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
            tr(player, "&6Station Directory", "&6Directorio de estaciones", "&6Repertoire des stations"),
            List.of(
                tr(player, "&7Filter: &f", "&7Filtro: &f", "&7Filtre: &f")
                    + (filter == null ? tr(player, "All branches", "Todas las ramas", "Toutes les branches") : filter.getDisplayName()),
                tr(player, "&7Page: &f", "&7Pagina: &f", "&7Page: &f") + (safePage + 1) + "&7/&f" + totalPages,
                tr(player, "&7Stations found: &f", "&7Estaciones encontradas: &f", "&7Stations trouvees: &f") + stations.size()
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
            lore.add(tr(player, "&7Branch: &f", "&7Rama: &f", "&7Branche: &f") + station.getBranch().getDisplayName());
            lore.add(tr(player, "&7Unlocked tier: &fT", "&7Tier desbloqueado: &fT", "&7Tier debloque: &fT") + unlocked);
            lore.add(tr(player, "&7Recipes: &f", "&7Recetas: &f", "&7Recettes: &f") + unlockedCount + "&8/&f" + recipeCount);
            lore.add("&8--------------------");
            lore.add(owned
                ? tr(player, "&aClick to open recipes", "&aClic para abrir recetas", "&aClique pour ouvrir les recettes")
                : tr(player, "&cBranch required", "&cRama requerida", "&cBranche requise"));

            inv.setItem(slot, button(
                stationIcon(station.getId()),
                (owned ? "&a" : "&7") + station.getDisplayName(),
                lore
            ));
            holder.slotToStation.put(slot, station.getId());
        }

        inv.setItem(45, button(Material.ARROW,
            tr(player, "&7Back", "&7Atras", "&7Retour"),
            List.of(tr(player, "&7Return to crafting tree.", "&7Volver al arbol de crafteo.", "&7Retourner a l'arbre de craft."))
        ));
        inv.setItem(48, button(Material.YELLOW_DYE,
            tr(player, "&ePrev Page", "&ePagina anterior", "&ePage precedente"),
            List.of(tr(player, "&7Go to previous page.", "&7Ir a la pagina anterior.", "&7Aller a la page precedente."))
        ));
        inv.setItem(50, button(Material.YELLOW_DYE,
            tr(player, "&eNext Page", "&ePagina siguiente", "&ePage suivante"),
            List.of(tr(player, "&7Go to next page.", "&7Ir a la pagina siguiente.", "&7Aller a la page suivante."))
        ));
        inv.setItem(53, button(Material.BARRIER,
            tr(player, "&cClose", "&cCerrar", "&cFermer"),
            List.of(tr(player, "&7Exit crafting menu.", "&7Salir del menu de crafteo.", "&7Quitter le menu de craft."))
        ));
        player.openInventory(inv);
    }

    public void openRecipes(Player player, String stationId, int page) {
        CraftingStation station = craftingService.getStation(stationId);
        if (station == null) {
            player.sendMessage(c(tr(player, "&cUnknown station: &f", "&cEstacion desconocida: &f", "&cStation inconnue: &f") + stationId));
            openStations(player, null, 0);
            return;
        }

        RecipesHolder holder = new RecipesHolder(station.getId(), page);
        Inventory inv = Bukkit.createInventory(holder, 54, titleRecipes(player, station.getDisplayName()));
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
                tr(player, "&7Branch: &f", "&7Rama: &f", "&7Branche: &f") + station.getBranch().getDisplayName(),
                tr(player, "&7Unlocked tier: &fT", "&7Tier desbloqueado: &fT", "&7Tier debloque: &fT") + unlockedTier,
                tr(player, "&7Status: ", "&7Estado: ", "&7Statut: ") + (owned
                    ? tr(player, "&aUnlocked", "&aDesbloqueada", "&aDebloquee")
                    : tr(player, "&cLocked", "&cBloqueada", "&cVerrouillee")),
                tr(player, "&7Page: &f", "&7Pagina: &f", "&7Page: &f") + (safePage + 1) + "&7/&f" + totalPages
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
            lore.add(tr(player, "&7Recipe: &f", "&7Receta: &f", "&7Recette: &f") + recipe.getId());
            lore.add(tr(player, "&7Tier required: &fT", "&7Tier requerido: &fT", "&7Tier requis: &fT") + recipe.getTier());
            lore.add(tr(player, "&7Output: &f", "&7Resultado: &f", "&7Resultat: &f") + recipe.getOutputAmount() + "x " + craftingService.prettyMaterial(recipe.getOutputMaterial()));
            lore.add(tr(player, "&7WCRAFT cost: &f", "&7Costo WCRAFT: &f", "&7Cout WCRAFT: &f") + recipe.getWcraftCost());
            lore.add(tr(player, "&7Craftable now: &f", "&7Fabricable ahora: &f", "&7Craftable maintenant: &f") + craftable);
            lore.add("&8--------------------");
            lore.add(tr(player, "&7Inputs:", "&7Materiales:", "&7Materiaux:"));
            for (Map.Entry<Material, Integer> req : recipe.getInputs().entrySet()) {
                lore.add("  &8- &f" + req.getValue() + "x " + craftingService.prettyMaterial(req.getKey()));
            }
            lore.add("&8--------------------");
            lore.add(canCraft
                ? tr(player, "&aClick to choose amount", "&aClic para elegir cantidad", "&aClique pour choisir la quantite")
                : tr(player, "&cLocked by branch/tier", "&cBloqueada por rama/tier", "&cVerrouillee par branche/tier"));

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

        inv.setItem(45, button(Material.ARROW,
            tr(player, "&7Back", "&7Atras", "&7Retour"),
            List.of(tr(player, "&7Return to station list.", "&7Volver a lista de estaciones.", "&7Retourner a la liste des stations."))
        ));
        inv.setItem(48, button(Material.YELLOW_DYE,
            tr(player, "&ePrev Page", "&ePagina anterior", "&ePage precedente"),
            List.of(tr(player, "&7Go to previous page.", "&7Ir a la pagina anterior.", "&7Aller a la page precedente."))
        ));
        inv.setItem(50, button(Material.YELLOW_DYE,
            tr(player, "&eNext Page", "&ePagina siguiente", "&ePage suivante"),
            List.of(tr(player, "&7Go to next page.", "&7Ir a la pagina siguiente.", "&7Aller a la page suivante."))
        ));
        inv.setItem(53, button(Material.BARRIER,
            tr(player, "&cClose", "&cCerrar", "&cFermer"),
            List.of(tr(player, "&7Exit crafting menu.", "&7Salir del menu de crafteo.", "&7Quitter le menu de craft."))
        ));
        player.openInventory(inv);
    }

    private void openConfirm(Player player, String stationId, int returnPage, CraftingRecipe recipe) {
        ConfirmHolder holder = new ConfirmHolder(stationId, returnPage, recipe.getId());
        Inventory inv = Bukkit.createInventory(holder, 27, titleConfirm(player));
        holder.setInventory(inv);
        paint(inv);

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        int maxByInputs = craftingService.maxCraftsByInputs(player, recipe);
        int maxByWcraft = craftingService.maxCraftsByWcraft(profile, recipe);
        int maxCraftable = Math.max(0, Math.min(maxByInputs, maxByWcraft));

        List<String> lore = new ArrayList<>();
        lore.add(tr(player, "&7Recipe: &f", "&7Receta: &f", "&7Recette: &f") + recipe.getId());
        lore.add(tr(player, "&7Output: &f", "&7Resultado: &f", "&7Resultat: &f") + recipe.getOutputAmount() + "x " + craftingService.prettyMaterial(recipe.getOutputMaterial()));
        lore.add(tr(player, "&7Tier required: &fT", "&7Tier requerido: &fT", "&7Tier requis: &fT") + recipe.getTier());
        lore.add(tr(player, "&7WCRAFT per craft: &f", "&7WCRAFT por craft: &f", "&7WCRAFT par craft: &f") + recipe.getWcraftCost());
        lore.add(tr(player, "&7Max craftable now: &f", "&7Maximo fabricable ahora: &f", "&7Maximum craftable maintenant: &f") + maxCraftable);
        lore.add("&8--------------------");
        lore.add(tr(player, "&7Inputs:", "&7Materiales:", "&7Materiaux:"));
        for (Map.Entry<Material, Integer> req : recipe.getInputs().entrySet()) {
            lore.add("  &8- &f" + req.getValue() + "x " + craftingService.prettyMaterial(req.getKey()));
        }
        inv.setItem(13, button(recipe.getOutputMaterial(),
            tr(player, "&fCraft ", "&fCraftear ", "&fCrafter ") + craftingService.prettyMaterial(recipe.getOutputMaterial()),
            lore
        ));

        inv.setItem(10, amountButton(player, tr(player, "&aCraft x1", "&aCraftear x1", "&aCrafter x1"), 1, maxCraftable));
        inv.setItem(11, amountButton(player, tr(player, "&aCraft x5", "&aCraftear x5", "&aCrafter x5"), 5, maxCraftable));
        inv.setItem(12, amountButton(player, tr(player, "&aCraft x10", "&aCraftear x10", "&aCrafter x10"), 10, maxCraftable));
        inv.setItem(14, amountButton(player, tr(player, "&aCraft x32", "&aCraftear x32", "&aCrafter x32"), 32, maxCraftable));
        inv.setItem(15, amountButton(player, tr(player, "&aCraft MAX", "&aCraftear MAX", "&aCrafter MAX"), Math.max(1, maxCraftable), maxCraftable));
        inv.setItem(16, button(Material.ARROW,
            tr(player, "&7Back", "&7Atras", "&7Retour"),
            List.of(tr(player, "&7Return to station recipes.", "&7Volver a recetas de estacion.", "&7Retourner aux recettes de station."))
        ));
        player.openInventory(inv);
    }

    private ItemStack amountButton(Player player, String name, int amount, int maxCraftable) {
        List<String> lore = new ArrayList<>();
        lore.add(tr(player, "&7Requested amount: &f", "&7Cantidad solicitada: &f", "&7Quantite demandee: &f") + amount);
        lore.add(tr(player, "&7Max available now: &f", "&7Max disponible ahora: &f", "&7Max disponible maintenant: &f") + maxCraftable);
        lore.add("&8--------------------");
        if (maxCraftable <= 0) {
            lore.add(tr(player, "&cNot craftable right now", "&cNo se puede craftear ahora", "&cImpossible a crafter maintenant"));
        } else {
            lore.add(tr(player, "&aClick to craft", "&aClic para craftear", "&aClique pour crafter"));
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
                player.sendMessage(c(tr(
                    player,
                    "&cYou do not have this branch unlocked.",
                    "&cNo tienes esta rama desbloqueada.",
                    "&cTu n'as pas cette branche debloquee."
                )));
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
                player.sendMessage(c(tr(player, "&cBranch required: &f", "&cRama requerida: &f", "&cBranche requise: &f") + station.getBranch().getDisplayName()));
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
                player.sendMessage(c(tr(player, "&cBranch required: &f", "&cRama requerida: &f", "&cBranche requise: &f") + recipe.getBranch().getDisplayName()));
                return;
            }
            if (craftingService.unlockedTier(profile, recipe.getBranch()) < recipe.getTier()) {
                player.sendMessage(c(tr(
                    player,
                    "&cTier locked for this recipe.",
                    "&cTier bloqueado para esta receta.",
                    "&cTier verrouille pour cette recette."
                )));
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
                player.sendMessage(c(tr(
                    player,
                    "&cRecipe no longer exists.",
                    "&cLa receta ya no existe.",
                    "&cLa recette n'existe plus."
                )));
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

    private String titleTree(Player player) {
        return c(tr(player, "&0* &e&lCrafting Tree", "&0* &e&lArbol de Crafteo", "&0* &e&lArbre de Craft"));
    }

    private String titleStations(Player player) {
        return c(tr(player, "&0* &6&lStations", "&0* &6&lEstaciones", "&0* &6&lStations"));
    }

    private String titleRecipes(Player player, String stationDisplayName) {
        return c(tr(player, "&0* &f&l", "&0* &f&l", "&0* &f&l") + stationDisplayName);
    }

    private String titleConfirm(Player player) {
        return c(tr(player, "&0* &a&lCraft Confirm", "&0* &a&lConfirmar Crafteo", "&0* &a&lConfirmer Craft"));
    }

    private String tr(Player player, String en, String es, String fr) {
        String lang = GameplayI18n.languageFor(player);
        return switch (lang) {
            case "es" -> es;
            case "fr" -> fr;
            default -> en;
        };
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
