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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class BranchMarketGui {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();
    private static final Component TITLE_BUY = LEGACY.deserialize("Â§0âœ¦ Â§aÂ§lConfirmar compra");

    private final BlacksmithShopService service;
    private final Map<UUID, String> vendorProfilesByPlayer = new HashMap<>();
    private final Map<UUID, String> marketProfilesByPlayer = new HashMap<>();

    public BranchMarketGui(BlacksmithShopService service) {
        this.service = service;
    }

    public void openMain(Player player, String requestedMarketProfile, String requestedVendorProfile) {
        String marketProfile = service.resolveMarketProfile(requestedMarketProfile);
        String vendorProfile = service.resolveVendorProfile(requestedVendorProfile);
        marketProfilesByPlayer.put(player.getUniqueId(), marketProfile);
        vendorProfilesByPlayer.put(player.getUniqueId(), vendorProfile);

        if (!service.canAccessMarket(player, marketProfile)) {
            player.sendMessage(service.getBranchRestrictionMessage(marketProfile));
            return;
        }

        Component title = LEGACY.deserialize("Â§0âœ¦ Â§6Â§l" + service.getMarketDisplayName(marketProfile));
        Gui gui = Gui.gui().title(title).rows(4).disableAllInteractions().create();
        paintTheme(gui, 4, DyeColor.ORANGE, DyeColor.BLACK);

        long balance = WalhallaAPI.get().getEconomy().getWcoin(player);
        List<String> lore = new ArrayList<>();
        lore.add("Â§7Mercado: Â§f" + service.getMarketDisplayName(marketProfile));
        lore.add("Â§7Vendedor: Â§f" + vendorProfile);
        lore.add("Â§7Tiers permitidos: Â§f" + service.describeVendorTiers(vendorProfile));
        lore.add("Â§7Saldo: Â§6" + balance + " WCOIN");
        lore.add("Â§8â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€");
        lore.add(service.marketHasAnyBuyCatalog(marketProfile)
            ? "Â§aCatálogo de compra disponible."
            : "Â§eEste vendedor solo brinda servicio local.");
        gui.setItem(4, new GuiItem(wrap(Material.SMITHING_TABLE, "Â§6Â§lPanel de Mercado", lore)));

        int[] categorySlots = {10, 12, 14};
        List<String> keys = new ArrayList<>(service.getAllowedWeaponKeysForMarket(marketProfile));
        for (int i = 0; i < keys.size() && i < categorySlots.length; i++) {
            String key = keys.get(i);
            gui.setItem(categorySlots[i], new GuiItem(
                buildCategoryItem(key, vendorProfile, marketProfile),
                event -> openCategory((Player) event.getWhoClicked(), key)
            ));
        }

        if (keys.isEmpty()) {
            gui.setItem(12, new GuiItem(MenuUtilExt.button(
                Material.BARRIER,
                "Â§8Sin catálogo de armas",
                "Â§7Este mercado no vende armas personalizadas.",
                "Â§7Configura allowed-weapon-keys para habilitar compra."
            )));
        }

        gui.setItem(31, new GuiItem(
            MenuUtilExt.button(Material.BARRIER, "Â§cCerrar", "Â§7Salir del mercado."),
            event -> event.getWhoClicked().closeInventory()
        ));

        gui.open(player);
    }

    private void openCategory(Player player, String weaponKey) {
        String marketProfile = currentMarketProfile(player);
        String vendorProfile = currentVendorProfile(player);
        if (!service.canAccessMarket(player, marketProfile)) {
            player.sendMessage(service.getBranchRestrictionMessage(marketProfile));
            return;
        }

        Component title = LEGACY.deserialize("Â§0âœ¦ Â§fÂ§l" + categoryName(weaponKey));
        Gui gui = Gui.gui().title(title).rows(4).disableAllInteractions().create();
        paintTheme(gui, 4, DyeColor.GRAY, DyeColor.BLACK);

        List<WeaponDefinition> weapons = service.getAllowedWeaponsFor(weaponKey, vendorProfile, marketProfile).stream()
            .sorted(Comparator.comparingInt(w -> w.tier.ordinal()))
            .toList();

        int[] slots = {10, 11, 12, 13, 14, 15, 16};
        for (int i = 0; i < weapons.size() && i < slots.length; i++) {
            WeaponDefinition definition = weapons.get(i);
            gui.setItem(slots[i], new GuiItem(buildWeaponForSale(player, definition), event -> {
                Player p = (Player) event.getWhoClicked();
                openBuyConfirm(p, definition, weaponKey);
            }));
        }

        if (weapons.isEmpty()) {
            gui.setItem(13, new GuiItem(MenuUtilExt.button(
                Material.BARRIER,
                "Â§8Sin stock",
                "Â§7No hay armas configuradas para esta categoría.",
                "Â§7Revisa el perfil de mercado o tiers del vendedor."
            )));
        }

        gui.setItem(31, new GuiItem(
            MenuUtilExt.button(Material.ARROW, "Â§7â† Volver", "Â§7Regresar al panel de mercado."),
            event -> openMain((Player) event.getWhoClicked(), currentMarketProfile(player), currentVendorProfile(player))
        ));
        gui.open(player);
    }

    private void openBuyConfirm(Player player, WeaponDefinition definition, String returnKey) {
        Gui gui = Gui.gui().title(TITLE_BUY).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.GREEN, DyeColor.BLACK);

        gui.setItem(13, new GuiItem(buildWeaponForSale(player, definition)));
        gui.setItem(11, new GuiItem(
            MenuUtilExt.button(Material.LIME_DYE, "Â§aConfirmar compra",
                "Â§7Se descontarán los WCOIN indicados.",
                "Â§8No hay devolución automática."),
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
            MenuUtilExt.button(Material.RED_DYE, "Â§cCancelar", "Â§7Volver al catálogo."),
            event -> openCategory((Player) event.getWhoClicked(), returnKey)
        ));
        gui.open(player);
    }

    private ItemStack buildCategoryItem(String weaponKey, String vendorProfile, String marketProfile) {
        List<WeaponDefinition> defs = service.getAllowedWeaponsFor(weaponKey, vendorProfile, marketProfile);
        List<String> lore = new ArrayList<>();
        lore.add("Â§7Catálogo disponible: Â§f" + defs.size() + " armas");
        lore.add("Â§8â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€");
        defs.stream().limit(5).forEach(def -> lore.add(def.tier.color + "â€¢ " + def.displayName));
        if (defs.isEmpty()) lore.add("Â§7No hay armas configuradas.");
        lore.add("Â§8â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€");
        lore.add("Â§aClick para abrir");
        return wrap(categoryIcon(weaponKey), "Â§fÂ§l" + categoryName(weaponKey), lore);
    }

    private ItemStack buildWeaponForSale(Player player, WeaponDefinition definition) {
        ItemStack display = WalhallaWeaponsPlugin.getInstance().getWeaponItem().create(definition);
        ItemMeta meta = display.getItemMeta();
        List<String> lore = meta != null && meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        long price = service.getBuyPrice(definition);
        lore.add("Â§8â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€");
        lore.add("Â§6Precio: Â§f" + price + " WCOIN");
        lore.add("Â§7Saldo: Â§f" + WalhallaAPI.get().getEconomy().getWcoin(player) + " WCOIN");
        lore.add("Â§aClick para comprar");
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
        GuiItem black = new GuiItem(MenuUtilExt.glass(border, "Â§0 "));
        for (int i = 0; i < rows * 9; i++) {
            gui.setItem(i, black);
        }
        for (int col = 0; col < 9; col++) {
            GuiItem frame = new GuiItem(MenuUtilExt.glass(col % 2 == 0 ? accent : border, "Â§0 "));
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
