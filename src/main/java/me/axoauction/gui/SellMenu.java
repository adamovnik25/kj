package me.axoauction.gui;

import me.axoauction.AxoAuction;
import me.axoauction.Database;
import me.axoauction.Listing;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class SellMenu extends Menu {
    private final int slot;
    private final ItemStack item;
    private final double price;
    private String average = "No sales yet";
    private String suggested = "No sales yet";
    private boolean requested, used;

    public SellMenu(AxoAuction plugin, Player player, int slot, ItemStack item, double price) {
        super(plugin, player, "sell", 27);
        this.slot = slot;
        this.item = item;
        this.price = price;
    }

    @Override protected void draw() {
        if (!requested) {
            requested = true;
            String key = Listing.itemKey(item);
            plugin.database().async(c -> Database.averageUnit(c, key), stats -> {
                if (stats[1] > 0) {
                    average = plugin.money(stats[0]);
                    suggested = plugin.money(stats[0] * item.getAmount());
                    plugin.requestRefresh();
                }
            }, null);
        }
        Object[] info = {"price", plugin.money(price), "fee", plugin.money(plugin.auctions().fee(player, price)),
                "tax", plugin.getConfig().getDouble("fees.sales-tax-percent"), "average", average, "suggested", suggested,
                "hours", plugin.getConfig().getLong("listings.duration-hours", 24)};
        set(13, item.clone(), null);
        button("info", null, info);
        button("confirm", c -> {
            if (used) return;
            used = true;
            player.closeInventory();
            plugin.auctions().list(player, slot, item, price);
        }, info);
        button("cancel", c -> player.closeInventory(), info);
    }
}
