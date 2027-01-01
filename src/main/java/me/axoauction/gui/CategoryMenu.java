package me.axoauction.gui;

import me.axoauction.AxoAuction;
import me.axoauction.Category;
import me.axoauction.PlayerData;
import me.axoauction.Text;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

final class CategoryMenu extends Menu {
    CategoryMenu(AxoAuction plugin, Player player) { super(plugin, player, "categories", 27); }

    @Override protected void draw() {
        PlayerData d = plugin.data(player.getUniqueId());
        for (Category category : Category.values()) {
            ItemStack icon = new ItemStack(category.icon);
            ItemMeta meta = icon.getItemMeta();
            meta.displayName(Text.mm("<aqua>" + Text.smallCaps(category.label)));
            meta.lore(java.util.List.of(Text.mm(d.category == category ? "<green>Selected" : "<gray>Click to select")));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
            set(category.ordinal(), icon, c -> {
                d.category = category;
                plugin.auctions().savePrefs(player.getUniqueId(), d);
                new BrowseMenu(plugin, player, BrowseMenu.Mode.ALL).open();
            });
        }
        button("favorites", c -> new BrowseMenu(plugin, player, BrowseMenu.Mode.FAVORITES).open());
        button("recent", c -> new BrowseMenu(plugin, player, BrowseMenu.Mode.RECENT).open());
        button("back", c -> new BrowseMenu(plugin, player, BrowseMenu.Mode.ALL).open());
    }
}
