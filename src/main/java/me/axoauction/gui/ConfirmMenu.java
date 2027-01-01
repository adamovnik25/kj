package me.axoauction.gui;

import me.axoauction.AxoAuction;
import me.axoauction.Listing;
import org.bukkit.entity.Player;

final class ConfirmMenu extends Menu {
    private final String id;
    private final double price;
    private final Menu back;
    private final long openedAt = System.currentTimeMillis();
    private boolean used;

    ConfirmMenu(AxoAuction plugin, Player player, Listing listing, Menu back) {
        super(plugin, player, "confirm", 27);
        this.id = listing.id;
        this.price = listing.price;
        this.back = back;
    }

    @Override protected void draw() {
        Listing l = plugin.auctions().get(id);
        if (l == null || !l.active() || l.price != price) {
            button("cancel", c -> back.open(), "price", "-", "seller", "-", "balance", "-", "after", "-");
            return;
        }
        double balance = plugin.economy().getBalance(player);
        Object[] info = {"price", plugin.money(price), "seller", l.sellerName, "balance", plugin.money(balance),
                "after", balance < price ? "Not enough money" : plugin.money(balance - price)};
        set(13, listingIcon(l, "confirm.item-lore"), null);
        button("confirm", c -> {
            // Short guard against a double click carried over from the previous menu.
            if (used || System.currentTimeMillis() - openedAt < 400) return;
            used = true;
            plugin.auctions().purchase(player, id, price);
            back.open(); // same menu object, so the page is preserved
        }, info);
        button("cancel", c -> back.open(), info);
    }
}
