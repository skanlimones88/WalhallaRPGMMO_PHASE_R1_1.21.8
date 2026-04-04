package walhalla.mmo.menu;

import dev.triumphteam.gui.TriumphGui;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.menu.shop.BlacksmithGui;
import walhalla.mmo.menu.shop.BlacksmithShopConfig;
import walhalla.mmo.menu.shop.BlacksmithShopService;
import walhalla.mmo.menu.shop.BranchMarketGui;
import walhalla.mmo.menu.shop.ShopCommand;

public class WalhallaMenuPlugin extends JavaPlugin implements Listener {

    private static WalhallaMenuPlugin instance;
    private WalhallaHud hud;
    private BlacksmithShopConfig blacksmithShopConfig;
    private BlacksmithShopService blacksmithShopService;
    private BlacksmithGui blacksmithGui;
    private BranchMarketGui branchMarketGui;

    @Override
    public void onEnable() {
        instance = this;
        // Must be first — triumph-gui uses this to register its GuiListener
        TriumphGui.init(this);

        MenuTriggerItem triggerItem = new MenuTriggerItem(this);

        hud = new WalhallaHud(this);
        hud.start();

        getServer().getPluginManager().registerEvents(new MenuListener(), this);
        getServer().getPluginManager().registerEvents(new MenuTriggerListener(triggerItem), this);
        getServer().getPluginManager().registerEvents(new BranchSelectionListener(), this);
        getServer().getPluginManager().registerEvents(new FirstJoinBranchOnboardingListener(this), this);
        getServer().getPluginManager().registerEvents(new OnboardingAssistListener(this), this);
        getServer().getPluginManager().registerEvents(new ResourcePackStatusListener(this), this);
        getServer().getPluginManager().registerEvents(this, this);
        getCommand("menu").setExecutor(new MenuCommand());
        RpgMenuCommand rpg = new RpgMenuCommand();
        getCommand("rpg").setExecutor(rpg);
        getCommand("rpg").setTabCompleter(rpg);
        getCommand("branch").setExecutor(rpg);
        getCommand("branch").setTabCompleter(rpg);
        TestKitCommand tk = new TestKitCommand();
        getCommand("testkit").setExecutor(tk);
        getCommand("testkit").setTabCompleter(tk);
        blacksmithShopConfig = new BlacksmithShopConfig(this);
        blacksmithShopConfig.load();
        blacksmithShopService = new BlacksmithShopService(this, blacksmithShopConfig);
        blacksmithGui = new BlacksmithGui(this, blacksmithShopService);
        branchMarketGui = new BranchMarketGui(blacksmithShopService);
        ShopCommand shopCommand = new ShopCommand(
            blacksmithGui,
            branchMarketGui,
            blacksmithShopConfig,
            blacksmithShopService
        );
        getCommand("shop").setExecutor(shopCommand);
        getCommand("shop").setTabCompleter(shopCommand);
        getCommand("herrero").setExecutor(shopCommand);
        getCommand("herrero").setTabCompleter(shopCommand);

        getCommand("guide").setExecutor((sender, cmd, label, args) -> {
            if (!(sender instanceof org.bukkit.entity.Player p)) {
                sender.sendMessage("§cSolo jugadores."); return true;
            }
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                "walhalla onboarding locate " + p.getName());
            walhalla.mmo.core.WelcomeBook.openFor(p);
            return true;
        });
        getLogger().info("WalhallaMenu enabled.");
    }

    @Override
    public void onDisable() {
        instance = null;
        // Clean up scoreboards for all online players
        if (hud != null) {
            for (Player p : getServer().getOnlinePlayers()) {
                hud.remove(p);
            }
        }
        getLogger().info("WalhallaMenu disabled.");
    }

    public static WalhallaMenuPlugin getInstance() { return instance; }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        // Scoreboard is lazily initialized in hud.update() — no extra action needed
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        if (hud != null) hud.remove(e.getPlayer());
        if (blacksmithGui != null) blacksmithGui.clearSelection(e.getPlayer());
    }
}
