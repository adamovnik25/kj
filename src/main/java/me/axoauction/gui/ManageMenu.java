package me.axoauction.gui;

import me.axoauction.AxoAuction;
import me.axoauction.Listing;
import me.axoauction.Money;
import org.bukkit.entity.Player;

final class ManageMenu extends Menu {
    private final String id;
    private final Menu back;

    ManageMenu(AxoAuction plugin, Player player, String id, Menu back) {
        super(plugin, player, "manage", 27);
        this.id = id;
        this.back = back;
    }

    @Override protected void draw() {
        Listing l = plugin.auctions().get(id);
        button("back", c -> back.open());
        if (l == null || !l.active()) return;
        set(13, listingIcon(l, "own.listing-lore"), null);
        button("price", c -> plugin.signs().ask(player, "New price", text -> {
            var price = Money.parse(text);
            if (price.isPresent()) plugin.auctions().changePrice(player, id, price.getAsDouble());
            else plugin.msg(player, "invalid-price");
            back.open();
        }));
        button("remove", c -> { plugin.auctions().takeBack(player, id); back.open(); });
    }
}
