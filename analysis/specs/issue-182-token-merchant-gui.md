# Spec: Issue #182 — Token merchant GUI

**Issue:** [IMPLEMENTACIÓN] GUI del mercader de tokens de dungeon
**Target model:** Haiku 4.5 (mechanical — follow the spec literally)
**Estimated effort:** 1 short session, ~200 lines
**Module:** `WalhallaDungeons`
**Branch:** master (single commit)

---

## Why this exists

`TokenManager` already tracks dungeon tokens per player (SQLite, addTokens/spendTokens work). Players accumulate them on clears but have nowhere to spend them. The CANON defines a token merchant that exchanges tokens for recipe unlocks at 3 tiers:

- 20 tokens → T3-T4 recipe unlock
- 40 tokens → T5-T6 recipe unlock
- 80 tokens → T7-T8 recipe unlock

Scope for this issue: **GUI + command to open it + token spend + recipe-unlock hook**. NPC spawning in the world is out of scope (add as `/dungeon merchant` command instead — admins place a sign or villager pointing players to the command).

---

## Files to touch

| File | Action |
|------|--------|
| `WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/merchant/TokenMerchantGui.java` | **CREATE** — builds + opens the 27-slot inventory |
| `WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/merchant/TokenMerchantListener.java` | **CREATE** — handles click events |
| `WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/DungeonCommand.java` | **MODIFY** — add `/dungeon merchant` subcommand that opens the GUI |
| `WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/WalhallaDungeonsPlugin.java` | **MODIFY** — register the listener |
| `WalhallaDungeons/src/main/resources/plugin.yml` | **VERIFY** — `/dungeon` command already declared; no change likely needed |

**NO tocar:**
- `TokenManager.java` — its API (`getTokens`, `spendTokens`, `getTokensAsync`) is already sufficient
- `DungeonDatabase` — no schema changes
- Any recipe YAML, any profession code — recipe unlock happens through `WalhallaAPI.get().getProfessions().unlockRecipe(player, recipeId)` (see "Recipe unlock hook" below)

---

## GUI layout

27-slot inventory, title `§6Token Merchant`.

```
  0  1  2  3  4  5  6  7  8
  9 10 [T3] 12 [T5] 14 [T7] 16 17
 18 19 20 21 22 23 24 25 [CLOSE]
```

- Slot 11: `DIAMOND` — "§eRecipe T3-T4 Pack", lore `§720 tokens · random recipe T3-T4`
- Slot 13: `EMERALD` — "§aRecipe T5-T6 Pack", lore `§740 tokens · random recipe T5-T6`
- Slot 15: `NETHERITE_INGOT` — "§5Recipe T7-T8 Pack", lore `§780 tokens · random recipe T7-T8`
- Slot 26: `BARRIER` — "§cClose"
- Slot 4 (top center): `PAPER` — info item, lore `§7Your balance: §b<N> tokens§r` (computed async on open)
- All other slots: filled with `GRAY_STAINED_GLASS_PANE` with display name `" "` (single space)

All clickable items must have a PersistentDataContainer tag `walhalla_merchant_tier` = `"T3T4"`, `"T5T6"`, `"T7T8"`, or `"CLOSE"`. Use this tag — never rely on slot index for dispatch (Shift+Click can move things).

---

## `TokenMerchantGui.java` — full class

```java
package walhalla.mmo.dungeons.merchant;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.dungeons.TokenManager;

import java.util.List;

public class TokenMerchantGui {

    public static final String TITLE = "§6Token Merchant";
    public static final int SIZE = 27;

    public static final NamespacedKey TIER_KEY = new NamespacedKey("walhalla", "merchant_tier");

    public static final String TAG_T3T4  = "T3T4";
    public static final String TAG_T5T6  = "T5T6";
    public static final String TAG_T7T8  = "T7T8";
    public static final String TAG_CLOSE = "CLOSE";

    public static final int COST_T3T4 = 20;
    public static final int COST_T5T6 = 40;
    public static final int COST_T7T8 = 80;

    private final Plugin plugin;
    private final TokenManager tokenManager;

    public TokenMerchantGui(Plugin plugin, TokenManager tokenManager) {
        this.plugin = plugin;
        this.tokenManager = tokenManager;
    }

    public void open(Player player) {
        // Read tokens async, then open on main
        tokenManager.getTokensAsync(player.getUniqueId(), tokens -> {
            if (!player.isOnline()) return;
            Inventory inv = Bukkit.createInventory(null, SIZE, TITLE);
            fillFiller(inv);
            inv.setItem(4,  infoItem(tokens));
            inv.setItem(11, offerItem(Material.DIAMOND,          "§eRecipe T3-T4 Pack", COST_T3T4, TAG_T3T4));
            inv.setItem(13, offerItem(Material.EMERALD,          "§aRecipe T5-T6 Pack", COST_T5T6, TAG_T5T6));
            inv.setItem(15, offerItem(Material.NETHERITE_INGOT,  "§5Recipe T7-T8 Pack", COST_T7T8, TAG_T7T8));
            inv.setItem(26, closeItem());
            player.openInventory(inv);
        });
    }

    private void fillFiller(Inventory inv) {
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) { meta.setDisplayName(" "); pane.setItemMeta(meta); }
        for (int i = 0; i < SIZE; i++) inv.setItem(i, pane);
    }

    private ItemStack infoItem(long tokens) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§fYour balance");
            meta.setLore(List.of("§7" + tokens + " dungeon tokens"));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack offerItem(Material mat, String name, int cost, String tag) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(List.of(
                "§7Cost: §b" + cost + " tokens",
                "§7Click to purchase a random recipe."
            ));
            meta.getPersistentDataContainer().set(TIER_KEY, PersistentDataType.STRING, tag);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack closeItem() {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§cClose");
            meta.getPersistentDataContainer().set(TIER_KEY, PersistentDataType.STRING, TAG_CLOSE);
            item.setItemMeta(meta);
        }
        return item;
    }
}
```

---

## `TokenMerchantListener.java` — full class

```java
package walhalla.mmo.dungeons.merchant;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.dungeons.TokenManager;

public class TokenMerchantListener implements Listener {

    private final Plugin plugin;
    private final TokenManager tokenManager;
    private final TokenMerchantGui gui;

    public TokenMerchantListener(Plugin plugin, TokenManager tokenManager, TokenMerchantGui gui) {
        this.plugin = plugin;
        this.tokenManager = tokenManager;
        this.gui = gui;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!TokenMerchantGui.TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);   // lock the whole GUI
        if (!(event.getWhoClicked() instanceof Player player)) return;

        ItemStack current = event.getCurrentItem();
        if (current == null) return;
        ItemMeta meta = current.getItemMeta();
        if (meta == null) return;
        String tag = meta.getPersistentDataContainer()
            .get(TokenMerchantGui.TIER_KEY, PersistentDataType.STRING);
        if (tag == null) return;

        if (TokenMerchantGui.TAG_CLOSE.equals(tag)) {
            player.closeInventory();
            return;
        }

        int cost = switch (tag) {
            case TokenMerchantGui.TAG_T3T4 -> TokenMerchantGui.COST_T3T4;
            case TokenMerchantGui.TAG_T5T6 -> TokenMerchantGui.COST_T5T6;
            case TokenMerchantGui.TAG_T7T8 -> TokenMerchantGui.COST_T7T8;
            default -> -1;
        };
        if (cost < 0) return;

        int tierLow  = switch (tag) {
            case TokenMerchantGui.TAG_T3T4 -> 3;
            case TokenMerchantGui.TAG_T5T6 -> 5;
            default /* T7T8 */              -> 7;
        };
        int tierHigh = tierLow + 1;

        purchaseAsync(player, tag, cost, tierLow, tierHigh);
    }

    /**
     * Prevent shift-dragging items into the GUI.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (!TokenMerchantGui.TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);
    }

    private void purchaseAsync(Player player, String tag, int cost, int tierLow, int tierHigh) {
        // Close immediately to prevent double-click race
        player.closeInventory();

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean spent = tokenManager.spendTokens(player.getUniqueId(), cost);
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (!spent) {
                    player.sendMessage("§cNot enough tokens — you need " + cost + ".");
                    return;
                }
                String recipeId = grantRandomRecipe(player, tierLow, tierHigh);
                if (recipeId == null) {
                    // Refund on grant failure
                    Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                        // addTokens is on TokenManager — call via its DB; we have no direct addTokens,
                        // so emit through rewardDirect for symmetry:
                        tokenManager.rewardDirect(player, 0, cost, "merchant_refund:" + tag);
                    });
                    player.sendMessage("§cCould not grant recipe — tokens refunded.");
                    return;
                }
                player.sendMessage("§aUnlocked recipe §e" + recipeId + " §a(-§b" + cost + " tokens§a).");
            });
        });
    }

    /**
     * Grants a random recipe in [tierLow..tierHigh]. Returns the recipe ID or null on failure.
     *
     * Integration point: WalhallaAPI.get().getProfessions() must expose:
     *   - pickRandomRecipeInTierRange(int lo, int hi, UUID playerUuid) -> String  (null if none left)
     *   - unlockRecipe(Player player, String recipeId) -> boolean
     *
     * If either method is missing, ADD stubs to WalhallaProfessions API that log
     * "TODO: wire merchant grant" and return null. Don't ship a broken flow.
     */
    private String grantRandomRecipe(Player player, int tierLow, int tierHigh) {
        try {
            var prof = walhalla.mmo.core.api.WalhallaAPI.get().getProfessions();
            String recipeId = prof.pickRandomRecipeInTierRange(tierLow, tierHigh, player.getUniqueId());
            if (recipeId == null) return null;
            boolean ok = prof.unlockRecipe(player, recipeId);
            return ok ? recipeId : null;
        } catch (RuntimeException | LinkageError e) {
            plugin.getLogger().warning("Token merchant: recipe grant failed — " + e.getMessage());
            return null;
        }
    }
}
```

### CRITICAL: `WalhallaAPI.getProfessions()` integration

Before writing `TokenMerchantListener`, verify `WalhallaAPI.get().getProfessions()` and its two methods exist. Run:

```bash
grep -rn "getProfessions\|pickRandomRecipeInTierRange\|unlockRecipe" WalhallaMMO/WalhallaCore/src/main/java/ WalhallaMMO/WalhallaProfessions/src/main/java/
```

**If `getProfessions()` does not exist on WalhallaAPI:** stop and file this as a blocker. Do not synthesize a fake API — the merchant relies on recipe unlock being a real cross-module operation.

**If the API exists but the methods don't:** add them to the Professions API interface and its implementation. Read `WalhallaProfessions/src/main/java/walhalla/mmo/professions/api/` (or equivalent) and add:

```java
String pickRandomRecipeInTierRange(int tierLowInclusive, int tierHighInclusive, UUID playerUuid);
boolean unlockRecipe(Player player, String recipeId);
```

Implementation: scan `crafting.yml` recipes, filter by `tier` in `[lo, hi]`, exclude ones the player already has unlocked (if unlock state is tracked — else don't exclude), pick uniformly at random. `unlockRecipe` delegates to whatever unlock mechanism exists (grep for existing recipe-unlock code first).

Flag clearly in your commit message if you had to extend the Professions API.

---

## `DungeonCommand.java` — add subcommand

Find the main switch on args[0]. Add a case:

```java
case "merchant" -> {
    if (!(sender instanceof Player player)) {
        sender.sendMessage("§cPlayers only.");
        return true;
    }
    gui.open(player);   // `gui` is TokenMerchantGui, injected via constructor
    return true;
}
```

Add `TokenMerchantGui` as a constructor arg on `DungeonCommand` and pass it in from the plugin.

Also add `"merchant"` to the tab-completion list.

---

## `WalhallaDungeonsPlugin.java` — wiring

After `tokenManager` is created:

```java
TokenMerchantGui merchantGui = new TokenMerchantGui(this, tokenManager);
getServer().getPluginManager().registerEvents(
    new TokenMerchantListener(this, tokenManager, merchantGui), this);

// When constructing DungeonCommand:
DungeonCommand cmd = new DungeonCommand(/* existing args */, merchantGui);
```

---

## `plugin.yml`

Verify `/dungeon` command block already supports free-form subcommands (it should — existing subcommands like `tower`, `abandon`, etc. flow through `DungeonCommand`). No change expected.

If a `permissions:` block restricts `/dungeon merchant`, add:
```yaml
walhalla.dungeon.merchant:
  default: true
  description: Access the dungeon token merchant
```

---

## Threading rules

- GUI opens from main thread only.
- Token balance read: `getTokensAsync` (already handles async correctly).
- Token spend: `spendTokens` is synchronous DB — wrap in `runTaskAsynchronously` before calling; then schedule user-facing messages back to main.
- `InventoryClickEvent` must `setCancelled(true)` IMMEDIATELY, before any async dispatch, to block item transfer.
- `player.closeInventory()` called before the async spend avoids double-click exploiting.

---

## Build & acceptance

```bash
cd WalhallaMMO
mvn package -DskipTests -pl WalhallaDungeons -am --no-transfer-progress
```

BUILD SUCCESS required.

### In-game acceptance
1. Player with 0 tokens runs `/dungeon merchant` → GUI opens, info item shows "0 dungeon tokens".
2. Click any tier → "Not enough tokens — you need N." No balance change.
3. Admin gives 80 tokens via the existing reward mechanism → reopen GUI → info shows 80.
4. Click T7-T8 tile → inventory closes → chat: "Unlocked recipe §e<id> (-80 tokens)." → balance now 0.
5. Click again with 0 balance → rejected.
6. Try to shift-click an item from player inventory INTO the GUI → blocked (onDrag / click-cancel).
7. Double-click spam T3-T4 with exactly 20 tokens → should spend exactly once (closeInventory + async spend gates it).

---

## Commit message

```
feat(WalhallaDungeons): token merchant GUI (closes #182)

- /dungeon merchant opens a 27-slot inventory with 3 tier packs (T3-T4 / T5-T6 / T7-T8)
- Spends 20/40/80 tokens for a random recipe in the matching tier range
- Refunds tokens on grant failure
- PersistentDataContainer tags drive dispatch (not slot index)
- InventoryClick + InventoryDrag cancelled to prevent item theft
```

---

## Ring fence — DO NOT

- Do NOT spawn a Villager NPC or any world entity. Command-based entry only, for this issue.
- Do NOT add a configurable cost in YAML. Hardcoded 20/40/80 per CANON.
- Do NOT add a cooldown between purchases.
- Do NOT change the tier math (T3-T4 = low 3, T5-T6 = low 5, T7-T8 = low 7).
- Do NOT touch `TokenManager.java` or `DungeonDatabase.java`.
- Do NOT create a new branch. Single commit to master.
