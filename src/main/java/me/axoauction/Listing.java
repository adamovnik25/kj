package me.axoauction;

import java.util.Locale;
import java.util.UUID;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;

public final class Listing {
    public final String id;
    public final UUID seller;
    public final String sellerName;
    private final ItemStack item;
    public double price;
    public long created;
    public long expires;
    public boolean expired;

    public final Category category;
    public final String itemKey;
    private final String searchText;

    public Listing(String id, UUID seller, String sellerName, ItemStack item, double price, long created, long expires, boolean expired) {
        this.id = id;
        this.seller = seller;
        this.sellerName = sellerName;
        this.item = item.clone();
        this.price = price;
        this.created = created;
        this.expires = expires;
        this.expired = expired;
        this.category = Category.of(item.getType());
        this.itemKey = itemKey(item);
        this.searchText = searchText(item, sellerName);
    }

    public ItemStack item() { return item.clone(); }
    public int amount() { return item.getAmount(); }
    public double unitPrice() { return price / Math.max(1, item.getAmount()); }
    public boolean active() { return !expired && expires > System.currentTimeMillis(); }

    public boolean matches(String query) {
        return query.isEmpty() || searchText.contains(normalize(query));
    }

    private static String normalize(String s) {
        return s.toLowerCase(Locale.ROOT).replace('_', ' ').trim();
    }

    /** Groups sales for price history: material plus stored enchantments, potion or spawner type. */
    public static String itemKey(ItemStack item) {
        StringBuilder key = new StringBuilder(item.getType().name());
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof EnchantmentStorageMeta book) {
            book.getStoredEnchants().entrySet().stream().map(e -> e.getKey().getKey().getKey() + e.getValue()).sorted()
                    .forEach(s -> key.append(':').append(s));
        }
        if (meta instanceof PotionMeta potion && potion.getBasePotionType() != null) key.append(':').append(potion.getBasePotionType().name());
        if (meta instanceof BlockStateMeta bsm && bsm.hasBlockState() && bsm.getBlockState() instanceof CreatureSpawner s && s.getSpawnedType() != null) {
            key.append(':').append(s.getSpawnedType().name());
        }
        return key.length() > 190 ? key.substring(0, 190) : key.toString();
    }

    private static String searchText(ItemStack item, String seller) {
        StringBuilder s = new StringBuilder(item.getType().name()).append('\n').append(seller).append('\n').append(itemKey(item));
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (meta.hasDisplayName()) s.append('\n').append(Text.plain(meta.displayName()));
            if (meta.hasItemName()) s.append('\n').append(Text.plain(meta.itemName()));
        }
        for (Enchantment e : item.getEnchantments().keySet()) s.append('\n').append(e.getKey().getKey());
        if (meta instanceof EnchantmentStorageMeta book) {
            for (Enchantment e : book.getStoredEnchants().keySet()) s.append('\n').append(e.getKey().getKey());
        }
        return normalize(s.toString());
    }
}
