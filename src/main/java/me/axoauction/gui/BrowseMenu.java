package me.axoauction.gui;

import java.util.List;
import me.axoauction.AxoAuction;
import me.axoauction.Category;
import me.axoauction.Listing;
import me.axoauction.PlayerData;
import me.axoauction.SortType;
import org.bukkit.Tag;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;

public final class BrowseMenu extends Menu {
    public enum Mode { ALL, FAVORITES, RECENT, ADMIN }

    private final Mode mode;
    private int page;

    public BrowseMenu(AxoAuction plugin, Player player, Mode mode) {
        super(plugin, player, mode == Mode.ADMIN ? "admin" : "browse", 54);
        this.mode = mode;
    }

    public static void search(AxoAuction plugin, Player p, String query) {
        PlayerData d = plugin.data(p.getUniqueId());
        d.search = query.length() > 64 ? query.substring(0, 64) : query.trim();
        plugin.auctions().savePrefs(p.getUniqueId(), d);
        new BrowseMenu(plugin, p, Mode.ALL).open();
    }

    @Override protected void draw() {
        PlayerData d = plugin.data(player.getUniqueId());
        List<Listing> list = switch (mode) {
            case ALL -> plugin.auctions().view(d.sort, d.category, d.search);
            case ADMIN -> plugin.auctions().view(SortType.RECENT, Category.ALL, "");
            case FAVORITES -> plugin.auctions().byIds(d.favorites);
            case RECENT -> plugin.auctions().byIds(d.recent);
        };
        String lore = mode == Mode.ADMIN ? "admin.listing-lore" : "browse.listing-lore";
        page = paginate(list, page, (slot, l) -> set(slot, listingIcon(l, lore), click -> clickListing(l.id, click)));
        pager(page, list.size(), to -> { page = to; render(); });

        button("sort", c -> {
            SortType[] all = SortType.values();
            d.sort = all[(d.sort.ordinal() + (c.isRightClick() ? all.length - 1 : 1)) % all.length];
            page = 0;
            changedPrefs(d);
        }, "sort", d.sort.label);
        button("categories", c -> new CategoryMenu(plugin, player).open(), "category", d.category.label);
        button("search", c -> {
            if (c.isRightClick()) { d.search = ""; page = 0; changedPrefs(d); }
            else plugin.signs().ask(player, "Search items", q -> search(plugin, player, q));
        }, "query", d.search.isEmpty() ? "none" : d.search);
        button("refresh", c -> { plugin.sound(player, "click"); render(); }, "count", list.size());
        button("listings", c -> new OwnMenu(plugin, player, false).open());
        button("expired", c -> new OwnMenu(plugin, player, true).open());
        button("history", c -> new HistoryMenu(plugin, player).open());
    }

    private void changedPrefs(PlayerData d) {
        plugin.sound(player, "click");
        plugin.auctions().savePrefs(player.getUniqueId(), d);
        render();
    }

    private void clickListing(String id, ClickType click) {
        Listing l = plugin.auctions().get(id);
        if (l == null || !l.active()) { plugin.msg(player, "unavailable"); render(); return; }
        if (mode == Mode.ADMIN) {
            if (click == ClickType.LEFT) plugin.auctions().adminRemove(player, id, false);
            else if (click == ClickType.SHIFT_RIGHT) plugin.auctions().adminRemove(player, id, true);
            else inspect(l);
        } else if (click == ClickType.SHIFT_RIGHT) {
            plugin.auctions().toggleFavorite(player, id);
        } else if (click == ClickType.RIGHT) {
            inspect(l);
        } else if (l.seller.equals(player.getUniqueId())) {
            new ManageMenu(plugin, player, id, this).open();
        } else {
            new ConfirmMenu(plugin, player, l, this).open();
        }
    }

    private void inspect(Listing l) {
        plugin.auctions().viewed(player, l.id);
        boolean container = Tag.SHULKER_BOXES.isTagged(l.item().getType()) || l.item().getType().name().endsWith("BUNDLE");
        if (container) new PreviewMenu(plugin, player, l, this).open();
        else new ConfirmMenu(plugin, player, l, this).open();
    }
}
