package com.sharebite.util;

import com.sharebite.model.*;
import com.sharebite.model.enums.DonationStatus;
import com.sharebite.model.enums.FoodType;
import com.sharebite.model.enums.Role;

import java.time.LocalDateTime;
import java.util.*;

/**
 * In-memory Demo Store used when the user selects Demo Login while MySQL is offline.
 * Mirrors the seeded accounts in sql/02_seed_data.sql.
 */
public final class DemoDataStore {
    private static final List<User> USERS = new ArrayList<>();
    private static final List<FoodDonation> DONATIONS = new ArrayList<>();
    private static final List<DeliveryTask> TASKS = new ArrayList<>();
    private static final List<Notification> NOTIFICATIONS = new ArrayList<>();
    private static int nextDonationId = 100;
    private static int nextTaskId = 100;

    static {
        String hash = PasswordUtil.hashPassword("ShareBite@123");
        USERS.add(new Admin(1, "Asha Admin", "admin@sharebite.org", hash, "9800000001", "APPROVED", "Operations"));
        USERS.add(new Donor(2, "Grand Palace Hotel", "donor1@sharebite.org", hash, "9800000002", "APPROVED",
                "Grand Palace Hotel", "Hotel", "MG Road, Bengaluru", new GeoLocation(12.9756, 77.6066)));
        Receiver r1 = new Receiver(4, "Shanti Old Age Home", "receiver1@sharebite.org", hash, "9800000004", "APPROVED",
                "Shanti Old Age Home", "Old Age Home", 120, "Indiranagar, Bengaluru", new GeoLocation(12.9784, 77.6408));
        r1.setLastMealReceivedAt(LocalDateTime.now().minusHours(28));
        USERS.add(r1);
        Receiver r2 = new Receiver(5, "Balaji Anath Ashram", "receiver2@sharebite.org", hash, "9800000005", "PENDING",
                "Balaji Anath Ashram", "Orphanage", 80, "Koramangala, Bengaluru", new GeoLocation(12.9352, 77.6245));
        r2.setLastMealReceivedAt(LocalDateTime.now().minusHours(48));
        USERS.add(r2);
        USERS.add(new DeliveryPerson(6, "Ravi Volunteer", "delivery1@sharebite.org", hash, "9800000006", "APPROVED",
                "Two-Wheeler", true, new GeoLocation(12.9716, 77.5946)));

        FoodDonation d1 = new FoodDonation();
        d1.setId(1);
        d1.setDonorId(2);
        d1.setDonorName("Grand Palace Hotel");
        d1.setFoodName("Veg Pulao & Paneer Curry");
        d1.setFoodType(FoodType.VEG);
        d1.setQuantityServings(60);
        d1.setPreparedTime(LocalDateTime.now().minusHours(1));
        d1.setBestBeforeTime(LocalDateTime.now().plusHours(5));
        d1.setPickupWindow("7:00 PM - 9:00 PM");
        d1.setPickupAddress("MG Road, Bengaluru");
        d1.setLocation(new GeoLocation(12.9756, 77.6066));
        d1.setSafetyChecked(true);
        d1.setStatus(DonationStatus.POSTED);
        DONATIONS.add(d1);

        FoodDonation dWedding = new FoodDonation();
        dWedding.setId(3);
        dWedding.setDonorId(2);
        dWedding.setDonorName("Grand Palace Hotel");
        dWedding.setFoodName("Wedding Feast — Pulao, Dal & Roti");
        dWedding.setFoodType(FoodType.VEG);
        dWedding.setQuantityServings(200);
        dWedding.setRemainingServings(200);
        dWedding.setPreparedTime(LocalDateTime.now().minusMinutes(40));
        dWedding.setBestBeforeTime(LocalDateTime.now().plusHours(6));
        dWedding.setPickupWindow("8:00 PM - 11:00 PM");
        dWedding.setPickupAddress("Palace Grounds, Bengaluru");
        dWedding.setLocation(new GeoLocation(13.0031, 77.5920));
        dWedding.setSafetyChecked(true);
        dWedding.setStatus(DonationStatus.POSTED);
        DONATIONS.add(dWedding);

        FoodDonation d2 = new FoodDonation();
        d2.setId(2);
        d2.setDonorId(2);
        d2.setDonorName("Grand Palace Hotel");
        d2.setClaimedByReceiverId(4);
        d2.setReceiverName("Shanti Old Age Home");
        d2.setFoodName("Chicken Biryani");
        d2.setFoodType(FoodType.NON_VEG);
        d2.setQuantityServings(50);
        d2.setPreparedTime(LocalDateTime.now().minusHours(2));
        d2.setBestBeforeTime(LocalDateTime.now().plusHours(3));
        d2.setPickupWindow("6:30 PM - 8:00 PM");
        d2.setPickupAddress("MG Road, Bengaluru");
        d2.setLocation(new GeoLocation(12.9756, 77.6066));
        d2.setSafetyChecked(true);
        d2.setStatus(DonationStatus.CLAIMED);
        DONATIONS.add(d2);

        DeliveryTask t1 = new DeliveryTask();
        t1.setId(1);
        t1.setDonationId(2);
        t1.setStatus("OPEN");
        t1.setFoodName("Chicken Biryani");
        t1.setQuantityServings(50);
        t1.setPickupAddress("MG Road, Bengaluru");
        t1.setDropAddress("Indiranagar, Bengaluru");
        t1.setPickupLocation(new GeoLocation(12.9756, 77.6066));
        t1.setDropLocation(new GeoLocation(12.9784, 77.6408));
        TASKS.add(t1);

        NOTIFICATIONS.add(new Notification(4, "New Food Nearby", "Grand Palace Hotel posted 60 servings of Veg Pulao & Paneer Curry."));
        NOTIFICATIONS.add(new Notification(6, "Pickup Available", "Claimed Chicken Biryani (50 servings) needs delivery."));
    }

    private DemoDataStore() {}

    public static User getDemoUserForRole(Role role) {
        return USERS.stream()
                .filter(u -> u.getRole() == role && "APPROVED".equals(u.getStatus()))
                .findFirst()
                .orElse(USERS.get(0));
    }

    public static List<User> getUsers() { return USERS; }
    public static List<FoodDonation> getDonations() { return DONATIONS; }
    public static List<DeliveryTask> getTasks() { return TASKS; }
    public static List<Notification> getNotifications(int userId) {
        return NOTIFICATIONS.stream().filter(n -> n.getUserId() == userId).toList();
    }

    public static void addNotification(Notification n) {
        if (n != null) NOTIFICATIONS.add(0, n);
    }

    public static FoodDonation addDonation(FoodDonation d) {
        d.setId(nextDonationId++);
        DONATIONS.add(0, d);
        return d;
    }

    public static void addTaskForDonation(FoodDonation d) {
        DeliveryTask t = new DeliveryTask();
        t.setId(nextTaskId++);
        t.setDonationId(d.getId());
        t.setStatus("OPEN");
        t.setFoodName(d.getFoodName());
        t.setQuantityServings(d.getQuantityServings());
        t.setPickupAddress(d.getPickupAddress());
        t.setDropAddress("Indiranagar, Bengaluru");
        t.setPickupLocation(d.getLocation());
        t.setDropLocation(new GeoLocation(12.9784, 77.6408));
        TASKS.add(0, t);
    }
}
