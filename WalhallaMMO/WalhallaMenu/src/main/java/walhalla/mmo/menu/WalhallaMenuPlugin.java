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
import walhalla.mmo.menu.shop.HerbalistGui;
import walhalla.mmo.menu.shop.HerbalistShopConfig;
import walhalla.mmo.menu.shop.HerbalistShopService;
import walhalla.mmo.menu.shop.MageGui;
import walhalla.mmo.menu.shop.MageShopConfig;
import walhalla.mmo.menu.shop.MageShopService;
import walhalla.mmo.menu.shop.ShopCommand;

public class WalhallaMenuPlugin extends JavaPlugin implements Listener {

    private static WalhallaMenuPlugin instance;

    private WalhallaHud hud;

    private BlacksmithShopConfig blacksmithShopConfig;
    private BlacksmithShopService blacksmithShopService;
    private BlacksmithGui blacksmithGui;

    private HerbalistShopConfig herbalistShopConfig;
    private HerbalistShopService herbalistShopService;
    private HerbalistGui herbalistGui;

    private MageShopConfig mageShopConfig;
    private MageShopService mageShopService;
    private MageGui mageGui;

    @Override
    public void onEnable() {
        instance = this;

        // Must be first: triumph-gui uses this to register its listener.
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
        TestKitCommand testKit = new TestKitCommand();
        getCommand("testkit").setExecutor(testKit);
        getCommand("testkit").setTabCompleter(testKit);

        blacksmithShopConfig = new BlacksmithShopConfig(this);
        blacksmithShopConfig.load();
        blacksmithShopService = new BlacksmithShopService(this, blacksmithShopConfig);
        blacksmithGui = new BlacksmithGui(this, blacksmithShopService);

        herbalistShopConfig = new HerbalistShopConfig(this);
        herbalistShopConfig.load();
        herbalistShopService = new HerbalistShopService(herbalistShopConfig);
        herbalistGui = new HerbalistGui(this, herbalistShopService);

        mageShopConfig = new MageShopConfig(this);
        mageShopConfig.load();
        mageShopService = new MageShopService(mageShopConfig);
        mageGui = new MageGui(this, mageShopService);

        ShopCommand shopCommand = new ShopCommand(
            blacksmithGui,
            herbalistGui,
            mageGui,
            blacksmithShopConfig,
            herbalistShopConfig,
            mageShopConfig
        );
        registerShopCommand("shop", shopCommand);
        registerShopCommand("herrero", shopCommand);
        registerShopCommand("mago", shopCommand);
        registerShopCommand("donhierbas", shopCommand);
        registerShopCommand("hierbas", shopCommand);
        registerShopCommand("boticario", shopCommand);

        getCommand("guide").setExecutor((sender, cmd, label, args) -> {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(c("&cOnly players can run this command."));
                return true;
            }
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "walhalla onboarding locate " + player.getName());
            walhalla.mmo.core.WelcomeBook.openFor(player);
            return true;
        });

        getLogger().info("WalhallaMenu enabled.");
    }

    @Override
    public void onDisable() {
        instance = null;
        if (hud != null) {
            for (Player player : getServer().getOnlinePlayers()) {
                hud.remove(player);
            }
        }
        getLogger().info("WalhallaMenu disabled.");
    }

    public static WalhallaMenuPlugin getInstance() {
        return instance;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        // Scoreboard is initialized in hud.update().
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (hud != null) {
            hud.remove(event.getPlayer());
        }
        if (blacksmithGui != null) {
            blacksmithGui.clearSelection(event.getPlayer());
        }
        if (herbalistGui != null) {
            herbalistGui.clearSelection(event.getPlayer());
        }
        if (mageGui != null) {
            mageGui.clearSession(event.getPlayer());
        }
    }

    private void registerShopCommand(String name, ShopCommand executor) {
        if (getCommand(name) == null) {
            getLogger().warning("Command '" + name + "' not found in plugin.yml.");
            return;
        }
        getCommand(name).setExecutor(executor);
        getCommand(name).setTabCompleter(executor);
    }

    private static String c(String text) {
        return text.replace('&', '\u00A7');
    }
}
