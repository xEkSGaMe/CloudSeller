package ru.cloudseller.pricing;

public record SaleQuote(
        int quantity,
        double gross,
        double tax,
        double net,
        double pricePer64,
        double pricePerUnit,
        double basePricePer64,
        double reductionPercent,
        double bonusPercent,
        int sold,
        int hotRemaining,
        boolean hot,
        String townName
) {
}
