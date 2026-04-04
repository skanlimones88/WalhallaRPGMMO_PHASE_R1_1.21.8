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
    private static final Component TITLE_MAIN = LEGACY.deserialize("§0✦ §a§lMercado de Don Hierbas");
    private static final Component TITLE_INGREDIENTS = LEGACY.deserialize("§0✦ §2§lIngredientes botánicos");
    private static final Component TITLE_POTIONS = LEGACY.deserialize("§0✦ §d§lPociones preparadas");
    private static final Component TITLE_CONFIRM = LEGACY.deserialize("§0✦ §a§lConfirmar compra");
    private static final Component TITLE_SELL = LEGACY.deserialize("§0✦ §e§lTasación botánica");
    private static final Component TITLE_SELL_SELECT = LEGACY.deserialize("§0✦ §6§lCesta botánica");
    private static final Component TITLE_SELL_CONFIRM = LEGACY.deserialize("§0✦ §e§lConfirmar venta");
    private static final int[] DISPLAY_TO_STORAGE = buildDisplayOrder();

    private final JavaPlugin plugin;
    private final HerbalistShopService service;
    private final Map<UUID, HerbalistSellSelection> selections = new HashMap<>();

    public HerbalistGui(JavaPlugin plugin, HerbalistShopService service) {
        this.plugin = plugin;
        this.service = service;
    }

    public void openMain(Player player) {
        Gui gui = Gui.gui().title(TITLE_MAIN).rows(5).disableAllInteractions().create();
        paintTheme(gui, 5, DyeColor.GREEN, DyeColor.BLACK);

        long balance = WalhallaAPI.get().getEconomy().getWcoin(player);
        List<String> lore = new ArrayList<>();
        lore.add("§7Mercado especializado en reagentes, hierbas y pociones listas para usar.");
        lore.add("§7Saldo actual: §6" + balance + " WCOIN");
        lore.add("§8────────────────────");
        lore.add(service.canUseShop(player)
            ? "§aAutorizado para comerciar con el boticario."
            : "§cNo perteneces a la rama Don de Hierbas.");
        lore.add("§7Compra ingredientes y pociones, y vende tus materiales botánicos sin riesgo.");
        gui.setItem(4, new GuiItem(wrap(Material.MOSS_BLOCK, "§a§lPuesto de Don Hierbas", lore)));

        gui.setItem(11, new GuiItem(buildIngredientsEntry(), e -> openIngredients((Player) e.getWhoClicked())));
        gui.setItem(15, new GuiItem(buildPotionsEntry(), e -> openPotions((Player) e.getWhoClicked())));
        gui.setItem(21, new GuiItem(buildSellHeldEntry(player), e -> openSellHeldConfirm((Player) e.getWhoClicked())));
        gui.setItem(23, new GuiItem(buildSellSelectionEntry(player), e -> openSellSelection((Player) e.getWhoClicked())));
        gui.setItem(40, new GuiItem(MenuUtilExt.button(Material.BARRIER, "§cCerrar", "§7Salir del mercado botánico."), e -> e.getWhoClicked().closeInventory()));
        gui.open(player);
    }

    public void clearSelection(Player player) {
        selections.remove(player.getUniqueId());
    }

    private void openIngredients(Player player) {
        Gui gui = Gui.gui().title(TITLE_INGREDIENTS).rows(4).disableAllInteractions().create();
        paintTheme(gui, 4, DyeColor.GREEN, DyeColor.BLACK);
        int[] slots = {10,11,12,13,14,15,16};
        List<Material> materials = service.getBuyableMaterials();
        for (int i = 0; i < materials.size() && i < slots.length; i++) {
            Material material = materials.get(i);
            gui.setItem(slots[i], new GuiItem(buildMaterialForSale(player, material), e -> openBuyMaterialConfirm((Player)e.getWhoClicked(), material)));
        }
        gui.setItem(31, new GuiItem(MenuUtilExt.button(Material.ARROW, "§7← Volver", "§7Regresar al mercado de Don Hierbas."), e -> openMain((Player)e.getWhoClicked())));
        gui.open(player);
    }

    private void openBuyMaterialConfirm(Player player, Material material) {
        Gui gui = Gui.gui().title(TITLE_CONFIRM).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.LIME, DyeColor.BLACK);
        gui.setItem(13, new GuiItem(buildMaterialForSale(player, material)));
        gui.setItem(11, new GuiItem(MenuUtilExt.button(Material.LIME_DYE, "§aConfirmar compra", "§7Se descontarán los WCOIN indicados."), e -> {
            Player p = (Player)e.getWhoClicked();
            HerbalistShopService.PurchaseResult result = service.purchaseMaterial(p, material);
            p.closeInventory();
            p.sendMessage(result.message());
        }));
        gui.setItem(15, new GuiItem(MenuUtilExt.button(Material.RED_DYE, "§cCancelar", "§7Volver al catálogo de ingredientes."), e -> openIngredients((Player)e.getWhoClicked())));
        gui.open(player);
    }

    private void openPotions(Player player) {
        Gui gui = Gui.gui().title(TITLE_POTIONS).rows(4).disableAllInteractions().create();
        paintTheme(gui, 4, DyeColor.PURPLE, DyeColor.BLACK);
        int[] slots = {10,11,12,13,14,15,16};
        List<HerbalistShopConfig.PotionProduct> potions = service.getPotionProducts();
        for (int i = 0; i < potions.size() && i < slots.length; i++) {
            HerbalistShopConfig.PotionProduct product = potions.get(i);
            gui.setItem(slots[i], new GuiItem(buildPotionForSale(player, product), e -> openBuyPotionConfirm((Player)e.getWhoClicked(), product)));
        }
        gui.setItem(31, new GuiItem(MenuUtilExt.button(Material.ARROW, "§7← Volver", "§7Regresar al mercado de Don Hierbas."), e -> openMain((Player)e.getWhoClicked())));
        gui.open(player);
    }

    private void openBuyPotionConfirm(Player player, HerbalistShopConfig.PotionProduct product) {
        Gui gui = Gui.gui().title(TITLE_CONFIRM).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.LIME, DyeColor.BLACK);
        gui.setItem(13, new GuiItem(buildPotionForSale(player, product)));
        gui.setItem(11, new GuiItem(MenuUtilExt.button(Material.LIME_DYE, "§aComprar poción", "§7Se descontarán los WCOIN indicados."), e -> {
            Player p = (Player)e.getWhoClicked();
            HerbalistShopService.PurchaseResult result = service.purchasePotion(p, product);
            p.closeInventory();
            p.sendMessage(result.message());
        }));
        gui.setItem(15, new GuiItem(MenuUtilExt.button(Material.RED_DYE, "§cCancelar", "§7Volver al catálogo de pociones."), e -> openPotions((Player)e.getWhoClicked())));
        gui.open(player);
    }

    private void openSellHeldConfirm(Player player) {
        HerbalistSaleQuote quote = service.quoteHeldItem(player);
        Gui gui = Gui.gui().title(TITLE_SELL).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.YELLOW, DyeColor.BLACK);
        gui.setItem(13, new GuiItem(buildQuoteItem(quote, Material.HONEY_BOTTLE, "§eTasación del ingrediente en mano")));
        gui.setItem(11, new GuiItem(MenuUtilExt.button(Material.LIME_DYE, "§aVender objeto en mano", quote.sellable() ? "§7Cobrarás §6" + quote.totalWcoin() + " WCOIN" : "§7No se puede vender."), e -> {
            Player p = (Player)e.getWhoClicked();
            HerbalistShopService.SaleResult result = service.sellHeldItem(p);
            p.closeInventory();
            p.sendMessage(result.message());
        }));
        gui.setItem(15, new GuiItem(MenuUtilExt.button(Material.RED_DYE, "§cVolver", "§7Regresar al mercado de Don Hierbas."), e -> openMain((Player)e.getWhoClicked())));
        gui.open(player);
    }

    private void openSellSelection(Player player) {
        Gui gui = Gui.gui().title(TITLE_SELL_SELECT).rows(6).disableAllInteractions().create();
        paintTheme(gui, 6, DyeColor.YELLOW, DyeColor.BLACK);

        HerbalistSellSelection selection = selection(player);
        HerbalistSaleQuote quote = service.quoteSelected(player, selection.slots());

        gui.setItem(4, new GuiItem(buildSellCartOverview(player, selection, quote)));
        gui.setItem(45, new GuiItem(MenuUtilExt.button(Material.ARROW, "§7← Volver", "§7Regresar al mercado de Don Hierbas."), e -> openMain((Player)e.getWhoClicked())));
        gui.setItem(49, new GuiItem(MenuUtilExt.button(Material.LIME_DYE, "§aRevisar y vender cesta",
            quote.sellable() ? "§7Total actual: §6" + quote.totalWcoin() + " WCOIN" : "§7Marca los ingredientes que quieres vender.",
            "§8Solo se venderán los objetos seleccionados."), e -> openSellSelectionConfirm((Player)e.getWhoClicked())));
        gui.setItem(53, new GuiItem(MenuUtilExt.button(Material.BARRIER, "§cVaciar selección", "§7Quitar todos los ingredientes marcados."), e -> {
            selection((Player)e.getWhoClicked()).clear();
            openSellSelection((Player)e.getWhoClicked());
        }));

        for (int displayIndex = 0; displayIndex < DISPLAY_TO_STORAGE.length; displayIndex++) {
            int storageIndex = DISPLAY_TO_STORAGE[displayIndex];
            int guiSlot = 9 + displayIndex;
            ItemStack item = player.getInventory().getStorageContents()[storageIndex];
            gui.setItem(guiSlot, new GuiItem(buildSelectableInventoryItem(player, storageIndex, item, selection), e -> {
                Player who = (Player)e.getWhoClicked();
                if (item == null || item.getType().isAir()) return;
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
        gui.setItem(13, new GuiItem(buildQuoteItem(quote, Material.BUNDLE, "§6Resumen de la cesta")));
        gui.setItem(11, new GuiItem(MenuUtilExt.button(Material.LIME_DYE, "§aConfirmar venta",
            quote.sellable() ? "§7Cobrarás §6" + quote.totalWcoin() + " WCOIN" : "§7La cesta no contiene ingredientes vendibles.",
            "§8Solo se retirarán los ítems marcados."), e -> {
            Player p = (Player)e.getWhoClicked();
            HerbalistShopService.SaleResult result = service.sellSelected(p, selection(p).slots());
            if (result.success()) selection(p).clear();
            p.closeInventory();
            p.sendMessage(result.message());
        }));
        gui.setItem(15, new GuiItem(MenuUtilExt.button(Material.RED_DYE, "§cCancelar", "§7Volver a la cesta botánica."), e -> openSellSelection((Player)e.getWhoClicked())));
        gui.open(player);
    }

    private HerbalistSellSelection selection(Player player) {
        return selections.computeIfAbsent(player.getUniqueId(), uuid -> new HerbalistSellSelection());
    }

    private ItemStack buildIngredientsEntry() {
        List<String> lore = new ArrayList<>();
        lore.add("§7Ingredientes útiles para alquimia y preparación de tónicos.");
        lore.add("§7Catálogo actual: §f" + service.getBuyableMaterials().size() + " materiales");
        lore.add("§8────────────────────");
        lore.add("§aClick para abrir");
        return wrap(Material.FERN, "§2§lIngredientes", lore);
    }

    private ItemStack buildPotionsEntry() {
        List<String> lore = new ArrayList<>();
        lore.add("§7Pociones listas para usar en combate o exploración.");
        lore.add("§7Recetario actual: §f" + service.getPotionProducts().size() + " preparados");
        lore.add("§8────────────────────");
        lore.add("§aClick para abrir");
        return wrap(Material.POTION, "§d§lPociones preparadas", lore);
    }

    private ItemStack buildMaterialForSale(Player player, Material material) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        List<String> lore = new ArrayList<>();
        lore.add("§7Material botánico o reactivo alquímico.");
        lore.add("§8────────────────────");
        lore.add("§6Precio: §f" + service.getBuyPrice(material) + " WCOIN");
        lore.add("§7Saldo: §f" + WalhallaAPI.get().getEconomy().getWcoin(player) + " WCOIN");
        lore.add(service.canUseShop(player) ? "§aClick para comprar" : "§cRequiere pertenecer a Don de Hierbas");
        if (meta != null) {
            meta.setDisplayName("§a" + HerbalistShopService.prettyMaterial(material));
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack buildPotionForSale(Player player, HerbalistShopConfig.PotionProduct product) {
        ItemStack item = service.createPotionItem(product);
        ItemMeta meta = item.getItemMeta();
        List<String> lore = meta != null && meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.add("§7Saldo: §f" + WalhallaAPI.get().getEconomy().getWcoin(player) + " WCOIN");
        lore.add(service.canUseShop(player) ? "§aClick para comprar" : "§cRequiere pertenecer a Don de Hierbas");
        if (meta != null) {
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack buildSellHeldEntry(Player player) {
        HerbalistSaleQuote quote = service.quoteHeldItem(player);
        List<String> lore = new ArrayList<>();
        lore.add("§7Vende el ingrediente que llevas en la mano principal.");
        lore.add("§7Objeto actual: §f" + resolveDisplayName(player.getInventory().getItemInMainHand()));
        lore.add("§8────────────────────");
        lore.add(quote.sellable() ? "§6Tasación: §f" + quote.totalWcoin() + " WCOIN" : quote.reason());
        lore.add("§aClick para abrir");
        return wrap(Material.HONEY_BOTTLE, "§eVender objeto en mano", lore);
    }

    private ItemStack buildSellSelectionEntry(Player player) {
        HerbalistSellSelection selection = selection(player);
        HerbalistSaleQuote quote = service.quoteSelected(player, selection.slots());
        List<String> lore = new ArrayList<>();
        lore.add("§7Marca solo los ingredientes que quieras vender.");
        lore.add("§7Objetos marcados: §f" + selection.count());
        lore.add("§8────────────────────");
        lore.add(quote.sellable() ? "§6Total actual: §f" + quote.totalWcoin() + " WCOIN" : "§7Marca ingredientes compatibles para ver tasación.");
        lore.add("§aClick para abrir");
        return wrap(Material.BUNDLE, "§6Venta manual por cesta", lore);
    }

    private ItemStack buildSellCartOverview(Player player, HerbalistSellSelection selection, HerbalistSaleQuote quote) {
        List<String> lore = new ArrayList<>();
        lore.add("§7Jugador: §f" + player.getName());
        lore.add("§7Slots marcados: §f" + selection.count());
        lore.add("§8────────────────────");
        lore.add(quote.sellable() ? quote.description() : quote.reason());
        lore.add("§6Valor actual: §f" + quote.totalWcoin() + " WCOIN");
        lore.add("§8Solo los ingredientes configurados serán aceptados.");
        return wrap(Material.CHEST, "§6§lResumen de la cesta", lore);
    }

    private ItemStack buildSelectableInventoryItem(Player player, int storageIndex, ItemStack item, HerbalistSellSelection selection) {
        if (item == null || item.getType().isAir()) {
            return MenuUtilExt.button(Material.GRAY_STAINED_GLASS_PANE, "§8Vacío", "§7No hay objeto en este slot.");
        }
        ItemStack display = item.clone();
        ItemMeta meta = display.getItemMeta();
        List<String> lore = meta != null && meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        HerbalistSaleQuote quote = service.quoteItem(item);
        lore.add("§8────────────────────");
        lore.add("§7Slot: §f" + storageIndex);
        lore.add(quote.sellable() ? "§6Valor: §f" + quote.totalWcoin() + " WCOIN" : quote.reason());
        lore.add(selection.isSelected(storageIndex) ? "§a✔ Marcado para vender" : "§eClick para marcar / desmarcar");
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
        lore.add("§8────────────────────");
        lore.add(quote.sellable() ? quote.description() : quote.reason());
        lore.add("§6Total: §f" + quote.totalWcoin() + " WCOIN");
        lore.add("§7Cantidad: §f" + quote.totalItems());
        if (meta != null) {
            meta.setDisplayName(title);
            meta.setLore(lore);
            display.setItemMeta(meta);
        }
        return display;
    }

    private void paintTheme(Gui gui, int rows, DyeColor accent, DyeColor border) {
        GuiItem black = new GuiItem(MenuUtilExt.glass(border, "§0 "));
        for (int i = 0; i < rows * 9; i++) gui.setItem(i, black);
        for (int col = 0; col < 9; col++) {
            GuiItem frame = new GuiItem(MenuUtilExt.glass(col % 2 == 0 ? accent : border, "§0 "));
            gui.setItem(col, frame);
            gui.setItem((rows - 1) * 9 + col, frame);
        }
    }

    private static ItemStack wrap(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static String resolveDisplayName(ItemStack item) {
        if (item == null || item.getType().isAir()) return "Vacío";
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) return meta.getDisplayName();
        return HerbalistShopService.prettyMaterial(item.getType());
    }

    private static int[] buildDisplayOrder() {
        int[] order = new int[36];
        int idx = 0;
        for (int row = 2; row >= 0; row--) {
            int base = row * 9;
            for (int col = 0; col < 9; col++) order[idx++] = base + col;
        }
        for (int col = 0; col < 9; col++) order[idx++] = 27 + col;
        return order;
    }
}
