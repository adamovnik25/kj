package me.axoauction.gui;

import java.util.List;
import me.axoauction.AxoAuction;
import me.axoauction.Listing;
import org.bukkit.entity.Player;

/** Own active listings, or expired items waiting for collection. */
public final class OwnMenu extends Menu {
    private final boolean expired;
    private int page;

    public OwnMenu(AxoAuction plugin, Player player, boolean expired) {
        super(plugin, player, expired ? "expired" : "own", 54);
        this.expired = expired;
    }

    @Override protected void draw() {
        List<Listing> list = plugin.auctions().own(player.getUniqueId(), expired);
        String lore = expired ? "expired.listing-lore" : "own.listing-lore";
        page = paginate(list, page, (slot, l) -> set(slot, listingIcon(l, lore), click -> {
            if (!expired) new ManageMenu(plugin, player, l.id, this).open();
            else if (click.isRightClick()) plugin.auctions().relist(player, l.id);
            else plugin.auctions().takeBack(player, l.id);
        }));
        pager(page, list.size(), to -> { page = to; render(); });
        button("back", c -> new BrowseMenu(plugin, player, BrowseMenu.Mode.ALL).open());
        button("collect", c -> new CollectMenu(plugin, player).open());
    }
}
