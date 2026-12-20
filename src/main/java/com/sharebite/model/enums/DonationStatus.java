package com.sharebite.model.enums;

/**
 * Enum with state-transition logic for the FoodDonation lifecycle.
 */
public enum DonationStatus {
    POSTED("Posted", "#2E7D32"),
    CLAIMED("Claimed", "#EF6C00"),
    ASSIGNED("Assigned", "#0277BD"),
    PICKED_UP("Picked Up", "#6A1B9A"),
    DELIVERED("Delivered", "#1B5E20"),
    EXPIRED("Expired", "#757575"),
    CANCELLED("Cancelled", "#C62828");

    private final String label;
    private final String badgeColor;

    DonationStatus(String label, String badgeColor) {
        this.label = label;
        this.badgeColor = badgeColor;
    }

    public String getLabel() {
        return label;
    }

    public String getBadgeColor() {
        return badgeColor;
    }

    /**
     * Enforces valid lifecycle transitions:
     * POSTED -> CLAIMED | CANCELLED | EXPIRED
     * CLAIMED -> ASSIGNED | CANCELLED
     * ASSIGNED -> PICKED_UP | CANCELLED
     * PICKED_UP -> DELIVERED
     */
    public boolean canTransitionTo(DonationStatus next) {
        if (next == null || this == next) {
            return false;
        }
        return switch (this) {
            case POSTED -> next == CLAIMED || next == CANCELLED || next == EXPIRED;
            case CLAIMED -> next == ASSIGNED || next == CANCELLED || next == EXPIRED;
            case ASSIGNED -> next == PICKED_UP || next == CANCELLED || next == EXPIRED;
            case PICKED_UP -> next == DELIVERED || next == CANCELLED || next == EXPIRED;
            case DELIVERED, EXPIRED, CANCELLED -> false;
        };
    }
}
