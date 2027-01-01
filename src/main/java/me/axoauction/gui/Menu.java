package me.axoauction.gui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import me.axoauction.AxoAuction;
import me.axoauction.Listing;
import me.axoauction.Text;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Base for all read-only menus. Subclasses draw in {@link #draw()}; slots are only rewritten when they change. */
public abstract class Menu implements InventoryHolder {
    protected final AxoAuction plugin;
    protected final Player player;
    private final String key;
    private final Inventory inventory;
    private final Map<Integer, ItemStack> frame = new HashMap<>();
    private final Map<Integer, Consumer<ClickType>> actions = new HashMap<>();

    protected Menu(AxoAuction plugin, Player player, String key, int size) {
        this.plugin = plugin;
        this.player = player;
        this.key = key;
        String title = plugin.menus().getString(key + ".title", key);
        this.inventory = Bukkit.createInventory(this, size, Text.mm(Text.smallCaps(title)));
    }

    protected abstract void draw();

    public final void render() {
        frame.clear();
        actions.clear();
        draw();
        for (int i = 0; i < inventory.getSize(); i++) {
            ItemStack next = frame.get(i);
            if (!Objects.equals(inventory.getItem(i), next)) inventory.setItem(i, next);
        }
    }

    public final void open() {
        render();
        player.openInventory(inventory);
    }

    @Override public Inventory getInventory() { return inventory; }
    public Player player() { return player; }
    Consumer<ClickType> action(int slot) { return actions.get(slot); }

    protected void set(int slot, ItemStack item, Consumer<ClickType> action) {
        if (slot < 0 || slot >= inventory.getSize()) return;
        frame.put(slot, item);
        if (action != null) actions.put(slot, action); else actions.remove(slot);
    }

    /** Places a button defined in menus.yml under {@code <menu>.buttons.<name>}. */
    protected void button(String name, Consumer<ClickType> action, Object... pairs) {
        ConfigurationSection s = plugin.menus().getConfigurationSection(key + ".buttons." + name);
        if (s == null) return;
        Material material = Material.matchMaterial(s.getString("material", "STONE"));
        ItemStack item = new ItemStack(material == null ? Material.STONE : material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Text.mm(Text.smallCaps(s.getString("name", name)), pairs));
        meta.lore(s.getStringList("lore").stream().map(line -> Text.mm(line, pairs)).toList());
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        set(s.getInt("slot"), item, action);
    }

    protected static ItemStack decorate(ItemStack source, List<String> lines, Object... pairs) {
        ItemStack copy = source.clone();
        ItemMeta meta = copy.getItemMeta();
        if (meta == null) return copy;
        List<Component> lore = new ArrayList<>();
        if (meta.hasLore()) lore.addAll(meta.lore());
        for (String line : lines) lore.add(Text.mm(line, pairs));
        meta.lore(lore);
        copy.setItemMeta(meta);
        return copy;
    }

    /** Display copy of a listing with the lore block from menus.yml appended. */
    protected ItemStack listingIcon(Listing l, String loreKey) {
        long left = l.expires - System.currentTimeMillis();
        boolean urgent = left < plugin.getConfig().getLong("listings.warning-minutes", 60) * 60_000L;
        String time = !l.active() ? "Expired" : Text.duration(left);
        List<String> lines = plugin.menus().getStringList(loreKey).stream()
                .map(s -> urgent ? s.replace("<white>{time}", "<red>{time}") : s).toList();
        return decorate(l.item(), lines, "price", plugin.money(l.price), "unit", plugin.money(l.unitPrice()),
                "seller", l.sellerName, "time", time,
                "favorite", plugin.data(player.getUniqueId()).favorites.contains(l.id) ? "★ Favorite" : "");
    }

    /** Draws one page of a list into slots 0-44 and returns the clamped page. */
    protected <T> int paginate(List<T> items, int page, java.util.function.BiConsumer<Integer, T> drawer) {
        int pages = Math.max(1, (items.size() + 44) / 45);
        int current = Math.clamp(page, 0, pages - 1);
        for (int i = current * 45; i < Math.min(items.size(), current * 45 + 45); i++) drawer.accept(i - current * 45, items.get(i));
        return current;
    }

    protected void pager(int page, int size, java.util.function.IntConsumer go) {
        int pages = Math.max(1, (size + 44) / 45);
        if (page > 0) button("previous", c -> { plugin.sound(player, "page"); go.accept(page - 1); }, "page", page + 1, "pages", pages);
        if (page < pages - 1) button("next", c -> { plugin.sound(player, "page"); go.accept(page + 1); }, "page", page + 1, "pages", pages);
    }
}
