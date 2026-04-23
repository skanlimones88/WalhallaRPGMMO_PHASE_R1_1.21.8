package walhalla.mmo.core.stats.sources;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import walhalla.mmo.core.stats.Stat;
import walhalla.mmo.core.stats.StatSource;

import java.util.Locale;

/**
 * Reads the entity's equipment (mainhand + off-hand + 4 armor slots) and sums
 * the stat value stored in each item's {@link PersistentDataContainer} under
 * the namespaced key {@code walhalla:stat:<STAT>} (lowercase stat name,
 * {@link PersistentDataType#DOUBLE}).
 *
 * <p>This lets gear carry stats without the plugin knowing about specific items:
 * any weapon / armor / artifact that a crafting or loot system writes these PDC
 * entries into will automatically feed the stats pipeline. One
 * {@code EquipmentStatSource} instance is registered per stat.</p>
 */
public final class EquipmentStatSource implements StatSource {

    /** Shared prefix used by all equipment-borne stat PDC keys. */
    public static final String NAMESPACE = "walhalla";
    public static final String KEY_PREFIX = "stat_";

    private final Stat stat;
    private final NamespacedKey key;

    public EquipmentStatSource(Stat stat) {
        this.stat = stat;
        // PDC keys are lowercase a-z0-9_ — enum names satisfy the regex when lower-cased.
        this.key = new NamespacedKey(NAMESPACE, KEY_PREFIX + stat.name().toLowerCase(Locale.ROOT));
    }

    public Stat stat() { return stat; }
    public NamespacedKey key() { return key; }

    @Override
    public double contribute(LivingEntity entity) {
        EntityEquipment eq = entity.getEquipment();
        if (eq == null) return 0.0D;

        double sum = 0.0D;
        sum += read(eq.getItemInMainHand());
        sum += read(eq.getItemInOffHand());
        sum += read(eq.getHelmet());
        sum += read(eq.getChestplate());
        sum += read(eq.getLeggings());
        sum += read(eq.getBoots());
        return sum;
    }

    private double read(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return 0.0D;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return 0.0D;
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        Double v = pdc.get(key, PersistentDataType.DOUBLE);
        return v == null ? 0.0D : v;
    }
}
