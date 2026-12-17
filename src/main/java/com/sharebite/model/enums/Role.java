package com.sharebite.model.enums;

/**
 * Enum with fields and methods representing user roles in ShareBite.
 */
public enum Role {
    DONOR("Donor", "#2E7D32", "/fxml/donor_dashboard.fxml"),
    RECEIVER("Receiver", "#E65100", "/fxml/receiver_dashboard.fxml"),
    DELIVERY_PERSON("Delivery Volunteer", "#00695C", "/fxml/delivery_dashboard.fxml"),
    ADMIN("Admin", "#1565C0", "/fxml/admin_dashboard.fxml");

    private final String displayName;
    private final String accentColorHex;
    private final String dashboardFxml;

    Role(String displayName, String accentColorHex, String dashboardFxml) {
        this.displayName = displayName;
        this.accentColorHex = accentColorHex;
        this.dashboardFxml = dashboardFxml;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getAccentColorHex() {
        return accentColorHex;
    }

    public String getDashboardFxml() {
        return dashboardFxml;
    }
}
