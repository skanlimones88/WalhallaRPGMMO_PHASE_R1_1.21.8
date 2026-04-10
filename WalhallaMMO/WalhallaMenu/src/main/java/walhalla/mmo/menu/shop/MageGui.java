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
import walhalla.mmo.spells.model.SpellDefinition;
import walhalla.mmo.spells.model.SpellSchool;
import walhalla.mmo.weapons.WalhallaWeaponsPlugin;
import walhalla.mmo.weapons.model.WeaponDefinition;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class MageGui {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();
    private static final Component TITLE_MAIN = LEGACY.deserialize("§0✦ §d§lTorre Arcana");
    private static final Component TITLE_STAFFS = LEGACY.deserialize("§0✦ §5§lBastones del Mago");
    private static final Component TITLE_FUEGO = LEGACY.deserialize("§0✦ §c§lHechizos de Fuego");
    private static final Component TITLE_HIELO = LEGACY.deserialize("§0✦ §b§lHechizos de Hielo");
    private static final Component TITLE_RAYO = LEGACY.deserialize("§0✦ §e§lHechizos de Rayo");
    private static final Component TITLE_ARCANO = LEGACY.deserialize("§0✦ §d§lHechizos Arcanos");
    private static final Component TITLE_CONFIRM = LEGACY.deserialize("§0✦ §a§lConfirmar compra arcana");
    private static final Component TITLE_ENCHANT_TARGETS = LEGACY.deserialize("§0✦ §b§lObjetivos de imbuición");
    private static final Component TITLE_ENCHANT_OFFERS = LEGACY.deserialize("§0✦ §d§lImbuiciones arcanas");
    private static final Component TITLE_ENCHANT_CONFIRM = LEGACY.deserialize("§0✦ §d§lConfirmar imbuición");

    private final JavaPlugin plugin;
    private final MageShopService service;

    public MageGui(JavaPlugin plugin, MageShopService service) {
        this.plugin = plugin;
        this.service = service;
    }

    public void clearSession(Player player) {
        service.clearSession(player);
    }

    public void openMain(Player player, String profileId) {
        service.activateProfile(player, profileId);
        openMain(player);
    }

    public void openMain(Player player) {
        Gui gui = Gui.gui().title(TITLE_MAIN).rows(5).disableAllInteractions().create();
        paintTheme(gui, 5, DyeColor.PURPLE, DyeColor.BLACK);

        long balance = WalhallaAPI.get().getEconomy().getWcoin(player);
        List<String> lore = new ArrayList<>();
        lore.add("§7Comercio arcano de bastones, pergaminos y servicios de imbuición.");
        lore.add("§7Saldo actual: §6" + balance + " WCOIN");
        lore.add("§7Perfil de vendedor: §f" + service.getActiveProfileLabel(player));
        lore.add("§8────────────────────");
        lore.add(service.canUseMageShop(player)
            ? "§aAutorizado para comerciar con magia."
            : "§cNo perteneces a la rama Mago.");
        gui.setItem(4, new GuiItem(wrap(Material.ENCHANTING_TABLE, "§d§lTorre Arcana", lore)));

        gui.setItem(10, new GuiItem(buildStaffCategory(player), e -> openStaffs((Player) e.getWhoClicked())));
        gui.setItem(12, new GuiItem(buildSpellCategory(player, SpellSchool.FUEGO), e -> openSpellSchool((Player) e.getWhoClicked(), SpellSchool.FUEGO)));
        gui.setItem(13, new GuiItem(buildSpellCategory(player, SpellSchool.HIELO), e -> openSpellSchool((Player) e.getWhoClicked(), SpellSchool.HIELO)));
        gui.setItem(14, new GuiItem(buildSpellCategory(player, SpellSchool.RAYO), e -> openSpellSchool((Player) e.getWhoClicked(), SpellSchool.RAYO)));
        gui.setItem(16, new GuiItem(buildSpellCategory(player, SpellSchool.ARCANO), e -> openSpellSchool((Player) e.getWhoClicked(), SpellSchool.ARCANO)));

        gui.setItem(29, new GuiItem(buildEnchantHeldEntry(player), e -> openEnchantHeld((Player) e.getWhoClicked())));
        gui.setItem(31, new GuiItem(buildEnchantTargetsEntry(player), e -> openEnchantTargets((Player) e.getWhoClicked())));

        gui.setItem(40, new GuiItem(
            MenuUtilExt.button(Material.BARRIER, "§cCerrar", "§7Salir de la torre arcana."),
            e -> e.getWhoClicked().closeInventory()
        ));
        gui.open(player);
    }

    private void openStaffs(Player player) {
        Gui gui = Gui.gui().title(TITLE_STAFFS).rows(4).disableAllInteractions().create();
        paintTheme(gui, 4, DyeColor.PURPLE, DyeColor.BLACK);

        List<WeaponDefinition> staffs = service.getAllowedStaffs(player).stream()
            .sorted(Comparator.comparingInt(w -> w.quality.ordinal()))
            .toList();
        int[] slots = {10, 11, 12, 13, 14, 15, 16};
        for (int i = 0; i < staffs.size() && i < slots.length; i++) {
            WeaponDefinition definition = staffs.get(i);
            gui.setItem(slots[i], new GuiItem(buildStaffForSale(player, definition), e ->
                openBuyStaffConfirm((Player) e.getWhoClicked(), definition)
            ));
        }
        gui.setItem(31, new GuiItem(
            MenuUtilExt.button(Material.ARROW, "§7← Volver", "§7Regresar a la torre arcana."),
            e -> openMain((Player) e.getWhoClicked())
        ));
        gui.open(player);
    }

    private void openBuyStaffConfirm(Player player, WeaponDefinition definition) {
        Gui gui = Gui.gui().title(TITLE_CONFIRM).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.GREEN, DyeColor.BLACK);

        gui.setItem(13, new GuiItem(buildStaffForSale(player, definition)));
        gui.setItem(11, new GuiItem(
            MenuUtilExt.button(Material.LIME_DYE, "§aConfirmar compra",
                "§7Se descontarán los WCOIN indicados.",
                "§8No hay devolución automática."),
            e -> {
                Player p = (Player) e.getWhoClicked();
                MageShopService.PurchaseResult result = service.purchaseStaff(p, definition);
                p.closeInventory();
                p.sendMessage(result.message());
            }
        ));
        gui.setItem(15, new GuiItem(
            MenuUtilExt.button(Material.RED_DYE, "§cCancelar", "§7Volver al catálogo de bastones."),
            e -> openStaffs((Player) e.getWhoClicked())
        ));
        gui.open(player);
    }

    private void openSpellSchool(Player player, SpellSchool school) {
        Gui gui = Gui.gui().title(titleForSchool(school)).rows(4).disableAllInteractions().create();
        paintTheme(gui, 4, accentForSchool(school), DyeColor.BLACK);

        List<SpellDefinition> spells = service.getSpellsForSchool(player, school);
        int[] slots = {10, 11, 12, 13, 14, 15, 16};
        for (int i = 0; i < spells.size() && i < slots.length; i++) {
            SpellDefinition spell = spells.get(i);
            gui.setItem(slots[i], new GuiItem(buildSpellForSale(player, spell), e ->
                openBuySpellConfirm((Player) e.getWhoClicked(), spell, school)
            ));
        }

        gui.setItem(31, new GuiItem(
            MenuUtilExt.button(Material.ARROW, "§7← Volver", "§7Regresar a la torre arcana."),
            e -> openMain((Player) e.getWhoClicked())
        ));
        gui.open(player);
    }

    private void openBuySpellConfirm(Player player, SpellDefinition spell, SpellSchool school) {
        Gui gui = Gui.gui().title(TITLE_CONFIRM).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.GREEN, DyeColor.BLACK);

        gui.setItem(13, new GuiItem(buildSpellForSale(player, spell)));
        gui.setItem(11, new GuiItem(
            MenuUtilExt.button(Material.LIME_DYE, "§aComprar hechizo",
                spell.scrollable ? "§7Recibirás un pergamino consumible." : "§7Recibirás un grimorio persistente.",
                "§8Se descontarán los WCOIN indicados."),
            e -> {
                Player p = (Player) e.getWhoClicked();
                MageShopService.PurchaseResult result = service.purchaseSpell(p, spell);
                p.closeInventory();
                p.sendMessage(result.message());
            }
        ));
        gui.setItem(15, new GuiItem(
            MenuUtilExt.button(Material.RED_DYE, "§cCancelar", "§7Volver al catálogo de hechizos."),
            e -> openSpellSchool((Player) e.getWhoClicked(), school)
        ));
        gui.open(player);
    }

    private void openEnchantHeld(Player player) {
        ItemStack held = player.getInventory().getItemInMainHand();
        openEnchantOffers(player, held, MageShopService.EnchantSource.MAIN_HAND, openFromHeldTarget(player));
    }

    private Runnable openFromHeldTarget(Player player) {
        return () -> openMain(player);
    }

    private void openEnchantTargets(Player player) {
        List<MageShopService.EnchantTarget> targets = service.getEnchantableTargets(player);
        Gui gui = Gui.gui().title(TITLE_ENCHANT_TARGETS).rows(4).disableAllInteractions().create();
        paintTheme(gui, 4, DyeColor.LIGHT_BLUE, DyeColor.BLACK);

        ItemStack header = wrap(Material.ENDER_EYE, "§b§lObjetivos de imbuición", List.of(
            "§7Selecciona la pieza que quieres encantar.",
            "§7Solo se muestran objetos válidos para el arcanista.",
            "§7Objetivos detectados: §f" + targets.size()
        ));
        gui.setItem(4, new GuiItem(header));

        int[] slots = {10, 11, 12, 13, 14, 15, 16};
        for (int i = 0; i < targets.size() && i < slots.length; i++) {
            MageShopService.EnchantTarget target = targets.get(i);
            gui.setItem(slots[i], new GuiItem(buildEnchantTargetItem(target), e ->
                openEnchantOffers((Player) e.getWhoClicked(), target.preview().clone(), target.source(), () -> openEnchantTargets((Player) e.getWhoClicked()))
            ));
        }

        gui.setItem(31, new GuiItem(
            MenuUtilExt.button(Material.ARROW, "§7← Volver", "§7Regresar a la torre arcana."),
            e -> openMain((Player) e.getWhoClicked())
        ));
        gui.open(player);
    }

    private void openEnchantOffers(Player player, ItemStack item, MageShopService.EnchantSource source, Runnable backAction) {
        List<MageShopConfig.EnchantOffer> offers = service.getApplicableOffers(player, item);
        Gui gui = Gui.gui().title(TITLE_ENCHANT_OFFERS).rows(4).disableAllInteractions().create();
        paintTheme(gui, 4, DyeColor.LIGHT_BLUE, DyeColor.BLACK);

        gui.setItem(4, new GuiItem(buildEnchantHeader(item, source, offers.size())));

        int[] slots = {10, 11, 12, 13, 14, 15, 16};
        for (int i = 0; i < offers.size() && i < slots.length; i++) {
            MageShopConfig.EnchantOffer offer = offers.get(i);
            gui.setItem(slots[i], new GuiItem(buildEnchantOfferItem(player, offer, item), e ->
                openEnchantConfirm((Player) e.getWhoClicked(), source, offer, backAction)
            ));
        }

        if (offers.isEmpty()) {
            gui.setItem(13, new GuiItem(MenuUtilExt.button(Material.BARRIER, "§cSin imbuiciones disponibles",
                "§7El objeto seleccionado no admite mejoras arcanas nuevas.",
                "§8Puede que ya tenga niveles iguales o superiores.")));
        }

        gui.setItem(31, new GuiItem(
            MenuUtilExt.button(Material.ARROW, "§7← Volver", "§7Regresar al paso anterior."),
            e -> backAction.run()
        ));
        gui.open(player);
    }

    private void openEnchantConfirm(Player player, MageShopService.EnchantSource source, MageShopConfig.EnchantOffer offer, Runnable backAction) {
        ItemStack sourceItem = currentItem(player, source);
        Gui gui = Gui.gui().title(TITLE_ENCHANT_CONFIRM).rows(3).disableAllInteractions().create();
        paintTheme(gui, 3, DyeColor.PURPLE, DyeColor.BLACK);

        gui.setItem(13, new GuiItem(buildEnchantPreview(sourceItem, offer, source)));
        gui.setItem(11, new GuiItem(
            MenuUtilExt.button(Material.LIME_DYE, "§aConfirmar imbuición",
                "§7Se descontarán §6" + offer.price() + " WCOIN",
                "§8La imbuición se aplica sobre el objeto actual."),
            e -> {
                Player p = (Player) e.getWhoClicked();
                MageShopService.EnchantResult result = service.applyOffer(p, source, offer.id());
                p.closeInventory();
                p.sendMessage(result.message());
            }
        ));
        gui.setItem(15, new GuiItem(
            MenuUtilExt.button(Material.RED_DYE, "§cCancelar", "§7Volver a las imbuiciones disponibles."),
            e -> backAction.run()
        ));
        gui.open(player);
    }

    private ItemStack buildStaffCategory(Player player) {
        List<WeaponDefinition> defs = service.getAllowedStaffs(player);
        List<String> lore = new ArrayList<>();
        lore.add("§7Canales para toda la rama §dMago§7.");
        lore.add("§7Catálogo disponible: §f" + defs.size() + " bastones");
        lore.add("§8────────────────────");
        defs.stream().limit(5).forEach(def -> lore.add(def.quality.color + "• " + def.displayName));
        lore.add("§8────────────────────");
        lore.add("§aClick para abrir");
        return wrap(Material.BLAZE_ROD, "§5§lBastones", lore);
    }

    private ItemStack buildSpellCategory(Player player, SpellSchool school) {
        List<SpellDefinition> spells = service.getSpellsForSchool(player, school);
        List<String> lore = new ArrayList<>();
        lore.add("§7Hechizos disponibles: §f" + spells.size());
        lore.add("§8────────────────────");
        spells.stream().limit(5).forEach(spell -> lore.add(school.color + "• " + spell.displayName));
        lore.add("§8────────────────────");
        lore.add("§aClick para abrir");
        return wrap(iconForSchool(school), school.color + "§l" + prettySchool(school), lore);
    }

    private ItemStack buildStaffForSale(Player player, WeaponDefinition definition) {
        ItemStack display = WalhallaWeaponsPlugin.getInstance().getWeaponItem().create(definition);
        ItemMeta meta = display.getItemMeta();
        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        long price = service.getStaffPrice(definition);
        lore.add("§8────────────────────");
        lore.add("§6Precio: §f" + price + " WCOIN");
        lore.add("§7Saldo: §f" + WalhallaAPI.get().getEconomy().getWcoin(player) + " WCOIN");
        lore.add(service.canUseMageShop(player)
            ? "§aClick para comprar"
            : "§cRequiere pertenecer a la rama Mago");
        meta.setLore(lore);
        display.setItemMeta(meta);
        return display;
    }

    private ItemStack buildSpellForSale(Player player, SpellDefinition spell) {
        ItemStack display = service.buildSpellPreview(spell);
        if (display == null) {
            display = new ItemStack(spell.scrollable ? Material.PAPER : Material.ENCHANTED_BOOK);
        }
        ItemMeta meta = display.getItemMeta();
        List<String> lore = meta != null && meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.add("§8────────────────────");
        lore.add("§6Precio: §f" + service.getSpellPrice(spell) + " WCOIN");
        lore.add("§7Saldo: §f" + WalhallaAPI.get().getEconomy().getWcoin(player) + " WCOIN");
        lore.add(spell.scrollable ? "§eFormato: Pergamino consumible" : "§dFormato: Grimorio persistente");
        lore.add(service.canUseMageShop(player)
            ? "§aClick para comprar"
            : "§cRequiere pertenecer a la rama Mago");
        if (meta != null) {
            meta.setLore(lore);
            display.setItemMeta(meta);
        }
        return display;
    }

    private ItemStack buildEnchantHeldEntry(Player player) {
        ItemStack held = player.getInventory().getItemInMainHand();
        List<MageShopConfig.EnchantOffer> offers = service.getApplicableOffers(player, held);
        List<String> lore = new ArrayList<>();
        lore.add("§7Imbuir el objeto que llevas en la mano principal.");
        lore.add("§7Objeto actual: §f" + MageShopService.resolveDisplayName(held));
        lore.add("§7Imbuiciones disponibles: §f" + offers.size());
        lore.add("§8────────────────────");
        lore.add(offers.isEmpty() ? "§8No hay imbuiciones válidas para el objeto actual." : "§bClick para abrir las imbuiciones disponibles");
        return wrap(Material.ENCHANTED_BOOK, "§dImbuir mano principal", lore);
    }

    private ItemStack buildEnchantTargetsEntry(Player player) {
        List<MageShopService.EnchantTarget> targets = service.getEnchantableTargets(player);
        List<String> lore = new ArrayList<>();
        lore.add("§7Revisa arma secundaria y armadura equipada.");
        lore.add("§7Objetivos detectados: §f" + targets.size());
        lore.add("§8────────────────────");
        lore.add(targets.isEmpty() ? "§8No hay piezas equipadas válidas para imbuir." : "§bClick para seleccionar la pieza a encantar");
        return wrap(Material.ENDER_EYE, "§bImbuir equipamiento", lore);
    }

    private ItemStack buildEnchantTargetItem(MageShopService.EnchantTarget target) {
        ItemStack display = target.preview().clone();
        ItemMeta meta = display.getItemMeta();
        List<String> lore = meta != null && meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.add("§8────────────────────");
        lore.add("§7Ubicación: §f" + service.describeSource(target.source()));
        lore.add("§bClick para ver imbuiciones");
        if (meta != null) {
            meta.setLore(lore);
            display.setItemMeta(meta);
        }
        return display;
    }

    private ItemStack buildEnchantHeader(ItemStack item, MageShopService.EnchantSource source, int count) {
        List<String> lore = new ArrayList<>();
        lore.add("§7Objeto objetivo: §f" + MageShopService.resolveDisplayName(item));
        lore.add("§7Ubicación: §f" + service.describeSource(source));
        lore.add("§7Imbuiciones compatibles: §f" + count);
        lore.add("§8────────────────────");
        lore.add("§dElige la runa que quieras aplicar.");
        return wrap(Material.BOOK, "§d§lMesa de Imbuición", lore);
    }

    private ItemStack buildEnchantOfferItem(Player player, MageShopConfig.EnchantOffer offer, ItemStack item) {
        ItemStack display = new ItemStack(offer.icon());
        ItemMeta meta = display.getItemMeta();
        List<String> lore = new ArrayList<>(offer.description());
        lore.add("§8────────────────────");
        offer.enchantments().forEach((enchant, level) -> lore.add("§7" + prettyEnchant(enchant) + ": §f" + level));
        lore.add("§8────────────────────");
        lore.add("§6Precio: §f" + offer.price() + " WCOIN");
        lore.add("§7Saldo: §f" + WalhallaAPI.get().getEconomy().getWcoin(player) + " WCOIN");
        lore.add("§7Objeto: §f" + MageShopService.resolveDisplayName(item));
        lore.add("§aClick para revisar");
        if (meta != null) {
            meta.setDisplayName(offer.displayName());
            meta.setLore(lore);
            display.setItemMeta(meta);
        }
        return display;
    }

    private ItemStack buildEnchantPreview(ItemStack item, MageShopConfig.EnchantOffer offer, MageShopService.EnchantSource source) {
        ItemStack display = item != null ? item.clone() : new ItemStack(Material.BARRIER);
        ItemMeta meta = display.getItemMeta();
        List<String> lore = meta != null && meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.add("§8────────────────────");
        lore.add("§7Objetivo: §f" + service.describeSource(source));
        lore.add("§7Imbuición: §d" + stripColor(offer.displayName()));
        offer.enchantments().forEach((enchant, level) -> lore.add("§7" + prettyEnchant(enchant) + ": §f" + level));
        lore.add("§6Coste: §f" + offer.price() + " WCOIN");
        if (meta != null) {
            meta.setLore(lore);
            display.setItemMeta(meta);
        }
        return display;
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

    private Component titleForSchool(SpellSchool school) {
        return switch (school) {
            case FUEGO -> TITLE_FUEGO;
            case HIELO -> TITLE_HIELO;
            case RAYO -> TITLE_RAYO;
            case ARCANO -> TITLE_ARCANO;
        };
    }

    private DyeColor accentForSchool(SpellSchool school) {
        return switch (school) {
            case FUEGO -> DyeColor.RED;
            case HIELO -> DyeColor.LIGHT_BLUE;
            case RAYO -> DyeColor.YELLOW;
            case ARCANO -> DyeColor.PURPLE;
        };
    }

    private Material iconForSchool(SpellSchool school) {
        return switch (school) {
            case FUEGO -> Material.BLAZE_POWDER;
            case HIELO -> Material.SNOWBALL;
            case RAYO -> Material.LIGHTNING_ROD;
            case ARCANO -> Material.AMETHYST_SHARD;
        };
    }

    private String prettySchool(SpellSchool school) {
        return switch (school) {
            case FUEGO -> "Fuego";
            case HIELO -> "Hielo";
            case RAYO -> "Rayo";
            case ARCANO -> "Arcano";
        };
    }

    private ItemStack currentItem(Player player, MageShopService.EnchantSource source) {
        return switch (source) {
            case MAIN_HAND -> player.getInventory().getItemInMainHand();
            case OFF_HAND -> player.getInventory().getItemInOffHand();
            case HELMET -> player.getInventory().getHelmet();
            case CHESTPLATE -> player.getInventory().getChestplate();
            case LEGGINGS -> player.getInventory().getLeggings();
            case BOOTS -> player.getInventory().getBoots();
        };
    }

    private static ItemStack wrap(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static String prettyEnchant(org.bukkit.enchantments.Enchantment enchantment) {
        String lower = enchantment.getKey().getKey().replace('_', ' ');
        String[] parts = lower.split(" ");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(' ');
        }
        return out.toString().trim();
    }

    private static String stripColor(String input) {
        return input == null ? "" : input.replaceAll("§.", "");
    }
}
