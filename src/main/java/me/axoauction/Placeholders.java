package me.axoauction;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/** %axoauction_active|limit|earned|spent|sold% */
final class Placeholders extends PlaceholderExpansion {
    private final AxoAuction plugin;

    Placeholders(AxoAuction plugin) { this.plugin = plugin; }

    @Override public String getIdentifier() { return "axoauction"; }
    @Override public String getAuthor() { return "AxoAuction"; }
    @Override public String getVersion() { return "1.0.0"; }
    @Override public boolean persist() { return true; }

    @Override public String onRequest(OfflinePlayer offline, String params) {
        if (offline == null || offline.getPlayer() == null) return "";
        var player = offline.getPlayer();
        PlayerData d = plugin.data(player.getUniqueId());
        return switch (params.toLowerCase(java.util.Locale.ROOT)) {
            case "active" -> String.valueOf(plugin.auctions().activeCount(player.getUniqueId()));
            case "limit" -> plugin.auctions().limit(player) == Integer.MAX_VALUE ? "∞" : String.valueOf(plugin.auctions().limit(player));
            case "earned" -> plugin.money(d.earned);
            case "spent" -> plugin.money(d.spent);
            case "sold" -> String.valueOf(d.sold);
            default -> null;
        };
    }
}
