package me.axoauction.gui;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import me.axoauction.AxoAuction;
import me.axoauction.Database;
import me.axoauction.PlayerData;
import me.axoauction.Sale;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class HistoryMenu extends Menu {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());
    private List<Sale> sales = List.of();
    private int page;

    public HistoryMenu(AxoAuction plugin, Player player) {
        super(plugin, player, "history", 54);
        UUID owner = player.getUniqueId();
        plugin.database().async(c -> Database.loadHistory(c, owner), result -> {
            sales = result;
            render();
        }, null);
    }

    @Override protected void draw() {
        page = paginate(sales, page, (slot, s) -> {
            boolean sold = s.seller().equals(player.getUniqueId());
            set(slot, decorate(ItemStack.deserializeBytes(s.item()),
                    plugin.menus().getStringList(sold ? "history.sold-lore" : "history.bought-lore"),
                    "price", plugin.money(sold ? s.price() - s.tax() : s.price()), "tax", plugin.money(s.tax()),
                    "seller", s.sellerName(), "buyer", s.buyerName(), "date", DATE.format(Instant.ofEpochMilli(s.time()))), null);
        });
        pager(page, sales.size(), to -> { page = to; render(); });
        PlayerData d = plugin.data(player.getUniqueId());
        button("stats", null, "earned", plugin.money(d.earned), "spent", plugin.money(d.spent), "sold", d.sold);
        button("back", c -> new BrowseMenu(plugin, player, BrowseMenu.Mode.ALL).open());
    }
}
