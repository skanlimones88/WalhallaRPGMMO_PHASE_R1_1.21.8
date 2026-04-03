package walhalla.mmo.market.gui;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

public enum MarketCategory {
    ALL("Todo", Material.NETHER_STAR),
    WEAPONS("Armas", Material.IRON_SWORD),
    ARMOR("Armadura", Material.IRON_CHESTPLATE),
    TOOLS("Herramientas", Material.IRON_PICKAXE),
    CONSUMABLES("Consumibles", Material.GOLDEN_CARROT),
    MATERIALS("Materiales", Material.IRON_INGOT),
    BLOCKS("Bloques", Material.STONE),
    MISC("Varios", Material.CHEST);

    private final String display;
    private final Material icon;

    MarketCategory(String display, Material icon) {
        this.display = display;
        this.icon = icon;
    }

    public String getDisplay() {
        return display;
    }

    public Material getIcon() {
        return icon;
    }

    public MarketCategory next() {
        MarketCategory[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public boolean matches(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return false;
        if (this == ALL) return true;
        Material type = stack.getType();
        String name = type.name();

        return switch (this) {
            case WEAPONS -> name.endsWith("_SWORD") || name.endsWith("_AXE") || name.equals("MACE")
                || name.equals("BOW") || name.equals("CROSSBOW") || name.equals("TRIDENT");
            case ARMOR -> name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE")
                || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS")
                || name.equals("SHIELD") || name.equals("ELYTRA");
            case TOOLS -> name.endsWith("_PICKAXE") || name.endsWith("_SHOVEL")
                || name.endsWith("_HOE") || name.equals("SHEARS")
                || name.equals("FISHING_ROD") || name.equals("FLINT_AND_STEEL")
                || name.equals("BRUSH") || name.equals("COMPASS");
            case CONSUMABLES -> type.isEdible() || name.endsWith("_POTION") || name.equals("POTION")
                || name.equals("SPLASH_POTION") || name.equals("LINGERING_POTION")
                || name.equals("MILK_BUCKET") || name.equals("HONEY_BOTTLE")
                || name.equals("GOLDEN_APPLE") || name.equals("ENCHANTED_GOLDEN_APPLE");
            case MATERIALS -> !type.isBlock() && (name.contains("INGOT") || name.contains("NUGGET")
                || name.startsWith("RAW_") || name.contains("GEM") || name.contains("SHARD")
                || name.contains("CRYSTAL") || name.contains("PEARL") || name.contains("BLAZE_ROD")
                || name.contains("STRING") || name.contains("LEATHER") || name.contains("HIDE")
                || name.contains("FEATHER") || name.contains("BONE") || name.contains("DUST")
                || name.contains("POWDER") || name.contains("CLAW") || name.contains("TOOTH")
                || name.contains("FANG") || name.contains("SCALE"));
            case BLOCKS -> type.isBlock();
            case MISC -> true;
            case ALL -> true;
        };
    }
}
