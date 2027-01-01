package me.axoauction;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Cached preferences and statistics of an online player. */
public final class PlayerData {
    public SortType sort = SortType.RECENT;
    public Category category = Category.ALL;
    public String search = "";
    public final Set<String> favorites = new HashSet<>();
    public final List<String> recent = new ArrayList<>();
    public double earned;
    public double spent;
    public int sold;
    public boolean loaded;
}
