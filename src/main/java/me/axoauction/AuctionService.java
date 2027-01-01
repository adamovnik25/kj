package me.axoauction;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.permissions.PermissionAttachmentInfo;

/**
 * Listing cache and every money/item movement. All public methods run on the main thread.
 * An item or payment always has exactly one owner record: a listing, a claim, or a player.
 */
public final class AuctionService {
    private final AxoAuction plugin;
    private final Database db;
    private final Map<String, Listing> listings = new HashMap<>();
    private final Map<String, List<Listing>> viewCache = new HashMap<>();
    private final Set<String> locks = new HashSet<>();
    private final Set<String> claimLocks = new HashSet<>();
    private final Set<UUID> busy = new HashSet<>();
    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private boolean ready;

    public AuctionService(AxoAuction plugin, Database db) {
        this.plugin = plugin;
        this.db = db;
        db.async(Database::loadListings, loaded -> {
            loaded.forEach(l -> listings.put(l.id, l));
            ready = true;
            changed();
            plugin.getLogger().info("Loaded " + loaded.size() + " listings");
        }, null);
    }

    public boolean ready() { return ready; }
    public Listing get(String id) { return listings.get(id); }

    private void changed() {
        viewCache.clear();
        plugin.requestRefresh();
    }

    public List<Listing> view(SortType sort, Category category, String search) {
        return viewCache.computeIfAbsent(sort + "|" + category + "|" + search, k -> {
            if (viewCache.size() > 200) viewCache.clear();
            return listings.values().stream().filter(Listing::active)
                    .filter(l -> category == Category.ALL || l.category == category)
                    .filter(l -> l.matches(search)).sorted(sort.comparator).toList();
        });
    }

    public List<Listing> own(UUID seller, boolean expired) {
        return listings.values().stream().filter(l -> l.seller.equals(seller) && l.active() != expired)
                .sorted(SortType.RECENT.comparator).toList();
    }

    public int activeCount(UUID seller) { return own(seller, false).size(); }

    public int limit(Player p) {
        if (p.hasPermission("axoauction.limit.unlimited")) return Integer.MAX_VALUE;
        int best = plugin.getConfig().getInt("listings.default-limit", 3);
        for (PermissionAttachmentInfo info : p.getEffectivePermissions()) {
            String perm = info.getPermission();
            if (info.getValue() && perm.startsWith("axoauction.limit.")) {
                try { best = Math.max(best, Integer.parseInt(perm.substring(17))); } catch (NumberFormatException ignored) { }
            }
        }
        return best;
    }

    public double fee(Player p, double price) {
        return p.hasPermission("axoauction.bypass.tax") ? 0 : Money.round(
                plugin.getConfig().getDouble("fees.listing-flat") + price * plugin.getConfig().getDouble("fees.listing-percent") / 100);
    }

    public void expireDue() {
        if (!ready) return;
        boolean any = false;
        long now = System.currentTimeMillis();
        for (Listing l : listings.values()) {
            if (!l.expired && l.expires <= now && !locks.contains(l.id)) {
                l.expired = true;
                any = true;
                db.update("UPDATE listings SET state='EXPIRED' WHERE id=? AND state='ACTIVE'", l.id);
                Player seller = Bukkit.getPlayer(l.seller);
                if (seller != null) plugin.msg(seller, "listing-expired", "item", Text.plain(l.item().effectiveName()));
            }
        }
        if (any) changed();
    }

    private boolean fail(Player p, String key, Object... args) {
        plugin.msg(p, key, args);
        plugin.sound(p, "error");
        return false;
    }

    private boolean checkTrader(Player p) {
        if (!ready) return fail(p, "loading");
        if (busy.contains(p.getUniqueId())) return fail(p, "busy");
        GameMode mode = p.getGameMode();
        if (plugin.getConfig().getStringList("blocked-gamemodes").contains(mode.name())) return fail(p, "gamemode");
        return true;
    }

    /** Shared checks for listing and relisting. */
    private boolean checkListing(Player p, ItemStack item, double price) {
        if (!checkTrader(p)) return false;
        if (!p.hasPermission("axoauction.sell")) return fail(p, "no-permission");
        if (plugin.blacklisted(item)) return fail(p, "blacklisted");
        double min = plugin.getConfig().getDouble("price.min"), max = plugin.getConfig().getDouble("price.max");
        if (!Double.isFinite(price) || price <= 0 || price < min || price > max) {
            return fail(p, "price-range", "min", plugin.money(min), "max", plugin.money(max));
        }
        if (activeCount(p.getUniqueId()) >= limit(p)) return fail(p, "limit", "limit", limit(p));
        long wait = cooldowns.getOrDefault(p.getUniqueId(), 0L) - System.currentTimeMillis();
        if (wait > 0 && !p.hasPermission("axoauction.bypass.cooldown")) return fail(p, "cooldown", "time", Text.duration(wait + 999));
        if (!plugin.economy().has(p, fee(p, price))) return fail(p, "no-money-fee", "fee", plugin.money(fee(p, price)));
        return true;
    }

    private boolean charge(Player p, double amount) {
        return amount <= 0 || plugin.economy().withdrawPlayer(p, amount).transactionSuccess();
    }

    private void startCooldown(UUID id) {
        cooldowns.put(id, System.currentTimeMillis() + plugin.getConfig().getLong("listings.cooldown-seconds") * 1000);
    }

    private long durationMillis() {
        return Math.max(1, plugin.getConfig().getLong("listings.duration-hours", 24)) * 3_600_000L;
    }

    /** Lists {@code expected.getAmount()} items from the given inventory slot. */
    public boolean list(Player p, int slot, ItemStack expected, double price) {
        ItemStack current = p.getInventory().getItem(slot);
        if (current == null || !current.isSimilar(expected) || current.getAmount() < expected.getAmount()) return fail(p, "item-changed");
        if (!checkListing(p, expected, price)) return false;
        double fee = fee(p, price);
        if (!charge(p, fee)) return fail(p, "economy-error");

        ItemStack sold = current.clone();
        sold.setAmount(expected.getAmount());
        int left = current.getAmount() - expected.getAmount();
        if (left == 0) p.getInventory().setItem(slot, null); else current.setAmount(left);

        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        Listing l = new Listing(UUID.randomUUID().toString(), id, p.getName(), sold, price, now, now + durationMillis(), false);
        byte[] bytes = sold.serializeAsBytes();
        busy.add(id);
        startCooldown(id);
        db.async(c -> Database.exec(c, "INSERT INTO listings VALUES (?,?,?,?,?,?,?,'ACTIVE')",
                l.id, id.toString(), l.sellerName, bytes, l.price, l.created, l.expires), ok -> {
            busy.remove(id);
            listings.put(l.id, l);
            changed();
            plugin.msg(p, "listed", "price", plugin.money(price), "fee", plugin.money(fee));
            plugin.sound(p, "listing");
        }, () -> {
            busy.remove(id);
            if (fee > 0) settle(Claim.money(id, fee, "Listing fee refund"), true);
            settle(Claim.item(id, bytes, "Failed listing"), true);
            fail(p, "database-error");
        });
        return true;
    }

    public void purchase(Player buyer, String listingId, double shownPrice) {
        if (!checkTrader(buyer)) return;
        Listing l = listings.get(listingId);
        if (l == null || !l.active() || locks.contains(listingId)) { fail(buyer, "unavailable"); return; }
        if (l.seller.equals(buyer.getUniqueId())) { fail(buyer, "own-item"); return; }
        if (l.price != shownPrice) { fail(buyer, "price-changed"); return; }
        double price = l.price;
        if (!plugin.economy().has(buyer, price)) { fail(buyer, "no-money"); return; }

        UUID buyerId = buyer.getUniqueId();
        locks.add(listingId);
        busy.add(buyerId);
        Runnable release = () -> { locks.remove(listingId); busy.remove(buyerId); };
        db.async(c -> Database.exec(c, "UPDATE listings SET state='RESERVED' WHERE id=? AND state='ACTIVE' AND price=?", listingId, price), rows -> {
            if (rows != 1) {
                release.run();
                listings.remove(listingId);
                changed();
                fail(buyer, "unavailable");
                return;
            }
            if (!buyer.isOnline() || !plugin.economy().has(buyer, price) || !charge(buyer, price)) {
                db.update("UPDATE listings SET state='ACTIVE' WHERE id=? AND state='RESERVED'", listingId);
                release.run();
                fail(buyer, "no-money");
                return;
            }
            completeSale(buyer, l, release);
        }, () -> { release.run(); fail(buyer, "database-error"); });
    }

    private void completeSale(Player buyer, Listing l, Runnable release) {
        Player seller = Bukkit.getPlayer(l.seller);
        boolean exempt = seller != null && seller.hasPermission("axoauction.bypass.tax");
        double tax = exempt ? 0 : Money.round(l.price * Math.clamp(plugin.getConfig().getDouble("fees.sales-tax-percent"), 0, 100) / 100);
        double proceeds = Money.round(l.price - tax);
        byte[] bytes = l.item().serializeAsBytes();
        Claim delivery = Claim.item(buyer.getUniqueId(), bytes, "Auction purchase");
        Claim payment = Claim.money(l.seller, proceeds, "Auction sale");
        UUID buyerId = buyer.getUniqueId();
        String buyerName = buyer.getName(), itemName = Text.plain(l.item().effectiveName());
        listings.remove(l.id);
        changed();

        // Listing removal, both deliveries and the history row commit together or not at all.
        db.async(c -> Database.transaction(c, t -> {
            Database.exec(t, "DELETE FROM listings WHERE id=?", l.id);
            Database.insertClaim(t, delivery);
            Database.insertClaim(t, payment);
            Database.exec(t, "INSERT INTO history VALUES (?,?,?,?,?,?,?,?,?,?,?,?)", UUID.randomUUID().toString(), l.seller.toString(), l.sellerName,
                    buyerId.toString(), buyerName, bytes, l.itemKey, l.amount(), l.price, tax, System.currentTimeMillis(), seller == null ? 0 : 1);
            return true;
        }), ok -> {
            release.run();
            PlayerData bd = plugin.data(buyerId);
            bd.spent += l.price;
            if (seller != null) {
                PlayerData sd = plugin.data(l.seller);
                sd.earned += proceeds;
                sd.sold++;
                if (seller.isOnline()) {
                    plugin.msg(seller, "sold", "item", itemName, "amount", l.amount(), "buyer", buyerName, "price", plugin.money(proceeds));
                    plugin.sound(seller, "sold");
                }
            }
            plugin.msg(buyer, "bought", "item", itemName, "amount", l.amount(), "price", plugin.money(l.price));
            plugin.sound(buyer, "purchase");
            claim(payment);
            claim(delivery);
        }, () -> {
            release.run();
            settle(Claim.money(buyerId, l.price, "Purchase refund"), true);
            listings.put(l.id, l);
            db.update("UPDATE listings SET state='ACTIVE' WHERE id=? AND state='RESERVED'", l.id);
            changed();
            fail(buyer, "database-error");
        });
    }

    /** Persists a claim, optionally delivering it right away. */
    private void settle(Claim claim, boolean deliver) {
        db.async(c -> { Database.insertClaim(c, claim); return true; }, ok -> { if (deliver) claim(claim); }, null);
    }

    /** Delete first, then hand over: a claim can never be paid twice. */
    public void claim(Claim claim) {
        if (!claim.isMoney()) {
            Player p = Bukkit.getPlayer(claim.owner());
            if (p == null) return;
            if (!fits(p, ItemStack.deserializeBytes(claim.item()))) { plugin.msg(p, "inventory-full"); return; }
        }
        if (!claimLocks.add(claim.id())) return;
        db.async(c -> Database.exec(c, "DELETE FROM claims WHERE id=?", claim.id()), rows -> {
            claimLocks.remove(claim.id());
            if (rows != 1) return;
            if (claim.isMoney()) {
                if (!plugin.economy().depositPlayer(Bukkit.getOfflinePlayer(claim.owner()), claim.money()).transactionSuccess()) settle(claim, false);
            } else {
                Player p = Bukkit.getPlayer(claim.owner());
                ItemStack item = ItemStack.deserializeBytes(claim.item());
                if (p == null || !fits(p, item)) settle(claim, false);
                else p.getInventory().addItem(item).values()
                        .forEach(rest -> settle(Claim.item(claim.owner(), rest.serializeAsBytes(), claim.reason()), false));
            }
            plugin.requestRefresh();
        }, () -> claimLocks.remove(claim.id()));
    }

    private static boolean fits(Player p, ItemStack item) {
        int room = 0;
        for (ItemStack slot : p.getInventory().getStorageContents()) {
            if (slot == null || slot.getType().isAir()) room += item.getMaxStackSize();
            else if (slot.isSimilar(item)) room += Math.max(0, item.getMaxStackSize() - slot.getAmount());
        }
        return room >= item.getAmount();
    }

    /** Cancels an active listing or collects an expired one. */
    public void takeBack(Player p, String listingId) {
        if (!checkTrader(p)) return;
        Listing l = listings.get(listingId);
        if (l == null || !l.seller.equals(p.getUniqueId()) || !locks.add(listingId)) { fail(p, "unavailable"); return; }
        Claim back = Claim.item(l.seller, l.item().serializeAsBytes(), "Returned listing");
        db.async(c -> Database.transaction(c, t -> {
            if (Database.exec(t, "DELETE FROM listings WHERE id=? AND state<>'RESERVED'", listingId) != 1) return false;
            Database.insertClaim(t, back);
            return true;
        }), ok -> {
            locks.remove(listingId);
            listings.remove(listingId);
            changed();
            if (ok) { plugin.msg(p, "returned"); claim(back); }
        }, () -> { locks.remove(listingId); fail(p, "database-error"); });
    }

    public void relist(Player p, String listingId) {
        Listing l = listings.get(listingId);
        if (l == null || l.active() || !l.seller.equals(p.getUniqueId()) || locks.contains(listingId)) { fail(p, "unavailable"); return; }
        if (!checkListing(p, l.item(), l.price)) return;
        UUID owner = p.getUniqueId();
        double fee = fee(p, l.price);
        if (!charge(p, fee)) { fail(p, "economy-error"); return; }
        long now = System.currentTimeMillis(), until = now + durationMillis();
        locks.add(listingId);
        busy.add(owner); // keeps parallel relists from exceeding the limit
        startCooldown(owner);
        Runnable refund = () -> {
            locks.remove(listingId);
            busy.remove(owner);
            if (fee > 0) settle(Claim.money(l.seller, fee, "Listing fee refund"), true);
            fail(p, "database-error");
        };
        db.async(c -> Database.exec(c, "UPDATE listings SET state='ACTIVE', created=?, expires=? WHERE id=? AND state<>'RESERVED'", now, until, listingId), rows -> {
            if (rows != 1) { refund.run(); return; }
            locks.remove(listingId);
            busy.remove(owner);
            l.created = now;
            l.expires = until;
            l.expired = false;
            changed();
            plugin.msg(p, "listed", "price", plugin.money(l.price), "fee", plugin.money(fee));
            plugin.sound(p, "listing");
        }, refund);
    }

    public void changePrice(Player p, String listingId, double price) {
        if (!checkTrader(p)) return;
        Listing l = listings.get(listingId);
        double min = plugin.getConfig().getDouble("price.min"), max = plugin.getConfig().getDouble("price.max");
        if (l == null || !l.active() || !l.seller.equals(p.getUniqueId()) || locks.contains(listingId)) { fail(p, "unavailable"); return; }
        if (price < min || price > max) { fail(p, "price-range", "min", plugin.money(min), "max", plugin.money(max)); return; }
        // Raising the price costs the extra percentage fee, so a cheap listing cannot dodge it.
        double extra = Math.max(0, Money.round(fee(p, price) - fee(p, l.price)));
        if (!plugin.economy().has(p, extra) || !charge(p, extra)) { fail(p, "no-money-fee", "fee", plugin.money(extra)); return; }
        locks.add(listingId);
        Runnable refund = () -> {
            locks.remove(listingId);
            if (extra > 0) settle(Claim.money(l.seller, extra, "Listing fee refund"), true);
            fail(p, "database-error");
        };
        db.async(c -> Database.exec(c, "UPDATE listings SET price=? WHERE id=? AND state='ACTIVE'", price, listingId), rows -> {
            if (rows != 1) { refund.run(); return; }
            locks.remove(listingId);
            l.price = price;
            changed();
            plugin.msg(p, "price-updated", "price", plugin.money(price));
        }, refund);
    }

    /** Admin action: return a listing to its seller's expired items, or delete it permanently. */
    public void adminRemove(Player admin, String listingId, boolean delete) {
        Listing l = listings.get(listingId);
        if (!admin.hasPermission("axoauction.admin") || l == null || !locks.add(listingId)) { fail(admin, "unavailable"); return; }
        String sql = delete ? "DELETE FROM listings WHERE id=? AND state<>'RESERVED'" : "UPDATE listings SET state='EXPIRED' WHERE id=? AND state<>'RESERVED'";
        db.async(c -> Database.exec(c, sql, listingId), rows -> {
            locks.remove(listingId);
            if (rows != 1) return;
            if (delete) listings.remove(listingId); else l.expired = true;
            plugin.getLogger().info(admin.getName() + (delete ? " deleted " : " removed ") + "listing " + listingId + " of " + l.sellerName);
            changed();
            plugin.msg(admin, "admin-removed");
        }, () -> locks.remove(listingId));
    }

    /** Runs on join: load preferences, report offline sales and deliver pending money. */
    public void join(Player p) {
        UUID id = p.getUniqueId();
        db.async(c -> Database.loadPlayer(c, id), d -> plugin.putData(id, d), null);
        db.async(this.unseen(id), unseen -> {
            if (unseen[0] > 0 && p.isOnline()) {
                plugin.msg(p, "offline-sales", "count", (int) unseen[0], "total", plugin.money(unseen[1]));
                plugin.sound(p, "sold");
            }
        }, null);
        db.async(c -> Database.loadClaims(c, id), claims -> {
            claims.stream().filter(Claim::isMoney).forEach(this::claim);
            if (claims.stream().anyMatch(cl -> !cl.isMoney()) && p.isOnline()) plugin.msg(p, "pending-items");
        }, null);
    }

    private Database.Work<double[]> unseen(UUID id) {
        return c -> {
            double[] out = new double[2];
            try (PreparedStatement q = c.prepareStatement("SELECT COUNT(*), COALESCE(SUM(price-tax),0) FROM history WHERE seller=? AND seen=0")) {
                q.setString(1, id.toString());
                try (ResultSet r = q.executeQuery()) {
                    if (r.next()) { out[0] = r.getInt(1); out[1] = r.getDouble(2); }
                }
            }
            Database.exec(c, "UPDATE history SET seen=1 WHERE seller=?", id.toString());
            return out;
        };
    }

    public void toggleFavorite(Player p, String listingId) {
        PlayerData d = plugin.data(p.getUniqueId());
        String id = p.getUniqueId().toString();
        if (d.favorites.remove(listingId)) {
            db.update("DELETE FROM favorites WHERE uuid=? AND listing=?", id, listingId);
            plugin.msg(p, "favorite-removed");
        } else {
            d.favorites.add(listingId);
            db.update("REPLACE INTO favorites VALUES (?,?)", id, listingId);
            plugin.msg(p, "favorite-added");
        }
        plugin.requestRefresh();
    }

    public void viewed(Player p, String listingId) {
        PlayerData d = plugin.data(p.getUniqueId());
        d.recent.remove(listingId);
        d.recent.add(0, listingId);
        if (d.recent.size() > 45) d.recent.remove(d.recent.size() - 1);
        db.update("REPLACE INTO recent VALUES (?,?,?)", p.getUniqueId().toString(), listingId, System.currentTimeMillis());
    }

    public List<Listing> byIds(Iterable<String> ids) {
        List<Listing> out = new ArrayList<>();
        for (String id : ids) {
            Listing l = listings.get(id);
            if (l != null && l.active()) out.add(l);
        }
        return out;
    }

    public void savePrefs(UUID id, PlayerData d) {
        if (d.loaded) db.update("REPLACE INTO prefs VALUES (?,?,?,?)", id.toString(), d.sort.name(), d.category.name(), d.search);
    }
}
