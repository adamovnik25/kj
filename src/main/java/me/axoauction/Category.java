package me.axoauction;

import java.util.Set;
import org.bukkit.Material;

public enum Category {
    ALL("All", Material.CHEST), WEAPONS("Weapons", Material.DIAMOND_SWORD), ARMOR("Armor", Material.DIAMOND_CHESTPLATE),
    TOOLS("Tools", Material.DIAMOND_PICKAXE), BLOCKS("Blocks", Material.GRASS_BLOCK), FOOD("Food", Material.COOKED_BEEF),
    POTIONS("Potions", Material.POTION), ENCHANTED_BOOKS("Enchanted Books", Material.ENCHANTED_BOOK),
    SPAWNERS("Spawners", Material.SPAWNER), REDSTONE("Redstone", Material.REDSTONE), MISC("Miscellaneous", Material.STICK);

    public final String label;
    public final Material icon;

    Category(String label, Material icon) { this.label = label; this.icon = icon; }

    private static final Set<String> REDSTONE_ITEMS = Set.of("REDSTONE", "REDSTONE_BLOCK", "REDSTONE_TORCH", "REDSTONE_LAMP",
            "REPEATER", "COMPARATOR", "PISTON", "STICKY_PISTON", "OBSERVER", "HOPPER", "DROPPER", "DISPENSER", "LEVER",
            "TARGET", "DAYLIGHT_DETECTOR", "TRIPWIRE_HOOK", "NOTE_BLOCK", "CRAFTER", "SCULK_SENSOR",
            "CALIBRATED_SCULK_SENSOR", "TRAPPED_CHEST", "LIGHTNING_ROD", "SLIME_BLOCK", "HONEY_BLOCK", "TNT");

    public static Category of(Material m) {
        String n = m.name();
        if (n.equals("SPAWNER") || n.equals("TRIAL_SPAWNER")) return SPAWNERS;
        if (n.equals("ENCHANTED_BOOK")) return ENCHANTED_BOOKS;
        if (n.endsWith("POTION") || n.equals("TIPPED_ARROW")) return POTIONS;
        if (n.endsWith("_SWORD") || n.endsWith("_SPEAR") || Set.of("BOW", "CROSSBOW", "TRIDENT", "MACE", "ARROW", "SPECTRAL_ARROW").contains(n)) return WEAPONS;
        if (n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS")
                || n.endsWith("_ARMOR") || n.equals("ELYTRA") || n.equals("SHIELD")) return ARMOR;
        if (n.endsWith("_PICKAXE") || n.endsWith("_AXE") || n.endsWith("_SHOVEL") || n.endsWith("_HOE")
                || Set.of("SHEARS", "FISHING_ROD", "FLINT_AND_STEEL", "BRUSH", "SPYGLASS").contains(n)) return TOOLS;
        if (REDSTONE_ITEMS.contains(n) || n.endsWith("_BUTTON") || n.endsWith("_PRESSURE_PLATE") || n.endsWith("RAIL")) return REDSTONE;
        if (m.isEdible()) return FOOD;
        if (m.isBlock()) return BLOCKS;
        return MISC;
    }
}
