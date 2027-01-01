package me.axoauction.gui;

import java.util.List;
import java.util.UUID;
import me.axoauction.AxoAuction;
import me.axoauction.Claim;
import me.axoauction.Database;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class CollectMenu extends Menu {
    private List<Claim> claims = List.of();
    private int page;

    public CollectMenu(AxoAuction plugin, Player player) {
        super(plugin, player, "collect", 54);
        load();
    }

    private void load() {
        UUID owner = player.getUniqueId();
        plugin.database().async(c -> Database.loadClaims(c, owner), result -> {
            claims = result;
            render();
        }, null);
    }

    @Override protected void draw() {
        page = paginate(claims, page, (slot, claim) -> {
            ItemStack icon = claim.isMoney() ? new ItemStack(Material.GOLD_INGOT) : ItemStack.deserializeBytes(claim.item());
            set(slot, decorate(icon, plugin.menus().getStringList("collect.entry-lore"), "reason", claim.reason(),
                    "value", claim.isMoney() ? plugin.money(claim.money()) : ""), c -> {
                plugin.auctions().claim(claim);
                load(); // queued behind the delete, so the list reflects the result
            });
        });
        pager(page, claims.size(), to -> { page = to; render(); });
        button("back", c -> new BrowseMenu(plugin, player, BrowseMenu.Mode.ALL).open());
    }
}
