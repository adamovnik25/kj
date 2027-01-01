package me.axoauction;

import java.util.Comparator;

public enum SortType {
    LOWEST_PRICE("Lowest price", Comparator.comparingDouble(l -> l.price)),
    HIGHEST_PRICE("Highest price", Comparator.comparingDouble((Listing l) -> l.price).reversed()),
    LOWEST_UNIT("Lowest price per item", Comparator.comparingDouble(Listing::unitPrice)),
    HIGHEST_UNIT("Highest price per item", Comparator.comparingDouble(Listing::unitPrice).reversed()),
    RECENT("Recently listed", Comparator.comparingLong((Listing l) -> l.created).reversed()),
    OLDEST("Oldest listed", Comparator.comparingLong(l -> l.created)),
    EXPIRING("Expiring soon", Comparator.comparingLong(l -> l.expires));

    public final String label;
    public final Comparator<Listing> comparator;

    SortType(String label, Comparator<Listing> comparator) {
        this.label = label;
        this.comparator = comparator.thenComparing(l -> l.id);
    }
}
