package ru.cloudseller.lot;

import org.bukkit.Material;

public enum LotCategory {

    FARMING("farming", Material.WHEAT, "Сельское хозяйство"),
    MINING("mining", Material.IRON_PICKAXE, "Шахтёрское ремесло"),
    HUNTING("hunting", Material.BOW, "Охотничье дело"),
    HOT("hot", Material.CAMPFIRE, "Горячие товары");

    private final String key;
    private final Material icon;
    private final String displayName;

    LotCategory(String key, Material icon, String displayName) {
        this.key = key;
        this.icon = icon;
        this.displayName = displayName;
    }

    public String key() {
        return key;
    }

    public Material icon() {
        return icon;
    }

    public String displayName() {
        return displayName;
    }

    public static LotCategory fromKey(String key) {
        for (LotCategory category : values()) {
            if (category.key.equalsIgnoreCase(key)) {
                return category;
            }
        }
        return null;
    }
}
