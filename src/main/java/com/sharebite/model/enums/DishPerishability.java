package com.sharebite.model.enums;

/**
 * Classifies surplus dishes by thermodynamic spoilage sensitivity.
 */
public enum DishPerishability {
    HIGH_RISK("High Risk (Dairy/Meat/Gravy)", 2.2, 4.0),
    MEDIUM_RISK("Medium Risk (Cooked Rice/Curries)", 1.3, 6.5),
    LOW_RISK("Low Risk (Dry Snacks/Bakery/Roti)", 0.6, 14.0);

    private final String label;
    private final double decayMultiplier;
    private final double baseSafeHoursAt25C;

    DishPerishability(String label, double decayMultiplier, double baseSafeHoursAt25C) {
        this.label = label;
        this.decayMultiplier = decayMultiplier;
        this.baseSafeHoursAt25C = baseSafeHoursAt25C;
    }

    public String getLabel() { return label; }
    public double getDecayMultiplier() { return decayMultiplier; }
    public double getBaseSafeHoursAt25C() { return baseSafeHoursAt25C; }

    /** Infers perishability from dish name and FoodType. */
    public static DishPerishability inferFromDish(String foodName, FoodType foodType) {
        String n = foodName == null ? "" : foodName.toLowerCase();
        if (foodType == FoodType.NON_VEG
                || n.contains("paneer") || n.contains("milk") || n.contains("curd")
                || n.contains("cream") || n.contains("cheese") || n.contains("fish")
                || n.contains("chicken") || n.contains("mutton") || n.contains("egg")
                || n.contains("raita") || n.contains("payasam") || n.contains("kheer")) {
            return HIGH_RISK;
        }
        if (n.contains("biscuit") || n.contains("bread") || n.contains("bun")
                || n.contains("roti") || n.contains("chapati") || n.contains("snack")
                || n.contains("dry") || n.contains("bakery") || n.contains("cake")
                || n.contains("cookie") || n.contains("murukku")) {
            return LOW_RISK;
        }
        return MEDIUM_RISK;
    }
}
