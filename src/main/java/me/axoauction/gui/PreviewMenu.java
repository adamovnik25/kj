package me.axoauction.gui;

import me.axoauction.AxoAuction;
import me.axoauction.Listing;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Read-only view of a shulker box or bundle. */
final class PreviewMenu extends Menu {
    private final ItemStack[] contents;
    private final Menu back;

    PreviewMenu(AxoAuction plugin, Player player, Listing listing, Menu back) {
        super(plugin, player, "preview", 54);
        this.contents = AxoAuction.contents(listing.item());
        this.back = back;
    }

    @Override protected void draw() {
        for (int i = 0; i < Math.min(45, contents.length); i++) {
            if (contents[i] != null && !contents[i].getType().isAir()) set(i, contents[i].clone(), null);
        }
        button("back", c -> back.open());
    }
}
