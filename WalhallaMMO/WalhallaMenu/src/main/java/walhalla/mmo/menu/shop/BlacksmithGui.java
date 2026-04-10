package walhalla.mmo.menu.shop;

import dev.triumphteam.gui.guis.Gui;
import dev.triumphteam.gui.guis.GuiItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.weapons.WalhallaWeaponsPlugin;
import walhalla.mmo.weapons.model.WeaponDefinition;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class BlacksmithGui {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();
    private static final Component TITLE_MAIN = LEGACY.deserialize("§0✦ §6§lForja del Guerrero");
    private static final Component TITLE_SWORDS = LEGACY.deserialize("§0✦ §f§lEspadas del Herrero");
    private static final Component TITLE_AXES = LEGACY.deserialize("§0✦ §6§lHachas del Herrero");
    private static final Component TITLE_HAMMERS = LEGACY.deserialize("§0✦ §7§lMartillos del Herrero");
    private static final Component TITLE_BUY = LEGACY.deserialize("§0✦ §a§lConfirmar compra");
    private static final Component TITLE_SELL = LEGACY.deserialize("§0✦ §e§lTasación del Herrero");
    private static final Component TITLE_SELL_SELECT = LEGACY.deserialize("§0✦ §e§lCesta del Herrero");
    private static final Component TITLE_SELL_CONFIRM = LEGACY.deserialize("§0✦ §6§lConfirmar venta seleccionada");
    private static final Component TITLE_REPAIR_ALL = LEGACY.deserialize("§0✦ §b§lReparar equipo");
    private static final Component TITLE_REPAIR_PIECES = LEGACY.deserialize("§0✦ §3§lReparación por pieza");
    private static final Component TITLE_REPAIR_ONE = LEGACY.deserialize("§0✦ §b§lConfirmar reparación");

    private static final int[] DISPLAY_TO_STORAGE = buildDisplayOrder();
    private static final int[] PIECE_LIST_SLOTS = {
        10, 11, 12, 13, 14, 15, 16,
        19, 20, 21, 22, 23, 24, 25,
        28, 29, 30, 31, 32, 33, 34,
        37, 38, 39, 40, 41, 42, 43
    };

    private final JavaPlugin plugin;
    private final BlacksmithShopService service;
    private final Map<UUID, BlacksmithSellSelection> selections = new ConcurrentHashMap<>();
    private final Map<UUID, String> vendorProfilesByPlayer = new ConcurrentHashMap<>();
    /** Remembers the last repair-piece-list page per player between openings. */
    private final Map<UUID, Integer> repairPageState = new ConcurrentHashMap<>();

    public BlacksmithGui(JavaPlugin plugin, BlacksmithShopService service) {
        this.plugin = plugin;
        this.service = service;
    }

    public void openMain(Player player) {
        openMain(player, currentVendorProfile(player));
    }

    public void openMain(Player player, String requestedVendorProfile) {
        String vendorProfile = service.resolveVendorProfile(requestedVendorProfile);
        vendorProfilesByPlayer.put(player.getUniqueId(), vendorProfile);
        Gui gui = Gui.gui().title(TITLE_MAIN).rows(5).disableAllInteractions().create();
        paintTheme(gui, 5, DyeColor.ORANGE, DyeColor.BLACK);

        long balance = WalhallaAPI.get().getEconomy().getWcoin(player);
        List<String> bannerLore = new ArrayList<>();
        bannerLore.add("§7Vendedor: §f" + vendorProfile);
        bannerLore.add("§7Tiers disponibles: §f" + service.describeVendorTiers(vendorProfile));
        bannerLore.add("§7Forja especializada en armas para la rama §6Guerrero§7.");
        bannerLore.add("§7Saldo actual: §6" + balance + " WCOIN");
        bannerLore.add("§8────────────────────");
        if (service.canBuyWarriorGear(player)) {
            bannerLore.add("§aAutorizado para comprar equipo de guerra.");
        } else {
            bannerLore.add("§cNo perteneces a la rama Guerrero.");
        }
        bannerLore.add("§7La recompra del herrero solo acepta metal, armas y armaduras.");
        bannerLore.add(service.repairsEnabled()
            ? "§bReparaciones activas con coste por calidad + desgaste."
            : "§8Reparaciones desactivadas en configuración.");
        gui.setItem(4, new GuiItem(wrapItem(Material.SMITHING_TABLE, "§6§lForja del Guerrero", bannerLore)));

        gui.setItem(10, new GuiItem(
            MenuItemBuilder.category(Material.IRON_SWORD, "§f§lEspadas", "SWORD", service, vendorProfile),
            event -> openCategory((Player) event.getWhoClicked(), "SWORD")
        ));
        gui.setItem(12, new GuiItem(
            MenuItemBuilder.category(Material.IRON_AXE, "§6§lHachas", "AXE", service, vendorProfile),
            event -> openCategory((Player) event.getWhoClicked(), "AXE")
        ));
        gui.setItem(14, new GuiItem(
            MenuItemBuilder.category(Material.MACE, "§7§lMartillos", "HAMMER", service, vendorProfile),
            event -> openCategory((Player) event.getWhoClicked(), "HAMMER")
        ));

        gui.setItem(20, new GuiItem(
            buildSellHeldItem(player),
            event -> openSellHeldConfirm((Player) event.getWhoClicked())
        ));

        gui.setItem(22, new GuiItem(
            buildSellSelectionEntry(player),
            event -> openSellSelection((Player) event.getWhoClicked())
        ));

        gui.setItem(24, new GuiItem(
            buildRepairAllEntry(player),
            event -> openRepairAllConfirm((Player) event.getWhoClicked())
        ));

        gui.setItem(31, new GuiItem(
            buildRepairPieceEntry(player),
            event -> {
                Player p = (Player) event.getWhoClicked();
                openRepairPieceList(p, repairPageState.getOrDefault(p.getUniqueId(), 0));
            }
        ));

        gui.setItem(40, new GuiItem(
            MenuUtilExt.button(Material.BARRIER, "§cCerrar", "§7Salir de la forja."),
            event -> event.getWhoClicked().closeInventory()
        ));

        gui.open(player);
    }

    private void openCategory(Player player, String weaponKey) {
        Component title = switch (weaponKey) {
            case "SWORD" -> TITLE_SWORDS;
            case "AXE" -> TITLE_AXES;
            default -> TITLE_HAMMERS;
        };
        Gui gui = Gui.gui().title(title).rows(4).disableAllInteractions().create();
        paintTheme(gui, 4, DyeColor.GRAY, DyeColor.BLACK);

        List<WeaponDefinition> weapons = service.getAllowedWeaponsFor(weaponKey, currentVendorProfile(player)).stream()
            .sorted(Comparator.comparingInt(w -> w.quality.ordinal()))
            .toList();

        int[] slots = {10, 11, 12, 13, 14, 15, 16};
        for (int i = 0; i < weapons.size() && i < slots.length; i++) {
            WeaponDefinition definition = weapons.get(i);
            gui.setItem(slots[i], new GuiItem(buildWeaponForSale(player, definition), event -> {
                Player p = (Player) event.getWhoClicked();
                openBuyConfirm(p, definition, weaponKey);
            }));
        }

        gui.setItem(31, new GuiItem(
            MenuUtilExt.button(Material.ARROW, "§7← Volver", "§7Regresar al menú del herrero."),
            event -> openMain((Player) event.getWhoClicked())
        ));
        gui.open(player);
    }

    private void openBuyConfirm(Player player, WeaponDefinition definition, String returnKey) {
        Gui gui = Gui.gui().title(TITLE_BUY).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.GREEN, DyeColor.BLACK);

        gui.setItem(13, new GuiItem(buildWeaponForSale(player, definition)));
        gui.setItem(11, new GuiItem(
            MenuUtilExt.button(Material.LIME_DYE, "§aConfirmar compra",
                "§7Se descontarán los WCOIN indicados.",
                "§8No hay devolución automática."),
            event -> {
                Player p = (Player) event.getWhoClicked();
                BlacksmithShopService.PurchaseResult result =
                    service.purchaseForVendor(p, definition, currentVendorProfile(p));
                p.closeInventory();
                p.sendMessage(result.message());
            }
        ));
        gui.setItem(15, new GuiItem(
            MenuUtilExt.button(Material.RED_DYE, "§cCancelar", "§7Volver al catálogo."),
            event -> openCategory((Player) event.getWhoClicked(), returnKey)
        ));
        gui.open(player);
    }

    private void openSellHeldConfirm(Player player) {
        BlacksmithSaleQuote quote = service.quoteHeldItem(player);
        Gui gui = Gui.gui().title(TITLE_SELL).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.YELLOW, DyeColor.BLACK);

        gui.setItem(13, new GuiItem(buildQuoteItem(quote, Material.GOLD_INGOT, "§eTasación del objeto en mano")));
        gui.setItem(11, new GuiItem(
            MenuUtilExt.button(Material.LIME_DYE, "§aVender objeto en mano",
                quote.sellable() ? "§7Cobrarás §6" + quote.totalWcoin() + " WCOIN" : "§7No se puede vender."),
            event -> {
                Player p = (Player) event.getWhoClicked();
                BlacksmithShopService.SaleResult result = service.sellHeldItem(p);
                p.closeInventory();
                p.sendMessage(result.message());
            }
        ));
        gui.setItem(15, new GuiItem(
            MenuUtilExt.button(Material.RED_DYE, "§cVolver", "§7Regresar al menú del herrero."),
            event -> openMain((Player) event.getWhoClicked())
        ));
        gui.open(player);
    }

    private void openSellSelection(Player player) {
        Gui gui = Gui.gui().title(TITLE_SELL_SELECT).rows(6).disableAllInteractions().create();
        paintTheme(gui, 6, DyeColor.YELLOW, DyeColor.BLACK);

        BlacksmithSellSelection selection = selection(player);
        BlacksmithSaleQuote quote = service.quoteSelected(player, selection.slots());

        gui.setItem(4, new GuiItem(buildSellCartOverview(player, selection, quote)));
        gui.setItem(45, new GuiItem(
            MenuUtilExt.button(Material.ARROW, "§7← Volver", "§7Regresar al menú del herrero."),
            event -> openMain((Player) event.getWhoClicked())
        ));
        gui.setItem(49, new GuiItem(
            MenuUtilExt.button(Material.LIME_DYE, "§aRevisar y vender cesta",
                quote.sellable()
                    ? "§7Total actual: §6" + quote.totalWcoin() + " WCOIN"
                    : "§7Marca los objetos que quieres vender.",
                "§8Solo se venderán los objetos seleccionados."),
            event -> openSellSelectionConfirm((Player) event.getWhoClicked())
        ));
        gui.setItem(53, new GuiItem(
            MenuUtilExt.button(Material.BARRIER, "§cVaciar selección", "§7Quitar todos los objetos marcados."),
            event -> {
                selection((Player) event.getWhoClicked()).clear();
                openSellSelection((Player) event.getWhoClicked());
            }
        ));

        for (int displayIndex = 0; displayIndex < DISPLAY_TO_STORAGE.length; displayIndex++) {
            int storageIndex = DISPLAY_TO_STORAGE[displayIndex];
            int guiSlot = 9 + displayIndex;
            ItemStack item = player.getInventory().getStorageContents()[storageIndex];
            gui.setItem(guiSlot, new GuiItem(buildSelectableInventoryItem(player, storageIndex, item, selection), event -> {
                Player who = (Player) event.getWhoClicked();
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
        BlacksmithSellSelection selection = selection(player);
        BlacksmithSaleQuote quote = service.quoteSelected(player, selection.slots());
        Gui gui = Gui.gui().title(TITLE_SELL_CONFIRM).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.ORANGE, DyeColor.BLACK);

        gui.setItem(13, new GuiItem(buildQuoteItem(quote, Material.CHEST, "§6Resumen de la cesta")));
        gui.setItem(11, new GuiItem(
            MenuUtilExt.button(Material.LIME_DYE, "§aConfirmar venta",
                quote.sellable()
                    ? "§7Cobrarás §6" + quote.totalWcoin() + " WCOIN"
                    : "§7La cesta no contiene objetos vendibles.",
                "§8Solo se retirarán los ítems marcados."),
            event -> {
                Player p = (Player) event.getWhoClicked();
                BlacksmithShopService.SaleResult result = service.sellSelected(p, selection(p).slots());
                if (result.success()) {
                    selection(p).clear();
                }
                p.closeInventory();
                p.sendMessage(result.message());
            }
        ));
        gui.setItem(15, new GuiItem(
            MenuUtilExt.button(Material.RED_DYE, "§cSeguir ajustando", "§7Volver a la cesta del herrero."),
            event -> openSellSelection((Player) event.getWhoClicked())
        ));
        gui.open(player);
    }

    private void openRepairAllConfirm(Player player) {
        BlacksmithShopService.RepairQuote quote = service.quoteRepairEquipped(player);
        Gui gui = Gui.gui().title(TITLE_REPAIR_ALL).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.LIGHT_BLUE, DyeColor.BLACK);

        gui.setItem(13, new GuiItem(buildRepairQuoteItem(quote, Material.ANVIL, "§bReparar equipo equipado")));
        gui.setItem(11, new GuiItem(
            MenuUtilExt.button(Material.LIME_DYE, "§aConfirmar reparación total",
                quote.repairable()
                    ? "§7Coste total: §6" + quote.totalWcoin() + " WCOIN"
                    : "§7No hay equipo equipado que reparar.",
                "§8Repara arma principal, offhand y armadura equipada."),
            event -> {
                Player p = (Player) event.getWhoClicked();
                BlacksmithShopService.RepairResult result = service.repairEquipped(p);
                p.closeInventory();
                p.sendMessage(result.message());
            }
        ));
        gui.setItem(15, new GuiItem(
            MenuUtilExt.button(Material.RED_DYE, "§cVolver", "§7Regresar al menú del herrero."),
            event -> openMain((Player) event.getWhoClicked())
        ));
        gui.open(player);
    }

    private void openRepairPieceList(Player player, int page) {
        List<BlacksmithShopService.RepairEntry> entries = service.getRepairableEntries(player);
        Gui gui = Gui.gui().title(TITLE_REPAIR_PIECES).rows(6).disableAllInteractions().create();
        paintTheme(gui, 6, DyeColor.LIGHT_BLUE, DyeColor.BLACK);

        int pageSize = PIECE_LIST_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(entries.size() / (double) pageSize));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));
        repairPageState.put(player.getUniqueId(), safePage);
        int from = safePage * pageSize;
        int to = Math.min(entries.size(), from + pageSize);

        ItemStack summary = new ItemStack(Material.BOOK);
        ItemMeta meta = summary.getItemMeta();
        List<String> lore = new ArrayList<>();
        lore.add("§7Selecciona una pieza para repararla por separado.");
        lore.add("§7Página: §f" + (safePage + 1) + "§7/§f" + totalPages);
        lore.add("§7Piezas detectadas: §f" + entries.size());
        lore.add("§8────────────────────");
        lore.add("§bModelo de coste: §fcalidad/tier + desgaste real");
        meta.setDisplayName("§3§lReparación por pieza");
        meta.setLore(lore);
        summary.setItemMeta(meta);
        gui.setItem(4, new GuiItem(summary));

        for (int i = from; i < to; i++) {
            BlacksmithShopService.RepairEntry entry = entries.get(i);
            int guiSlot = PIECE_LIST_SLOTS[i - from];
            gui.setItem(guiSlot, new GuiItem(buildRepairEntryItem(entry), event ->
                openRepairSingleConfirm((Player) event.getWhoClicked(), entry, safePage)
            ));
        }

        gui.setItem(45, new GuiItem(
            MenuUtilExt.button(Material.ARROW, "§7← Volver", "§7Regresar al menú del herrero."),
            event -> openMain((Player) event.getWhoClicked())
        ));
        gui.setItem(48, new GuiItem(
            MenuUtilExt.button(Material.GRAY_DYE, "§7Página anterior",
                safePage > 0 ? "§7Volver a la página anterior." : "§8No hay página anterior."),
            event -> {
                if (safePage > 0) {
                    openRepairPieceList((Player) event.getWhoClicked(), safePage - 1);
                }
            }
        ));
        gui.setItem(50, new GuiItem(
            MenuUtilExt.button(Material.LIGHT_BLUE_DYE, "§bReparar equipo equipado",
                "§7Abrir la reparación completa de lo que llevas puesto."),
            event -> openRepairAllConfirm((Player) event.getWhoClicked())
        ));
        gui.setItem(52, new GuiItem(
            MenuUtilExt.button(Material.GRAY_DYE, "§7Página siguiente",
                safePage + 1 < totalPages ? "§7Avanzar a la página siguiente." : "§8No hay más páginas."),
            event -> {
                if (safePage + 1 < totalPages) {
                    openRepairPieceList((Player) event.getWhoClicked(), safePage + 1);
                }
            }
        ));

        gui.open(player);
    }

    private void openRepairSingleConfirm(Player player, BlacksmithShopService.RepairEntry entry, int returnPage) {
        BlacksmithShopService.RepairQuote quote = service.quoteRepairEntry(player, entry.source(), entry.slot());
        Gui gui = Gui.gui().title(TITLE_REPAIR_ONE).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.LIGHT_BLUE, DyeColor.BLACK);

        gui.setItem(13, new GuiItem(buildRepairQuoteItem(quote, Material.ANVIL, "§bReparar pieza seleccionada")));
        gui.setItem(11, new GuiItem(
            MenuUtilExt.button(Material.LIME_DYE, "§aConfirmar reparación",
                quote.repairable()
                    ? "§7Coste: §6" + quote.totalWcoin() + " WCOIN"
                    : "§7La pieza ya no es reparable.",
                "§8Solo se repara la pieza seleccionada."),
            event -> {
                Player p = (Player) event.getWhoClicked();
                BlacksmithShopService.RepairResult result = service.repairEntry(p, entry.source(), entry.slot());
                p.closeInventory();
                p.sendMessage(result.message());
            }
        ));
        gui.setItem(15, new GuiItem(
            MenuUtilExt.button(Material.RED_DYE, "§cVolver", "§7Regresar al listado de piezas."),
            event -> openRepairPieceList((Player) event.getWhoClicked(), returnPage)
        ));
        gui.open(player);
    }

    private ItemStack buildWeaponForSale(Player player, WeaponDefinition definition) {
        ItemStack display = WalhallaWeaponsPlugin.getInstance().getWeaponItem().create(definition);
        ItemMeta meta = display.getItemMeta();
        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        long price = service.getBuyPrice(definition);
        lore.add("§8────────────────────");
        lore.add("§6Precio: §f" + price + " WCOIN");
        lore.add("§7Saldo: §f" + WalhallaAPI.get().getEconomy().getWcoin(player) + " WCOIN");
        lore.add(service.canBuyWarriorGear(player)
            ? "§aClick para comprar"
            : "§cRequiere pertenecer a la rama Guerrero");
        meta.setLore(lore);
        display.setItemMeta(meta);
        return display;
    }

    private ItemStack buildSellHeldItem(Player player) {
        BlacksmithSaleQuote quote = service.quoteHeldItem(player);
        return buildQuoteItem(quote, Material.GOLD_INGOT, "§eVender objeto en mano");
    }

    private ItemStack buildSellSelectionEntry(Player player) {
        BlacksmithSellSelection selection = selection(player);
        BlacksmithSaleQuote quote = service.quoteSelected(player, selection.slots());
        ItemStack item = new ItemStack(Material.CHEST);
        ItemMeta meta = item.getItemMeta();
        List<String> lore = new ArrayList<>();
        lore.add("§7Selecciona solo los objetos que quieras vender.");
        lore.add("§7Marcados ahora: §f" + selection.count() + " slots");
        lore.add("§7Valor actual: §6" + quote.totalWcoin() + " WCOIN");
        lore.add("§8────────────────────");
        lore.add("§aClick para abrir la cesta manual");
        meta.setDisplayName("§eVenta manual por cesta");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildRepairAllEntry(Player player) {
        BlacksmithShopService.RepairQuote quote = service.quoteRepairEquipped(player);
        ItemStack item = new ItemStack(Material.ANVIL);
        ItemMeta meta = item.getItemMeta();
        List<String> lore = new ArrayList<>();
        lore.add("§7Repara arma principal, offhand y armadura equipada.");
        lore.add("§7Piezas detectadas: §f" + quote.repairedItems());
        lore.add("§7Coste actual: §6" + quote.totalWcoin() + " WCOIN");
        lore.add("§8────────────────────");
        lore.add(quote.repairable() ? "§bClick para abrir reparación total" : "§8No hay equipo equipado que reparar");
        meta.setDisplayName("§bReparar equipo completo");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildRepairPieceEntry(Player player) {
        List<BlacksmithShopService.RepairEntry> entries = service.getRepairableEntries(player);
        ItemStack item = new ItemStack(Material.GRINDSTONE);
        ItemMeta meta = item.getItemMeta();
        List<String> lore = new ArrayList<>();
        lore.add("§7Repara piezas sueltas una a una.");
        lore.add("§7Objetos reparables detectados: §f" + entries.size());
        lore.add("§8────────────────────");
        lore.add("§bClick para abrir el listado detallado");
        meta.setDisplayName("§3Reparación por pieza");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildSellCartOverview(Player player, BlacksmithSellSelection selection, BlacksmithSaleQuote quote) {
        ItemStack item = new ItemStack(Material.BOOK);
        ItemMeta meta = item.getItemMeta();
        List<String> lore = new ArrayList<>();
        lore.add("§7Marca con click los objetos que quieres vender.");
        lore.add("§7Esta cesta es exclusiva del Herrero.");
        lore.add("§8────────────────────");
        lore.add("§7Slots marcados: §f" + selection.count());
        lore.add("§7Objetos válidos: §f" + quote.totalItems());
        lore.add("§7Valor actual: §6" + quote.totalWcoin() + " WCOIN");
        if (!quote.sellable()) {
            lore.add("§c" + stripColor(quote.reason()));
        } else {
            lore.add(quote.description());
        }
        lore.add("§8────────────────────");
        lore.add("§aLa venta final solo retira lo que marques aquí.");
        meta.setDisplayName("§6§lCesta del Herrero");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildSelectableInventoryItem(Player player, int storageIndex, ItemStack item, BlacksmithSellSelection selection) {
        if (item == null || item.getType().isAir()) {
            return MenuUtilExt.button(Material.GRAY_STAINED_GLASS_PANE, "§8Vacío", "§7No hay objeto en este slot.");
        }
        ItemStack display = item.clone();
        ItemMeta meta = display.getItemMeta();
        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        BlacksmithSaleQuote quote = service.quoteItem(item);
        lore.add("§8────────────────────");
        lore.add("§7Slot inventario: §f" + prettySlot(storageIndex));
        lore.add(storageIndex == player.getInventory().getHeldItemSlot()
            ? "§eEste slot es tu mano principal actual."
            : "§7Puedes marcar o desmarcar este slot.");
        if (quote.sellable()) {
            lore.add("§7Valor: §6" + quote.totalWcoin() + " WCOIN");
            lore.add(selection.isSelected(storageIndex)
                ? "§aMarcado para vender. Click para quitarlo."
                : "§aAceptado por el herrero. Click para añadirlo.");
        } else {
            lore.add("§cEl herrero no compra este objeto.");
            lore.add("§8" + stripColor(quote.reason()));
        }
        meta.setLore(lore);
        if (selection.isSelected(storageIndex)) {
            meta.setDisplayName("§a✔ " + BlacksmithShopService.resolveDisplayName(item));
        }
        display.setItemMeta(meta);
        return display;
    }

    private ItemStack buildRepairEntryItem(BlacksmithShopService.RepairEntry entry) {
        ItemStack display = entry.preview().clone();
        ItemMeta meta = display.getItemMeta();
        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        int percent = (int) Math.round((entry.missingDurability() * 100.0d) / entry.maxDurability());
        lore.add("§8────────────────────");
        lore.add("§7Ubicación: §f" + prettyRepairSource(entry.source(), entry.slot()));
        lore.add("§7Desgaste: §f" + percent + "% §8(" + entry.missingDurability() + "/" + entry.maxDurability() + ")");
        lore.add("§7Coste: §6" + entry.cost() + " WCOIN");
        lore.add("§bClick para revisar y reparar esta pieza");
        meta.setLore(lore);
        display.setItemMeta(meta);
        return display;
    }

    private ItemStack buildQuoteItem(BlacksmithSaleQuote quote, Material fallback, String name) {
        ItemStack item = quote.exampleItem() != null ? quote.exampleItem().clone() : new ItemStack(fallback);
        ItemMeta meta = item.getItemMeta();
        List<String> lore = new ArrayList<>();
        lore.add(quote.sellable()
            ? "§7Valor estimado: §6" + quote.totalWcoin() + " WCOIN"
            : "§7Valor estimado: §80 WCOIN");
        lore.add("§7Objetos contados: §f" + quote.totalItems());
        if (quote.matchedStacks() > 1) {
            lore.add("§7Stacks contados: §f" + quote.matchedStacks());
        }
        lore.add("§8────────────────────");
        lore.add(quote.description());
        lore.add(quote.sellable() ? "§aClick para confirmar" : "§cNo hay nada vendible");
        meta.setDisplayName(name);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildRepairQuoteItem(BlacksmithShopService.RepairQuote quote, Material fallback, String name) {
        ItemStack item = quote.exampleItem() != null ? quote.exampleItem().clone() : new ItemStack(fallback);
        ItemMeta meta = item.getItemMeta();
        List<String> lore = new ArrayList<>();
        lore.add(quote.repairable()
            ? "§7Coste estimado: §6" + quote.totalWcoin() + " WCOIN"
            : "§7Coste estimado: §80 WCOIN");
        lore.add("§7Piezas afectadas: §f" + quote.repairedItems());
        lore.add("§8────────────────────");
        lore.add(quote.description());
        lore.add(quote.repairable() ? "§bClick para confirmar reparación" : "§8No hay nada reparable");
        meta.setDisplayName(name);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public void clearSelection(Player player) {
        if (player != null) {
            selections.remove(player.getUniqueId());
            vendorProfilesByPlayer.remove(player.getUniqueId());
            repairPageState.remove(player.getUniqueId());
        }
    }

    private BlacksmithSellSelection selection(Player player) {
        return selections.computeIfAbsent(player.getUniqueId(), id -> new BlacksmithSellSelection());
    }

    private String currentVendorProfile(Player player) {
        String profile = vendorProfilesByPlayer.get(player.getUniqueId());
        if (profile == null || profile.isBlank()) {
            profile = service.getDefaultVendorProfile();
            vendorProfilesByPlayer.put(player.getUniqueId(), profile);
        }
        return service.resolveVendorProfile(profile);
    }

    private void paintTheme(Gui gui, int rows, DyeColor accent, DyeColor border) {
        GuiItem black = new GuiItem(MenuUtilExt.glass(border, "§0 "));
        for (int i = 0; i < rows * 9; i++) {
            gui.setItem(i, black);
        }
        for (int col = 0; col < 9; col++) {
            GuiItem frame = new GuiItem(MenuUtilExt.glass(col % 2 == 0 ? accent : border, "§0 "));
            gui.setItem(col, frame);
            gui.setItem((rows - 1) * 9 + col, frame);
        }
    }

    private static ItemStack wrapItem(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static String prettySlot(int storageIndex) {
        if (storageIndex >= 0 && storageIndex <= 8) {
            return "Hotbar " + (storageIndex + 1);
        }
        return "Inventario " + (storageIndex - 8);
    }

    private static String prettyRepairSource(BlacksmithShopService.RepairSource source, int slot) {
        return switch (source) {
            case STORAGE -> prettySlot(slot);
            case MAIN_HAND -> "Mano principal";
            case OFF_HAND -> "Offhand";
            case HELMET -> "Casco equipado";
            case CHESTPLATE -> "Peto equipado";
            case LEGGINGS -> "Grebas equipadas";
            case BOOTS -> "Botas equipadas";
        };
    }

    private static String stripColor(String input) {
        return input == null ? "" : input.replaceAll("§.", "");
    }

    private static int[] buildDisplayOrder() {
        int[] order = new int[36];
        int cursor = 0;
        for (int storage = 9; storage <= 35; storage++) {
            order[cursor++] = storage;
        }
        for (int storage = 0; storage <= 8; storage++) {
            order[cursor++] = storage;
        }
        return order;
    }

    private static final class MenuItemBuilder {
        private static ItemStack category(Material icon, String name, String key,
                                          BlacksmithShopService service, String vendorProfile) {
            List<WeaponDefinition> defs = service.getAllowedWeaponsFor(key, vendorProfile);
            List<String> lore = new ArrayList<>();
            lore.add("§7Catálogo disponible: §f" + defs.size() + " armas");
            lore.add("§8────────────────────");
            defs.stream().limit(5).forEach(def -> lore.add(def.quality.color + "• " + def.displayName));
            if (defs.isEmpty()) lore.add("§7No hay armas configuradas.");
            lore.add("§8────────────────────");
            lore.add("§aClick para abrir");
            return wrapItem(icon, name, lore);
        }
    }
}
