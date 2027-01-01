package me.axoauction;

import java.io.File;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import me.axoauction.gui.Menu;
import me.axoauction.gui.MenuListener;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

public final class AxoAuction extends JavaPlugin implements Listener {
    private Database database;
    private AuctionService auctions;
    private Economy economy;
    private SignInput signs;
    private final Map<UUID, PlayerData> players = new HashMap<>();
    private YamlConfiguration messages, menus, sounds, blacklist;
    private boolean refreshQueued;

    @Override public void onEnable() {
        RegisteredServiceProvider<Economy> provider = getServer().getServicesManager().getRegistration(Economy.class);
        if (provider == null) {
            getLogger().severe("No Vault economy provider found (install Vault and an economy such as EssentialsX).");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        economy = provider.getProvider();
        loadFiles();
        try {
            database = new Database(this);
        } catch (SQLException | RuntimeException e) {
            getLogger().log(Level.SEVERE, "Could not open the database", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        auctions = new AuctionService(this, database);
        signs = new SignInput(this);
        var pm = getServer().getPluginManager();
        pm.registerEvents(this, this);
        pm.registerEvents(new MenuListener(this), this);
        pm.registerEvents(signs, this);
        AhCommand command = new AhCommand(this);
        getCommand("ah").setExecutor(command);
        getCommand("ah").setTabCompleter(command);
        getServer().getScheduler().runTaskTimer(this, database::drain, 1, 1);
        getServer().getScheduler().runTaskTimer(this, auctions::expireDue, 20, 20);
        // Keeps countdowns fresh; menus update slots in place, so nothing flickers.
        getServer().getScheduler().runTaskTimer(this, this::requestRefresh, 200, 200);
        if (pm.isPluginEnabled("PlaceholderAPI")) new Placeholders(this).register();
        Bukkit.getOnlinePlayers().forEach(auctions::join);
    }

    @Override public void onDisable() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu) p.closeInventory();
        }
        if (database != null) database.close();
    }

    public void loadFiles() {
        saveDefaultConfig();
        reloadConfig();
        messages = yaml("messages.yml");
        menus = yaml("menus.yml");
        sounds = yaml("sounds.yml");
        blacklist = yaml("blacklist.yml");
    }

    private YamlConfiguration yaml(String name) {
        File file = new File(getDataFolder(), name);
        if (!file.exists()) saveResource(name, false);
        return YamlConfiguration.loadConfiguration(file);
    }

    public AuctionService auctions() { return auctions; }
    public Database database() { return database; }
    public Economy economy() { return economy; }
    public SignInput signs() { return signs; }
    public YamlConfiguration menus() { return menus; }

    public PlayerData data(UUID id) { return players.computeIfAbsent(id, k -> new PlayerData()); }

    void putData(UUID id, PlayerData data) {
        if (Bukkit.getPlayer(id) != null) { players.put(id, data); requestRefresh(); }
    }

    public String money(double amount) {
        return getConfig().getString("currency-symbol", "$") + Money.compact(amount);
    }

    public String message(String key) { return messages.getString(key, key); }

    public void msg(Player p, String key, Object... pairs) {
        if (p == null || !p.isOnline()) return;
        String body = messages.getString(key, key);
        if (!body.isEmpty()) p.sendMessage(Text.mm(messages.getString("prefix", "") + body, pairs));
    }

    public void sound(Player p, String key) {
        String name = sounds.getString(key + ".sound", "");
        if (p != null && p.isOnline() && !name.isEmpty()) {
            p.playSound(p.getLocation(), name, (float) sounds.getDouble(key + ".volume", 1), (float) sounds.getDouble(key + ".pitch", 1));
        }
    }

    /** Coalesces any number of changes into one in-place redraw of open menus on the next tick. */
    public void requestRefresh() {
        if (refreshQueued || !isEnabled()) return;
        refreshQueued = true;
        getServer().getScheduler().runTask(this, () -> {
            refreshQueued = false;
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu menu) menu.render();
            }
        });
    }

    public boolean blacklisted(ItemStack item) {
        if (item == null || item.getType().isAir()) return true;
        List<String> materials = blacklist.getStringList("materials");
        if (materials.stream().anyMatch(m -> m.equalsIgnoreCase(item.getType().name()))) return true;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        if (meta.hasDisplayName()) {
            String name = Text.plain(meta.displayName()).toLowerCase(Locale.ROOT);
            if (blacklist.getStringList("name-contains").stream().anyMatch(s -> name.contains(s.toLowerCase(Locale.ROOT)))) return true;
        }
        for (String key : blacklist.getStringList("persistent-data-keys")) {
            NamespacedKey ns = NamespacedKey.fromString(key);
            if (ns != null && meta.getPersistentDataContainer().has(ns)) return true;
        }
        // Blacklisted items cannot be smuggled inside containers.
        for (ItemStack inner : contents(item)) {
            if (inner != null && !inner.getType().isAir() && blacklisted(inner)) return true;
        }
        return false;
    }

    public static ItemStack[] contents(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof BlockStateMeta bsm && bsm.hasBlockState()
                && bsm.getBlockState() instanceof org.bukkit.block.Container container) {
            return container.getSnapshotInventory().getContents();
        }
        if (meta instanceof BundleMeta bundle) return bundle.getItems().toArray(ItemStack[]::new);
        return new ItemStack[0];
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) { auctions.join(e.getPlayer()); }

    @EventHandler public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        PlayerData data = players.remove(id);
        if (data != null) auctions.savePrefs(id, data);
    }
}
