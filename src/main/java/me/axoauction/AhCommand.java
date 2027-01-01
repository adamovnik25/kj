package me.axoauction;

import java.util.List;
import java.util.Locale;
import me.axoauction.gui.BrowseMenu;
import me.axoauction.gui.CollectMenu;
import me.axoauction.gui.HistoryMenu;
import me.axoauction.gui.OwnMenu;
import me.axoauction.gui.SellMenu;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

final class AhCommand implements TabExecutor {
    private static final List<String> SUBS = List.of("sell", "search", "listings", "expired", "history", "collect",
            "favorites", "recent", "stats", "help");
    private final AxoAuction plugin;

    AhCommand(AxoAuction plugin) { this.plugin = plugin; }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload")) {
            if (!sender.hasPermission("axoauction.reload")) sender.sendMessage(Text.mm(plugin.message("no-permission")));
            else {
                plugin.loadFiles();
                plugin.requestRefresh();
                sender.sendMessage(Text.mm(plugin.message("reloaded")));
            }
            return true;
        }
        if (!(sender instanceof Player p)) { sender.sendMessage("Only players can use this command."); return true; }
        if (!p.hasPermission("axoauction.use")) { plugin.msg(p, "no-permission"); return true; }
        switch (sub) {
            case "" -> new BrowseMenu(plugin, p, BrowseMenu.Mode.ALL).open();
            case "sell" -> sell(p, args);
            case "search" -> {
                if (args.length > 1) BrowseMenu.search(plugin, p, String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)));
                else plugin.signs().ask(p, "Search items", q -> BrowseMenu.search(plugin, p, q));
            }
            case "listings" -> new OwnMenu(plugin, p, false).open();
            case "expired" -> new OwnMenu(plugin, p, true).open();
            case "history" -> new HistoryMenu(plugin, p).open();
            case "collect" -> new CollectMenu(plugin, p).open();
            case "favorites" -> new BrowseMenu(plugin, p, BrowseMenu.Mode.FAVORITES).open();
            case "recent" -> new BrowseMenu(plugin, p, BrowseMenu.Mode.RECENT).open();
            case "admin" -> {
                if (p.hasPermission("axoauction.admin")) new BrowseMenu(plugin, p, BrowseMenu.Mode.ADMIN).open();
                else plugin.msg(p, "no-permission");
            }
            case "stats" -> {
                PlayerData d = plugin.data(p.getUniqueId());
                plugin.msg(p, "stats", "earned", plugin.money(d.earned), "spent", plugin.money(d.spent), "sold", d.sold);
            }
            default -> plugin.msg(p, "help");
        }
        return true;
    }

    private void sell(Player p, String[] args) {
        if (!p.hasPermission("axoauction.sell")) { plugin.msg(p, "no-permission"); return; }
        int slot = p.getInventory().getHeldItemSlot();
        ItemStack held = p.getInventory().getItem(slot);
        if (held == null || held.getType().isAir()) { plugin.msg(p, "hold-item"); return; }
        if (plugin.blacklisted(held)) { plugin.msg(p, "blacklisted"); return; }
        var price = args.length >= 2 ? Money.parse(args[1]) : java.util.OptionalDouble.empty();
        if (price.isEmpty()) { plugin.msg(p, "sell-usage"); return; }
        int amount = held.getAmount();
        if (args.length >= 3) {
            try { amount = Integer.parseInt(args[2]); } catch (NumberFormatException e) { amount = -1; }
        }
        if (amount < 1 || amount > held.getAmount()) { plugin.msg(p, "bad-amount", "max", held.getAmount()); return; }
        ItemStack selling = held.clone();
        selling.setAmount(amount);
        new SellMenu(plugin, p, slot, selling, price.getAsDouble()).open();
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            var all = new java.util.ArrayList<>(SUBS);
            if (sender.hasPermission("axoauction.admin")) all.add("admin");
            if (sender.hasPermission("axoauction.reload")) all.add("reload");
            return all.stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("sell")) return List.of("1000", "10k", "1.5m");
        return List.of();
    }
}
