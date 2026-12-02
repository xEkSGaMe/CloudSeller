package ru.cloudseller.pricing;

import org.bukkit.entity.Player;
import ru.cloudseller.CloudSeller;
import ru.cloudseller.lot.LotDefinition;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class PriceCalculator {

    private final CloudSeller plugin;

    public PriceCalculator(CloudSeller plugin) {
        this.plugin = plugin;
    }

    public SaleQuote quote(Player player, LotDefinition lot, int quantity) {
        int sold = lot.hot() ? plugin.rotation().hotSold() : plugin.rotation().sold(lot);

        double reduction = 0.0;
        if (!lot.hot()) {
            int steps = sold / plugin.settings().reductionPerItems();
            double maximum = Math.max(0.0, 100.0 - plugin.settings().minPricePercent());
            reduction = Math.min(maximum, steps * plugin.settings().reductionPerPercent());
        }

        double bonus = plugin.settings().merchantBonus(player);
        double dynamicFactor = 1.0 - (reduction / 100.0);
        double factor = dynamicFactor * (1.0 + (bonus / 100.0));

        BigDecimal unitBase = BigDecimal.valueOf(lot.pricePer64())
                .divide(BigDecimal.valueOf(plugin.settings().stackSize()), 10, RoundingMode.HALF_UP);
        BigDecimal gross = unitBase
                .multiply(BigDecimal.valueOf(quantity))
                .multiply(BigDecimal.valueOf(factor))
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal pricePer64 = BigDecimal.valueOf(lot.pricePer64())
                .multiply(BigDecimal.valueOf(factor))
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal pricePerUnit = unitBase
                .multiply(BigDecimal.valueOf(factor))
                .setScale(2, RoundingMode.HALF_UP);

        double grossValue = gross.doubleValue();
        double taxValue = 0.0;
        String townName = "";

        if (plugin.settings().worldBankEnabled()
                && plugin.settings().taxEnabled()
                && plugin.towny().isAvailable()
                && plugin.towny().isCitizen(player)) {
            taxValue = BigDecimal.valueOf(grossValue)
                    .multiply(BigDecimal.valueOf(plugin.settings().taxPercent()))
                    .divide(BigDecimal.valueOf(100.0), 2, RoundingMode.HALF_UP)
                    .doubleValue();
            townName = plugin.towny().townName(player);
        }

        taxValue = Math.min(grossValue, Math.max(0.0, taxValue));
        double netValue = BigDecimal.valueOf(grossValue)
                .subtract(BigDecimal.valueOf(taxValue))
                .setScale(2, RoundingMode.HALF_UP)
                .doubleValue();

        return new SaleQuote(
                quantity,
                grossValue,
                taxValue,
                netValue,
                pricePer64.doubleValue(),
                pricePerUnit.doubleValue(),
                lot.pricePer64(),
                reduction,
                bonus,
                sold,
                lot.hot() ? plugin.rotation().hotRemaining() : -1,
                lot.hot(),
                townName
        );
    }
}
