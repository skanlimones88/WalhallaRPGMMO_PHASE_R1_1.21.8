package walhalla.mmo.menu;

import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/**
 * /testkit [player]
 *
 * Gives a full tester package:
 *  - All 5 legendary weapons (one per weapon path)
 *  - 3x every spell scroll (all schools)
 *  - Full Protection IV Netherite armor
 *  - 64 Golden Apples + 16 Enchanted Golden Apples
 *  - 50,000 WCOIN + 10,000 WCRAFT
 *  - Max weapon affinity (5,000 pts) for all 5 paths → Tier 4
 *  - All branches unlocked
 *  - Default subrama set for every weapon path
 *  - 5,000 Gloria
 */
public class TestKitCommand implements CommandExecutor, TabCompleter {

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("walhalla.admin")) {
            sender.sendMessage("§cNo tienes permiso.");
            return true;
        }

        Player target;
        if (args.length >= 1) {
            target = Bukkit.getPlayer(args[0]);
            if (target == null) { sender.sendMessage("§cJugador no encontrado o no está online."); return true; }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            sender.sendMessage("§cEspecifica un jugador: /testkit <jugador>"); return true;
        }

        giveKit(target);
        target.sendTitle("§6§lTest Kit", "§aTodo desbloqueado!", 10, 50, 10);
        target.sendMessage("§6[TestKit] §fKit completo recibido. Comandos de prueba:");
        target.sendMessage("§7─── Armas ───────────────────────────────────");
        target.sendMessage("§e/weapon give <id>  §8|  §e/weapon list  §8|  §e/weapon inspect");
        target.sendMessage("§7─── Mods §8(sostén arma, click derecho con chip) ───");
        target.sendMessage("§e/weaponmod list  §8|  §e/weaponmod inspect  §8|  §e/weaponmod give <id>");
        target.sendMessage("§7─── Skills §8(sostén arma Walhalla) ────────────");
        target.sendMessage("§a[Q]§7 Skill 1  §a[F]§7 Skill 2  §a[Shift+Click]§7 Skill 3  §a[Shift+F]§7 Skill 4");
        target.sendMessage("§7─── Admin ───────────────────────────────────");
        target.sendMessage("§e/walhalla info <jug>  §8|  §e/walhalla affinity <jug> <arma> <pts>");
        target.sendMessage("§e/walhalla addbranch <jug> <rama>  §8|  §e/walhalla setcoins <jug> wcoin <amt>");
        target.sendMessage("§e/skills info  §8|  §e/daily  §8|  §e/guild  §8|  §e/party");

        if (!target.equals(sender))
            sender.sendMessage("§a[TestKit] Kit entregado a §f" + target.getName() + "§a.");
        return true;
    }

    private void giveKit(Player p) {
        UUID uuid = p.getUniqueId();

        // ── Economy ───────────────────────────────────────────────────────────
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(p);
        if (profile != null) {
            profile.setWcoin(50_000);
            profile.setWcraft(10_000);
            profile.markDirty();
        }

        // ── All 5 legendary weapons ───────────────────────────────────────────
        var wPlugin = p.getServer().getPluginManager().getPlugin("WalhallaWeapons");
        if (wPlugin instanceof walhalla.mmo.weapons.WalhallaWeaponsPlugin wp) {
            for (String id : List.of("valkyrie_fang", "ragnarok_axe", "mjolnir", "yggdrasil_bow", "staff_of_ymir")) {
                wp.getRegistry().get(id).ifPresent(def ->
                    p.getInventory().addItem(wp.getWeaponItem().create(def)));
            }
        }

        // ── All spell scrolls (3 of each) ─────────────────────────────────────
        var sPlugin = p.getServer().getPluginManager().getPlugin("WalhallaSpells");
        if (sPlugin instanceof walhalla.mmo.spells.WalhallaSpellsPlugin sp) {
            for (var spell : sp.getSpellRegistry().getScrollable()) {
                ItemStack scroll = sp.getScrollItem().create(spell);
                scroll.setAmount(3);
                p.getInventory().addItem(scroll);
            }
        }

        // ── 2x each weapon mod chip ───────────────────────────────────────────
        var modsPlugin = p.getServer().getPluginManager().getPlugin("WalhallaWeaponMods");
        if (modsPlugin instanceof walhalla.mmo.weaponmods.WalhallaWeaponModsPlugin mp) {
            for (var mod : mp.getRegistry().getAll()) {
                ItemStack chip = mp.getModItem().create(mod);
                chip.setAmount(2);
                p.getInventory().addItem(chip);
            }
        }

        // ── Netherite armor (Protection IV, Unbreaking III) ───────────────────
        p.getInventory().setHelmet(    enchant(Material.NETHERITE_HELMET));
        p.getInventory().setChestplate(enchant(Material.NETHERITE_CHESTPLATE));
        p.getInventory().setLeggings(  enchant(Material.NETHERITE_LEGGINGS));
        p.getInventory().setBoots(     enchant(Material.NETHERITE_BOOTS));

        // ── Food ──────────────────────────────────────────────────────────────
        p.getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE, 64));
        p.getInventory().addItem(new ItemStack(Material.ENCHANTED_GOLDEN_APPLE, 16));

        // ── Max weapon affinity (Tier 4 = 5,000 pts) ─────────────────────────
        if (profile != null) {
            for (String wk : List.of("SWORD", "AXE", "HAMMER", "BOW", "STAFF")) {
                profile.addWeaponAffinity(wk, 5_000);
            }
            // Unlock all branches if none selected
            if (!profile.hasBranchesSelected()) {
                Set<Branch> all = new HashSet<>(Arrays.asList(Branch.values()));
                profile.selectBranches(all);
            } else {
                for (Branch b : Branch.values()) profile.addBranch(b);
            }
            profile.markDirty();
        }

        // ── Set first subrama for every weapon path ───────────────────────────
        var skPlugin = p.getServer().getPluginManager().getPlugin("WalhallaSkills");
        if (skPlugin instanceof walhalla.mmo.skills.WalhallaSkillsPlugin skp) {
            var subMgr = skp.getSkillEngine().getSubramaManager();
            for (Map.Entry<String, String[]> e : walhalla.mmo.skills.SubramaManager.OPTIONS.entrySet()) {
                subMgr.resetSubrama(uuid, e.getKey());
                String selected = e.getValue()[0];
                subMgr.setSubrama(uuid, e.getKey(), selected);
                if ("STAFF".equals(e.getKey())
                    && sPlugin instanceof walhalla.mmo.spells.WalhallaSpellsPlugin sp) {
                    sp.notifyStaffSubrama(uuid, selected);
                }
            }
        }

        // ── Gloria ────────────────────────────────────────────────────────────
        var evPlugin = p.getServer().getPluginManager().getPlugin("WalhallaEvents");
        if (evPlugin instanceof walhalla.mmo.events.WalhallaEventsPlugin ep) {
            ep.getGloriaManager().award(uuid, 5_000, "testkit");
        }

        // ── Welcome guide book (give + auto-open) ────────────────────────────
        p.getInventory().addItem(walhalla.mmo.core.WelcomeBook.create());
        walhalla.mmo.core.WelcomeBook.openFor(p);

        // ── Health / hunger ───────────────────────────────────────────────────
        var maxHp = p.getAttribute(Attribute.MAX_HEALTH);
        if (maxHp != null) p.setHealth(maxHp.getValue());
        p.setFoodLevel(20);
        p.setSaturation(20f);
    }

    private ItemStack enchant(Material mat) {
        ItemStack item = new ItemStack(mat);
        item.addUnsafeEnchantment(Enchantment.PROTECTION, 4);
        item.addUnsafeEnchantment(Enchantment.UNBREAKING, 3);
        return item;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) {
            return Bukkit.getOnlinePlayers().stream()
                .map(Player::getName)
                .filter(n -> n.toLowerCase().startsWith(args[0].toLowerCase()))
                .toList();
        }
        return List.of();
    }
}
