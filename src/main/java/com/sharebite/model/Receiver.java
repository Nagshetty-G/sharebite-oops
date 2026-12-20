package com.sharebite.model;

import com.sharebite.model.enums.Role;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Receiver subclass (Old Age Home, Orphanage, NGO, Community Kitchen).
 */
public class Receiver extends User implements Notifiable {
    private String organizationName;
    private String receiverType;
    private int capacityServings;
    private String address;
    private GeoLocation location;
    private LocalDateTime lastMealReceivedAt;
    private final List<String> inboxMessages = new ArrayList<>();

    public Receiver() {
        super();
        setRole(Role.RECEIVER);
        this.location = new GeoLocation();
    }

    public Receiver(int id, String name, String email, String passwordHash, String phone, String status,
                    String organizationName, String receiverType, int capacityServings,
                    String address, GeoLocation location) {
        super(id, name, email, passwordHash, phone, Role.RECEIVER, status);
        setOrganizationName(organizationName);
        setReceiverType(receiverType);
        setCapacityServings(capacityServings);
        setAddress(address);
        setLocation(location);
    }

    public Receiver(Receiver other) {
        super(other);
        this.organizationName = other.organizationName;
        this.receiverType = other.receiverType;
        this.capacityServings = other.capacityServings;
        this.address = other.address;
        this.location = new GeoLocation(other.location);
    }

    @Override
    public String getDashboardTitle() {
        return "Receiver Dashboard — " + (organizationName != null ? organizationName : getName());
    }

    @Override
    public void receiveNotification(String title, String message) {
        inboxMessages.add(title + ": " + message);
    }

    public List<String> getInboxMessages() {
        return List.copyOf(inboxMessages);
    }

    public String getOrganizationName() { return organizationName; }
    public void setOrganizationName(String organizationName) {
        if (organizationName == null || organizationName.isBlank()) {
            throw new IllegalArgumentException("Organization name is required");
        }
        this.organizationName = organizationName.trim();
    }

    public String getReceiverType() { return receiverType; }
    public void setReceiverType(String receiverType) { this.receiverType = receiverType; }

    public int getCapacityServings() { return capacityServings; }
    public void setCapacityServings(int capacityServings) {
        if (capacityServings <= 0) {
            throw new IllegalArgumentException("Capacity servings must be positive");
        }
        this.capacityServings = capacityServings;
    }

    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }

    public GeoLocation getLocation() { return location; }
    public void setLocation(GeoLocation location) {
        this.location = (location == null) ? new GeoLocation() : location;
    }

    public LocalDateTime getLastMealReceivedAt() { return lastMealReceivedAt; }
    public void setLastMealReceivedAt(LocalDateTime lastMealReceivedAt) { this.lastMealReceivedAt = lastMealReceivedAt; }
}
