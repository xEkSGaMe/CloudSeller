package ru.cloudseller.gui;

import ru.cloudseller.lot.LotCategory;

public final class MenuLayout {

    public static final int SIZE = 54;
    public static final int INFO_SLOT = 49;

    private static final int[] FARMING_SLOTS = {10, 11, 12, 13};
    private static final int[] MINING_SLOTS = {19, 20, 21, 22};
    private static final int[] HUNTING_SLOTS = {28, 29, 30, 31};
    private static final int[] HOT_SLOTS = {37, 38, 39};

    private MenuLayout() {
    }

    public static int[] slots(LotCategory category) {
        return switch (category) {
            case FARMING -> FARMING_SLOTS;
            case MINING -> MINING_SLOTS;
            case HUNTING -> HUNTING_SLOTS;
            case HOT -> HOT_SLOTS;
        };
    }

    public static int labelSlot(LotCategory category) {
        return switch (category) {
            case FARMING -> 9;
            case MINING -> 18;
            case HUNTING -> 27;
            case HOT -> 36;
        };
    }
}
