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
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.weapons.WalhallaWeaponsPlugin;
import walhalla.mmo.weapons.model.WeaponDefinition;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class BranchMarketGui {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();
    private static final Component TITLE_BUY = LEGACY.deserialize("§0* §a§lConfirmar compra");
    private static final int CATEGORY_PAGE_SIZE = 7;
    private static final int[] CATEGORY_SLOTS = {10, 11, 12, 13, 14, 15, 16};

    private final BlacksmithShopService service;
    private final Map<UUID, String> vendorProfilesByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, String> marketProfilesByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> categoryPageByPlayer = new ConcurrentHashMap<>();

    public BranchMarketGui(BlacksmithShopService service) {
        this.service = service;
    }

    /** Removes all cached state for a player. Call on PlayerQuitEvent. */
    public void clearSession(Player player) {
        if (player == null) return;
        UUID id = player.getUniqueId();
        vendorProfilesByPlayer.remove(id);
        marketProfilesByPlayer.remove(id);
        categoryPageByPlayer.remove(id);
    }

    public void openMain(Player player, String requestedMarketProfile, String requestedVendorProfile) {
        String marketProfile = service.resolveMarketProfile(requestedMarketProfile);
        String vendorProfile = service.resolveVendorProfile(requestedVendorProfile);
        UUID playerId = player.getUniqueId();
        marketProfilesByPlayer.put(playerId, marketProfile);
        vendorProfilesByPlayer.put(playerId, vendorProfile);

        if (!service.canAccessMarket(player, marketProfile)) {
            player.sendMessage(service.getBranchRestrictionMessage(marketProfile));
            return;
        }

        Component title = LEGACY.deserialize("§0* §6§l" + service.getMarketDisplayName(marketProfile));
        Gui gui = Gui.gui().title(title).rows(4).disableAllInteractions().create();
        paintTheme(gui, 4, DyeColor.ORANGE, DyeColor.BLACK);

        long balance = WalhallaAPI.get().getEconomy().getWcoin(player);
        List<String> lore = new ArrayList<>();
        lore.add("§7Mercado: §f" + service.getMarketDisplayName(marketProfile));
        lore.add("§7Vendedor: §f" + vendorProfile);
        lore.add("§7Tiers permitidos: §f" + service.describeVendorTiers(vendorProfile));
        lore.add("§7Saldo: §6" + balance + " WCOIN");
        lore.add("§8--------------------");
        lore.add(service.marketHasAnyBuyCatalog(marketProfile)
            ? "§aCatalogo de compra disponible."
            : "§eEste vendedor solo brinda servicio local.");
        gui.setItem(4, new GuiItem(wrap(Material.SMITHING_TABLE, "§6§lPanel de Mercado", lore)));

        int[] categorySlots = {10, 12, 14};
        List<String> keys = new ArrayList<>(service.getAllowedWeaponKeysForMarket(marketProfile));
        for (int i = 0; i < keys.size() && i < categorySlots.length; i++) {
            String key = keys.get(i);
            gui.setItem(categorySlots[i], new GuiItem(
                buildCategoryItem(key, vendorProfile, marketProfile),
                event -> openCategory((Player) event.getWhoClicked(), key, 0)
            ));
        }

        if (keys.isEmpty()) {
            gui.setItem(12, new GuiItem(MenuUtilExt.button(
                Material.BARRIER,
                "§8Sin catalogo de armas",
                "§7Este mercado no vende armas personalizadas.",
                "§7Configura allowed-weapon-keys para habilitar compra."
            )));
        }

        gui.setItem(31, new GuiItem(
            MenuUtilExt.button(Material.BARRIER, "§cCerrar", "§7Salir del mercado."),
            event -> event.getWhoClicked().closeInventory()
        ));

        gui.open(player);
    }

    private void openCategory(Player player, String weaponKey) {
        openCategory(player, weaponKey, categoryPageByPlayer.getOrDefault(player.getUniqueId(), 0));
    }

    private void openCategory(Player player, String weaponKey, int requestedPage) {
        String marketProfile = currentMarketProfile(player);
        String vendorProfile = currentVendorProfile(player);
        if (!service.canAccessMarket(player, marketProfile)) {
            player.sendMessage(service.getBranchRestrictionMessage(marketProfile));
            return;
        }

        Component title = LEGACY.deserialize("§0* §f§l" + categoryName(weaponKey));
        Gui gui = Gui.gui().title(title).rows(4).disableAllInteractions().create();
        paintTheme(gui, 4, DyeColor.GRAY, DyeColor.BLACK);

        List<WeaponDefinition> weapons = service.getAllowedWeaponsFor(weaponKey, vendorProfile, marketProfile).stream()
            .sorted(Comparator.comparingInt(w -> w.quality.ordinal()))
            .toList();

        int totalPages = Math.max(1, (int) Math.ceil(weapons.size() / (double) CATEGORY_PAGE_SIZE));
        int safePage = Math.max(0, Math.min(requestedPage, totalPages - 1));
        categoryPageByPlayer.put(player.getUniqueId(), safePage);

        int from = safePage * CATEGORY_PAGE_SIZE;
        int to = Math.min(weapons.size(), from + CATEGORY_PAGE_SIZE);
        for (int i = from; i < to; i++) {
            WeaponDefinition definition = weapons.get(i);
            int slot = CATEGORY_SLOTS[i - from];
            gui.setItem(slot, new GuiItem(buildWeaponForSale(player, definition), event -> {
                Player p = (Player) event.getWhoClicked();
                openBuyConfirm(p, definition, weaponKey, safePage);
            }));
        }

        if (weapons.isEmpty()) {
            gui.setItem(13, new GuiItem(MenuUtilExt.button(
                Material.BARRIER,
                "§8Sin stock",
                "§7No hay armas configuradas para esta categoria.",
                "§7Revisa el perfil de mercado o tiers del vendedor."
            )));
        }

        gui.setItem(4, new GuiItem(MenuUtilExt.button(
            Material.BOOK,
            "§f§l" + categoryName(weaponKey),
            "§7Pagina: §f" + (safePage + 1) + "§7/§f" + totalPages,
            "§7Armas totales: §f" + weapons.size()
        )));

        if (safePage > 0) {
            gui.setItem(30, new GuiItem(
                MenuUtilExt.button(Material.SPECTRAL_ARROW, "§7Pagina anterior"),
                event -> openCategory((Player) event.getWhoClicked(), weaponKey, safePage - 1)
            ));
        } else {
            gui.setItem(30, new GuiItem(MenuUtilExt.glass(DyeColor.BLACK, "§0 ")));
        }

        gui.setItem(31, new GuiItem(
            MenuUtilExt.button(Material.ARROW, "§7<- Volver", "§7Regresar al panel de mercado."),
            event -> openMain((Player) event.getWhoClicked(), currentMarketProfile(player), currentVendorProfile(player))
        ));

        if (safePage + 1 < totalPages) {
            gui.setItem(32, new GuiItem(
                MenuUtilExt.button(Material.TIPPED_ARROW, "§7Pagina siguiente"),
                event -> openCategory((Player) event.getWhoClicked(), weaponKey, safePage + 1)
            ));
        } else {
            gui.setItem(32, new GuiItem(MenuUtilExt.glass(DyeColor.BLACK, "§0 ")));
        }

        gui.open(player);
    }

    private void openBuyConfirm(Player player, WeaponDefinition definition, String returnKey, int returnPage) {
        Gui gui = Gui.gui().title(TITLE_BUY).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.GREEN, DyeColor.BLACK);

        gui.setItem(13, new GuiItem(buildWeaponForSale(player, definition)));
        gui.setItem(11, new GuiItem(
            MenuUtilExt.button(Material.LIME_DYE, "§aConfirmar compra",
                "§7Se descontaran los WCOIN indicados.",
                "§8No hay devolucion automatica."),
            event -> {
                Player p = (Player) event.getWhoClicked();
                BlacksmithShopService.PurchaseResult result = service.purchaseForVendor(
                    p,
                    definition,
                    currentVendorProfile(p),
                    currentMarketProfile(p)
                );
                p.closeInventory();
                p.sendMessage(result.message());
            }
        ));
        gui.setItem(15, new GuiItem(
            MenuUtilExt.button(Material.RED_DYE, "§cCancelar", "§7Volver al catalogo."),
            event -> openCategory((Player) event.getWhoClicked(), returnKey, returnPage)
        ));
        gui.open(player);
    }

    private ItemStack buildCategoryItem(String weaponKey, String vendorProfile, String marketProfile) {
        List<WeaponDefinition> defs = service.getAllowedWeaponsFor(weaponKey, vendorProfile, marketProfile);
        List<String> lore = new ArrayList<>();
        lore.add("§7Catalogo disponible: §f" + defs.size() + " armas");
        lore.add("§8--------------------");
        defs.stream().limit(5).forEach(def -> lore.add(def.quality.color + "- " + def.displayName));
        if (defs.isEmpty()) lore.add("§7No hay armas configuradas.");
        lore.add("§8--------------------");
        lore.add("§aClick para abrir");
        return wrap(categoryIcon(weaponKey), "§f§l" + categoryName(weaponKey), lore);
    }

    private ItemStack buildWeaponForSale(Player player, WeaponDefinition definition) {
        ItemStack display = WalhallaWeaponsPlugin.getInstance().getWeaponItem().create(definition);
        ItemMeta meta = display.getItemMeta();
        List<String> lore = meta != null && meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        long price = service.getBuyPrice(definition);
        lore.add("§8--------------------");
        lore.add("§6Precio: §f" + price + " WCOIN");
        lore.add("§7Saldo: §f" + WalhallaAPI.get().getEconomy().getWcoin(player) + " WCOIN");
        lore.add("§aClick para comprar");
        if (meta != null) {
            meta.setLore(lore);
            display.setItemMeta(meta);
        }
        return display;
    }

    private String currentVendorProfile(Player player) {
        String profile = vendorProfilesByPlayer.get(player.getUniqueId());
        if (profile == null || profile.isBlank()) {
            profile = service.getDefaultVendorProfile();
            vendorProfilesByPlayer.put(player.getUniqueId(), profile);
        }
        return service.resolveVendorProfile(profile);
    }

    private String currentMarketProfile(Player player) {
        String profile = marketProfilesByPlayer.get(player.getUniqueId());
        if (profile == null || profile.isBlank()) {
            profile = service.getDefaultMarketProfile();
            marketProfilesByPlayer.put(player.getUniqueId(), profile);
        }
        return service.resolveMarketProfile(profile);
    }

    private static Material categoryIcon(String weaponKey) {
        return switch (weaponKey.toUpperCase(Locale.ROOT)) {
            case "SWORD" -> Material.IRON_SWORD;
            case "AXE" -> Material.IRON_AXE;
            case "HAMMER" -> Material.MACE;
            case "BOW" -> Material.BOW;
            case "STAFF" -> Material.BLAZE_ROD;
            default -> Material.CHEST;
        };
    }

    private static String categoryName(String weaponKey) {
        return switch (weaponKey.toUpperCase(Locale.ROOT)) {
            case "SWORD" -> "Espadas";
            case "AXE" -> "Hachas";
            case "HAMMER" -> "Martillos";
            case "BOW" -> "Arcos";
            case "STAFF" -> "Bastones";
            default -> weaponKey;
        };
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
}
