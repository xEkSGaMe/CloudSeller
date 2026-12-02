package ru.cloudseller.lot;

import org.bukkit.Material;

public record LotDefinition(
        String id,
        LotCategory category,
        Material material,
        String displayName,
        double pricePer64,
        String matchTag
) {

    public boolean hot() {
        return category == LotCategory.HOT;
    }
}
