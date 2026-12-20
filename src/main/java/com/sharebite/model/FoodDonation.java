package com.sharebite.model;

import com.sharebite.model.enums.DonationStatus;
import com.sharebite.model.enums.FoodType;
import java.time.LocalDateTime;

/**
 * Core domain entity representing a surplus food listing.
 * Demonstrates final constants, validation in setters, copy constructor, and Exportable interface.
 */
public class FoodDonation implements Exportable {
    public static final int MAX_SERVINGS = 5000;

    private int id;
    private int donorId;
    private String donorName;
    private Integer claimedByReceiverId;
    private String receiverName;
    private String foodName;
    private FoodType foodType;
    private int quantityServings;
    private int remainingServings = -1;
    private LocalDateTime preparedTime;
    private LocalDateTime bestBeforeTime;
    private String pickupWindow;
    private String pickupAddress;
    private GeoLocation location;
    private String notes;
    private boolean safetyChecked;
    private DonationStatus status;
    private LocalDateTime createdAt;

    public FoodDonation() {
        this.status = DonationStatus.POSTED;
        this.location = new GeoLocation();
        this.createdAt = LocalDateTime.now();
    }

    public FoodDonation(FoodDonation other) {
        this.id = other.id;
        this.donorId = other.donorId;
        this.donorName = other.donorName;
        this.claimedByReceiverId = other.claimedByReceiverId;
        this.receiverName = other.receiverName;
        this.foodName = other.foodName;
        this.foodType = other.foodType;
        this.quantityServings = other.quantityServings;
        this.remainingServings = other.remainingServings;
        this.preparedTime = other.preparedTime;
        this.bestBeforeTime = other.bestBeforeTime;
        this.pickupWindow = other.pickupWindow;
        this.pickupAddress = other.pickupAddress;
        this.location = new GeoLocation(other.location);
        this.notes = other.notes;
        this.safetyChecked = other.safetyChecked;
        this.status = other.status;
        this.createdAt = other.createdAt;
    }

    @Override
    public String csvHeader() {
        return "ID,FoodName,Type,Servings,Donor,Receiver,BestBefore,PickupAddress,Status";
    }

    @Override
    public String toCsvRow() {
        return String.format("%d,\"%s\",%s,%d,\"%s\",\"%s\",%s,\"%s\",%s",
                id, foodName, foodType != null ? foodType.name() : "",
                quantityServings,
                donorName != null ? donorName : ("Donor#" + donorId),
                receiverName != null ? receiverName : "-",
                bestBeforeTime, pickupAddress, status);
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public int getDonorId() { return donorId; }
    public void setDonorId(int donorId) { this.donorId = donorId; }

    public String getDonorName() { return donorName; }
    public void setDonorName(String donorName) { this.donorName = donorName; }

    public Integer getClaimedByReceiverId() { return claimedByReceiverId; }
    public void setClaimedByReceiverId(Integer claimedByReceiverId) { this.claimedByReceiverId = claimedByReceiverId; }

    public String getReceiverName() { return receiverName; }
    public void setReceiverName(String receiverName) { this.receiverName = receiverName; }

    public String getFoodName() { return foodName; }
    public void setFoodName(String foodName) {
        if (foodName == null || foodName.isBlank()) throw new IllegalArgumentException("Food name required");
        this.foodName = foodName.trim();
    }

    public FoodType getFoodType() { return foodType; }
    public void setFoodType(FoodType foodType) {
        if (foodType == null) throw new IllegalArgumentException("Food type required");
        this.foodType = foodType;
    }

    public int getQuantityServings() { return quantityServings; }
    public void setQuantityServings(int quantityServings) {
        if (quantityServings <= 0 || quantityServings > MAX_SERVINGS) {
            throw new IllegalArgumentException("Quantity must be between 1 and " + MAX_SERVINGS);
        }
        this.quantityServings = quantityServings;
        if (this.remainingServings < 0) {
            this.remainingServings = quantityServings;
        }
    }

    public int getRemainingServings() {
        return remainingServings >= 0 ? remainingServings : quantityServings;
    }

    public void setRemainingServings(int remainingServings) {
        this.remainingServings = Math.max(0, remainingServings);
    }

    public LocalDateTime getPreparedTime() { return preparedTime; }
    public void setPreparedTime(LocalDateTime preparedTime) { this.preparedTime = preparedTime; }

    public LocalDateTime getBestBeforeTime() { return bestBeforeTime; }
    public void setBestBeforeTime(LocalDateTime bestBeforeTime) { this.bestBeforeTime = bestBeforeTime; }

    public String getPickupWindow() { return pickupWindow; }
    public void setPickupWindow(String pickupWindow) { this.pickupWindow = pickupWindow; }

    public String getPickupAddress() { return pickupAddress; }
    public void setPickupAddress(String pickupAddress) { this.pickupAddress = pickupAddress; }

    public GeoLocation getLocation() { return location; }
    public void setLocation(GeoLocation location) {
        this.location = (location == null) ? new GeoLocation() : location;
    }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public boolean isSafetyChecked() { return safetyChecked; }
    public void setSafetyChecked(boolean safetyChecked) { this.safetyChecked = safetyChecked; }

    public DonationStatus getStatus() { return status; }
    public void setStatus(DonationStatus status) { this.status = status; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    @Override
    public String toString() {
        return String.format("%s (%d servings, %s) [%s]", foodName, quantityServings, foodType, status);
    }
}
