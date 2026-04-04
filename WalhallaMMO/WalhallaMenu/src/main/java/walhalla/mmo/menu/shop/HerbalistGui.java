package walhalla.mmo.menu.shop;

import dev.triumphteam.gui.guis.Gui;
import dev.triumphteam.gui.guis.GuiItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.WalhallaAPI;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class HerbalistGui {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();
    private static final Component TITLE_MAIN = LEGACY.deserialize("\u00A70\u2726 \u00A7a\u00A7lMercado de Don Hierbas");
    private static final Component TITLE_INGREDIENTS = LEGACY.deserialize("\u00A70\u2726 \u00A72\u00A7lIngredientes botanicos");
    private static final Component TITLE_POTIONS = LEGACY.deserialize("\u00A70\u2726 \u00A7d\u00A7lPociones preparadas");
    private static final Component TITLE_CONFIRM = LEGACY.deserialize("\u00A70\u2726 \u00A7a\u00A7lConfirmar compra");
    private static final Component TITLE_SELL = LEGACY.deserialize("\u00A70\u2726 \u00A7e\u00A7lTasacion botanica");
    private static final Component TITLE_SELL_SELECT = LEGACY.deserialize("\u00A70\u2726 \u00A76\u00A7lCesta botanica");
    private static final Component TITLE_SELL_CONFIRM = LEGACY.deserialize("\u00A70\u2726 \u00A7e\u00A7lConfirmar venta");
    private static final int[] DISPLAY_TO_STORAGE = buildDisplayOrder();

    private final JavaPlugin plugin;
    private final HerbalistShopService service;
    private final Map<UUID, HerbalistSellSelection> selections = new HashMap<>();

    public HerbalistGui(JavaPlugin plugin, HerbalistShopService service) {
        this.plugin = plugin;
        this.service = service;
    }

    public void openMain(Player player, String profileId) {
        service.activateProfile(player, profileId);
        openMain(player);
    }

    public void openMain(Player player) {
        Gui gui = Gui.gui().title(TITLE_MAIN).rows(5).disableAllInteractions().create();
        paintTheme(gui, 5, DyeColor.GREEN, DyeColor.BLACK);

        long balance = WalhallaAPI.get().getEconomy().getWcoin(player);
        List<String> lore = new ArrayList<>();
        lore.add("\u00A77Mercado especializado en reagentes, hierbas y pociones listas para usar.");
        lore.add("\u00A77Saldo actual: \u00A76" + balance + " WCOIN");
        lore.add("\u00A78--------------------");
        lore.add("\u00A77Perfil de vendedor: \u00A7f" + service.getActiveProfileLabel(player));
        lore.add(service.canUseShop(player)
            ? "\u00A7aAutorizado para comerciar con el boticario."
            : "\u00A7cNo perteneces a la rama Don de Hierbas.");
        lore.add("\u00A77Compra ingredientes y pociones, y vende materiales botanicos sin riesgo.");
        gui.setItem(4, new GuiItem(wrap(Material.MOSS_BLOCK, "\u00A7a\u00A7lPuesto de Don Hierbas", lore)));

        gui.setItem(11, new GuiItem(buildIngredientsEntry(player), e -> openIngredients((Player) e.getWhoClicked())));
        gui.setItem(15, new GuiItem(buildPotionsEntry(player), e -> openPotions((Player) e.getWhoClicked())));
        gui.setItem(21, new GuiItem(buildSellHeldEntry(player), e -> openSellHeldConfirm((Player) e.getWhoClicked())));
        gui.setItem(23, new GuiItem(buildSellSelectionEntry(player), e -> openSellSelection((Player) e.getWhoClicked())));
        gui.setItem(40, new GuiItem(MenuUtilExt.button(Material.BARRIER, "\u00A7cCerrar", "\u00A77Salir del mercado botanico."),
            e -> e.getWhoClicked().closeInventory()));
        gui.open(player);
    }

    public void clearSelection(Player player) {
        if (player != null) {
            selections.remove(player.getUniqueId());
            service.clearSession(player);
        }
    }

    private void openIngredients(Player player) {
        Gui gui = Gui.gui().title(TITLE_INGREDIENTS).rows(4).disableAllInteractions().create();
        paintTheme(gui, 4, DyeColor.GREEN, DyeColor.BLACK);
        int[] slots = {10, 11, 12, 13, 14, 15, 16};
        List<Material> materials = service.getBuyableMaterials(player);
        for (int i = 0; i < materials.size() && i < slots.length; i++) {
            Material material = materials.get(i);
            gui.setItem(slots[i], new GuiItem(buildMaterialForSale(player, material),
                e -> openBuyMaterialConfirm((Player) e.getWhoClicked(), material)));
        }
        gui.setItem(31, new GuiItem(MenuUtilExt.button(Material.ARROW, "\u00A77\u2190 Volver", "\u00A77Regresar al mercado de Don Hierbas."),
            e -> openMain((Player) e.getWhoClicked())));
        gui.open(player);
    }

    private void openBuyMaterialConfirm(Player player, Material material) {
        Gui gui = Gui.gui().title(TITLE_CONFIRM).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.LIME, DyeColor.BLACK);
        gui.setItem(13, new GuiItem(buildMaterialForSale(player, material)));
        gui.setItem(11, new GuiItem(MenuUtilExt.button(Material.LIME_DYE, "\u00A7aConfirmar compra", "\u00A77Se descontaran los WCOIN indicados."),
            e -> {
                Player p = (Player) e.getWhoClicked();
                HerbalistShopService.PurchaseResult result = service.purchaseMaterial(p, material);
                p.closeInventory();
                p.sendMessage(result.message());
            }));
        gui.setItem(15, new GuiItem(MenuUtilExt.button(Material.RED_DYE, "\u00A7cCancelar", "\u00A77Volver al catalogo de ingredientes."),
            e -> openIngredients((Player) e.getWhoClicked())));
        gui.open(player);
    }

    private void openPotions(Player player) {
        Gui gui = Gui.gui().title(TITLE_POTIONS).rows(4).disableAllInteractions().create();
        paintTheme(gui, 4, DyeColor.PURPLE, DyeColor.BLACK);
        int[] slots = {10, 11, 12, 13, 14, 15, 16};
        List<HerbalistShopConfig.PotionProduct> potions = service.getPotionProducts(player);
        for (int i = 0; i < potions.size() && i < slots.length; i++) {
            HerbalistShopConfig.PotionProduct product = potions.get(i);
            gui.setItem(slots[i], new GuiItem(buildPotionForSale(player, product),
                e -> openBuyPotionConfirm((Player) e.getWhoClicked(), product)));
        }
        gui.setItem(31, new GuiItem(MenuUtilExt.button(Material.ARROW, "\u00A77\u2190 Volver", "\u00A77Regresar al mercado de Don Hierbas."),
            e -> openMain((Player) e.getWhoClicked())));
        gui.open(player);
    }

    private void openBuyPotionConfirm(Player player, HerbalistShopConfig.PotionProduct product) {
        Gui gui = Gui.gui().title(TITLE_CONFIRM).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.LIME, DyeColor.BLACK);
        gui.setItem(13, new GuiItem(buildPotionForSale(player, product)));
        gui.setItem(11, new GuiItem(MenuUtilExt.button(Material.LIME_DYE, "\u00A7aComprar pocion", "\u00A77Se descontaran los WCOIN indicados."),
            e -> {
                Player p = (Player) e.getWhoClicked();
                HerbalistShopService.PurchaseResult result = service.purchasePotion(p, product);
                p.closeInventory();
                p.sendMessage(result.message());
            }));
        gui.setItem(15, new GuiItem(MenuUtilExt.button(Material.RED_DYE, "\u00A7cCancelar", "\u00A77Volver al catalogo de pociones."),
            e -> openPotions((Player) e.getWhoClicked())));
        gui.open(player);
    }

    private void openSellHeldConfirm(Player player) {
        HerbalistSaleQuote quote = service.quoteHeldItem(player);
        Gui gui = Gui.gui().title(TITLE_SELL).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.YELLOW, DyeColor.BLACK);
        gui.setItem(13, new GuiItem(buildQuoteItem(quote, Material.HONEY_BOTTLE, "\u00A7eTasacion del ingrediente en mano")));
        gui.setItem(11, new GuiItem(MenuUtilExt.button(Material.LIME_DYE, "\u00A7aVender objeto en mano",
            quote.sellable() ? "\u00A77Cobraras \u00A76" + quote.totalWcoin() + " WCOIN" : "\u00A77No se puede vender."),
            e -> {
                Player p = (Player) e.getWhoClicked();
                HerbalistShopService.SaleResult result = service.sellHeldItem(p);
                p.closeInventory();
                p.sendMessage(result.message());
            }));
        gui.setItem(15, new GuiItem(MenuUtilExt.button(Material.RED_DYE, "\u00A7cVolver", "\u00A77Regresar al mercado de Don Hierbas."),
            e -> openMain((Player) e.getWhoClicked())));
        gui.open(player);
    }

    private void openSellSelection(Player player) {
        Gui gui = Gui.gui().title(TITLE_SELL_SELECT).rows(6).disableAllInteractions().create();
        paintTheme(gui, 6, DyeColor.YELLOW, DyeColor.BLACK);

        HerbalistSellSelection selection = selection(player);
        HerbalistSaleQuote quote = service.quoteSelected(player, selection.slots());

        gui.setItem(4, new GuiItem(buildSellCartOverview(player, selection, quote)));
        gui.setItem(45, new GuiItem(MenuUtilExt.button(Material.ARROW, "\u00A77\u2190 Volver", "\u00A77Regresar al mercado de Don Hierbas."),
            e -> openMain((Player) e.getWhoClicked())));
        gui.setItem(49, new GuiItem(MenuUtilExt.button(Material.LIME_DYE, "\u00A7aRevisar y vender cesta",
            quote.sellable() ? "\u00A77Total actual: \u00A76" + quote.totalWcoin() + " WCOIN"
                : "\u00A77Marca los ingredientes que quieres vender.",
            "\u00A78Solo se venderan los objetos seleccionados."),
            e -> openSellSelectionConfirm((Player) e.getWhoClicked())));
        gui.setItem(53, new GuiItem(MenuUtilExt.button(Material.BARRIER, "\u00A7cVaciar seleccion", "\u00A77Quitar todos los ingredientes marcados."),
            e -> {
                selection((Player) e.getWhoClicked()).clear();
                openSellSelection((Player) e.getWhoClicked());
            }));

        for (int displayIndex = 0; displayIndex < DISPLAY_TO_STORAGE.length; displayIndex++) {
            int storageIndex = DISPLAY_TO_STORAGE[displayIndex];
            int guiSlot = 9 + displayIndex;
            ItemStack item = player.getInventory().getStorageContents()[storageIndex];
            gui.setItem(guiSlot, new GuiItem(buildSelectableInventoryItem(player, storageIndex, item, selection), e -> {
                Player who = (Player) e.getWhoClicked();
                if (item == null || item.getType().isAir()) {
                    return;
                }
                selection(who).toggle(storageIndex);
                openSellSelection(who);
            }));
        }
        gui.open(player);
    }

    private void openSellSelectionConfirm(Player player) {
        HerbalistSellSelection selection = selection(player);
        HerbalistSaleQuote quote = service.quoteSelected(player, selection.slots());
        Gui gui = Gui.gui().title(TITLE_SELL_CONFIRM).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.ORANGE, DyeColor.BLACK);
        gui.setItem(13, new GuiItem(buildQuoteItem(quote, Material.BUNDLE, "\u00A76Resumen de la cesta")));
        gui.setItem(11, new GuiItem(MenuUtilExt.button(Material.LIME_DYE, "\u00A7aConfirmar venta",
            quote.sellable() ? "\u00A77Cobraras \u00A76" + quote.totalWcoin() + " WCOIN"
                : "\u00A77La cesta no contiene ingredientes vendibles.",
            "\u00A78Solo se retiraran los items marcados."),
            e -> {
                Player p = (Player) e.getWhoClicked();
                HerbalistShopService.SaleResult result = service.sellSelected(p, selection(p).slots());
                if (result.success()) {
                    selection(p).clear();
                }
                p.closeInventory();
                p.sendMessage(result.message());
            }));
        gui.setItem(15, new GuiItem(MenuUtilExt.button(Material.RED_DYE, "\u00A7cCancelar", "\u00A77Volver a la cesta botanica."),
            e -> openSellSelection((Player) e.getWhoClicked())));
        gui.open(player);
    }

    private HerbalistSellSelection selection(Player player) {
        return selections.computeIfAbsent(player.getUniqueId(), uuid -> new HerbalistSellSelection());
    }

    private ItemStack buildIngredientsEntry(Player player) {
        List<String> lore = new ArrayList<>();
        lore.add("\u00A77Ingredientes utiles para alquimia y preparacion de tonicos.");
        lore.add("\u00A77Catalogo actual: \u00A7f" + service.getBuyableMaterials(player).size() + " materiales");
        lore.add("\u00A78--------------------");
        lore.add("\u00A7aClick para abrir");
        return wrap(Material.FERN, "\u00A72\u00A7lIngredientes", lore);
    }

    private ItemStack buildPotionsEntry(Player player) {
        List<String> lore = new ArrayList<>();
        lore.add("\u00A77Pociones listas para usar en combate o exploracion.");
        lore.add("\u00A77Recetario actual: \u00A7f" + service.getPotionProducts(player).size() + " preparados");
        lore.add("\u00A78--------------------");
        lore.add("\u00A7aClick para abrir");
        return wrap(Material.POTION, "\u00A7d\u00A7lPociones preparadas", lore);
    }

    private ItemStack buildMaterialForSale(Player player, Material material) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        List<String> lore = new ArrayList<>();
        lore.add("\u00A77Material botanico o reactivo alquimico.");
        lore.add("\u00A78--------------------");
        lore.add("\u00A76Precio: \u00A7f" + service.getBuyPrice(material) + " WCOIN");
        lore.add("\u00A77Saldo: \u00A7f" + WalhallaAPI.get().getEconomy().getWcoin(player) + " WCOIN");
        lore.add(service.canUseShop(player) ? "\u00A7aClick para comprar" : "\u00A7cRequiere pertenecer a Don de Hierbas");
        if (meta != null) {
            meta.setDisplayName("\u00A7a" + HerbalistShopService.prettyMaterial(material));
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack buildPotionForSale(Player player, HerbalistShopConfig.PotionProduct product) {
        ItemStack item = service.createPotionItem(product);
        ItemMeta meta = item.getItemMeta();
        List<String> lore = meta != null && meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.add("\u00A77Saldo: \u00A7f" + WalhallaAPI.get().getEconomy().getWcoin(player) + " WCOIN");
        lore.add(service.canUseShop(player) ? "\u00A7aClick para comprar" : "\u00A7cRequiere pertenecer a Don de Hierbas");
        if (meta != null) {
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack buildSellHeldEntry(Player player) {
        HerbalistSaleQuote quote = service.quoteHeldItem(player);
        List<String> lore = new ArrayList<>();
        lore.add("\u00A77Vende el ingrediente que llevas en la mano principal.");
        lore.add("\u00A77Objeto actual: \u00A7f" + resolveDisplayName(player.getInventory().getItemInMainHand()));
        lore.add("\u00A78--------------------");
        lore.add(quote.sellable() ? "\u00A76Tasacion: \u00A7f" + quote.totalWcoin() + " WCOIN" : quote.reason());
        lore.add("\u00A7aClick para abrir");
        return wrap(Material.HONEY_BOTTLE, "\u00A7eVender objeto en mano", lore);
    }

    private ItemStack buildSellSelectionEntry(Player player) {
        HerbalistSellSelection selection = selection(player);
        HerbalistSaleQuote quote = service.quoteSelected(player, selection.slots());
        List<String> lore = new ArrayList<>();
        lore.add("\u00A77Marca solo los ingredientes que quieras vender.");
        lore.add("\u00A77Objetos marcados: \u00A7f" + selection.count());
        lore.add("\u00A78--------------------");
        lore.add(quote.sellable()
            ? "\u00A76Total actual: \u00A7f" + quote.totalWcoin() + " WCOIN"
            : "\u00A77Marca ingredientes compatibles para ver tasacion.");
        lore.add("\u00A7aClick para abrir");
        return wrap(Material.BUNDLE, "\u00A76Venta manual por cesta", lore);
    }

    private ItemStack buildSellCartOverview(Player player, HerbalistSellSelection selection, HerbalistSaleQuote quote) {
        List<String> lore = new ArrayList<>();
        lore.add("\u00A77Jugador: \u00A7f" + player.getName());
        lore.add("\u00A77Slots marcados: \u00A7f" + selection.count());
        lore.add("\u00A78--------------------");
        lore.add(quote.sellable() ? quote.description() : quote.reason());
        lore.add("\u00A76Valor actual: \u00A7f" + quote.totalWcoin() + " WCOIN");
        lore.add("\u00A78Solo los ingredientes configurados seran aceptados.");
        return wrap(Material.CHEST, "\u00A76\u00A7lResumen de la cesta", lore);
    }

    private ItemStack buildSelectableInventoryItem(Player player, int storageIndex, ItemStack item, HerbalistSellSelection selection) {
        if (item == null || item.getType().isAir()) {
            return MenuUtilExt.button(Material.GRAY_STAINED_GLASS_PANE, "\u00A78Vacio", "\u00A77No hay objeto en este slot.");
        }
        ItemStack display = item.clone();
        ItemMeta meta = display.getItemMeta();
        List<String> lore = meta != null && meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        HerbalistSaleQuote quote = service.quoteItem(item);
        lore.add("\u00A78--------------------");
        lore.add("\u00A77Slot: \u00A7f" + storageIndex);
        lore.add(quote.sellable() ? "\u00A76Valor: \u00A7f" + quote.totalWcoin() + " WCOIN" : quote.reason());
        lore.add(selection.isSelected(storageIndex) ? "\u00A7a\u2714 Marcado para vender" : "\u00A7eClick para marcar / desmarcar");
        if (meta != null) {
            meta.setLore(lore);
            display.setItemMeta(meta);
        }
        return display;
    }

    private ItemStack buildQuoteItem(HerbalistSaleQuote quote, Material fallback, String title) {
        ItemStack display = quote.exampleItem() != null ? quote.exampleItem().clone() : new ItemStack(fallback);
        ItemMeta meta = display.getItemMeta();
        List<String> lore = meta != null && meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.add("\u00A78--------------------");
        lore.add(quote.sellable() ? quote.description() : quote.reason());
        lore.add("\u00A76Total: \u00A7f" + quote.totalWcoin() + " WCOIN");
        lore.add("\u00A77Cantidad: \u00A7f" + quote.totalItems());
        if (meta != null) {
            meta.setDisplayName(title);
            meta.setLore(lore);
            display.setItemMeta(meta);
        }
        return display;
    }

    private void paintTheme(Gui gui, int rows, DyeColor accent, DyeColor border) {
        GuiItem black = new GuiItem(MenuUtilExt.glass(border, "\u00A70 "));
        for (int i = 0; i < rows * 9; i++) {
            gui.setItem(i, black);
        }
        for (int col = 0; col < 9; col++) {
            GuiItem frame = new GuiItem(MenuUtilExt.glass(col % 2 == 0 ? accent : border, "\u00A70 "));
            gui.setItem(col, frame);
            gui.setItem((rows - 1) * 9 + col, frame);
        }
    }

    private static ItemStack wrap(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static String resolveDisplayName(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return "Vacio";
        }
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            return meta.getDisplayName();
        }
        return HerbalistShopService.prettyMaterial(item.getType());
    }

    private static int[] buildDisplayOrder() {
        int[] order = new int[36];
        int idx = 0;
        for (int row = 2; row >= 0; row--) {
            int base = row * 9;
            for (int col = 0; col < 9; col++) {
                order[idx++] = base + col;
            }
        }
        for (int col = 0; col < 9; col++) {
            order[idx++] = 27 + col;
        }
        return order;
    }
}
