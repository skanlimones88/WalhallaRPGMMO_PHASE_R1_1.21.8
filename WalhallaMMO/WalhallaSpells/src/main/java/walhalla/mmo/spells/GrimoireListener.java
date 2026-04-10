package walhalla.mmo.spells;

import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.spells.model.SpellDefinition;

import net.kyori.adventure.text.Component;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/**
 * Handles Grimoire right-click: casts the bound non-scrollable spell.
 * Persistent item — does NOT consume the Grimoire on use.
 * Shares SpellListener.castSpell() (package-private) for unified casting logic.
 */
public class GrimoireListener implements Listener {

    private final GrimoireItem    grimoireItem;
    private final SpellRegistry   registry;
    private final ManaManager     manaManager;
    private final SpellListener   spellListener;
    private final SpellCooldownManager cooldownManager;

    public GrimoireListener(GrimoireItem grimoireItem, SpellRegistry registry,
                            ManaManager manaManager, SpellListener spellListener,
                            SpellCooldownManager cooldownManager) {
        this.grimoireItem  = grimoireItem;
        this.registry      = registry;
        this.manaManager   = manaManager;
        this.spellListener = spellListener;
        this.cooldownManager = cooldownManager;
    }

    // ── Right-click: cast bound spell ─────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player p = e.getPlayer();
        ItemStack held = p.getInventory().getItemInMainHand();
        if (!grimoireItem.isGrimoire(held)) return;

        e.setCancelled(true);

        String spellId = grimoireItem.getSpellId(held).orElse(null);
        if (spellId == null) return;

        SpellDefinition spell = registry.get(spellId).orElse(null);
        if (spell == null) {
            p.sendMessage("§cEste grimorio contiene un hechizo desconocido.");
            return;
        }

        // Check STAFF affinity tier
        if (spell.minAffinityTier > 0) {
            PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(p);
            if (profile == null) {
                p.sendMessage("§cTus datos aún están cargando. Intenta de nuevo.");
                return;
            }
            int tier = WalhallaAPI.get().getWeaponPath().getAffinityTier(profile, "STAFF");
            if (tier < spell.minAffinityTier) {
                p.sendMessage("§cNecesitas afinidad STAFF tier §e" + spell.minAffinityTier
                    + " §cpara usar este grimorio. (Actual: §e" + tier + "§c)");
                return;
            }
        }

        // Check cooldown
        UUID uuid = p.getUniqueId();
        if (isOnCooldown(uuid, spellId)) {
            long remaining = cooldownRemaining(uuid, spellId);
            p.sendMessage("§c" + spell.displayName + " §7— §e" + (remaining / 1000) + "s§7 restantes.");
            return;
        }

        // Consume mana upfront; refund if cast cannot execute.
        boolean spentMana = false;
        if (spell.manaCost > 0) {
            if (!manaManager.consume(uuid, spell.manaCost)) {
                p.sendMessage("§cManá insuficiente. §8(" + manaManager.getMana(uuid)
                    + "§8/§c" + spell.manaCost + " MP)");
                return;
            }
            spentMana = true;
        }

        boolean casted = spellListener.castSpell(p, spell);
        if (!casted) {
            if (spentMana) manaManager.restore(uuid, spell.manaCost);
            return;
        }

        // Set cooldown only after successful cast.
        setCooldown(uuid, spellId, spell.cooldownTicks);
        p.sendActionBar(Component.text(spell.school.color + spell.displayName + " §7(grimorio)"));
    }

    // ── Cleanup on quit ───────────────────────────────────────────────────────

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        cooldownManager.clear(e.getPlayer().getUniqueId());
    }

    // ── Cooldown helpers ──────────────────────────────────────────────────────

    private boolean isOnCooldown(UUID uuid, String spellId) {
        return cooldownManager.isOnCooldown(uuid, spellId);
    }

    private long cooldownRemaining(UUID uuid, String spellId) {
        return cooldownManager.remainingMs(uuid, spellId);
    }

    private void setCooldown(UUID uuid, String spellId, int ticks) {
        cooldownManager.setCooldown(uuid, spellId, ticks);
    }
}
