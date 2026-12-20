package com.sharebite.service;

import com.sharebite.model.FoodDonation;
import com.sharebite.model.Receiver;
import com.sharebite.util.DistanceUtil;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

/**
 * Fairness-Weighted Matching Engine:
 * Prioritizes receivers based on how long it has been since their last meal,
 * capacity fit, and distance—preventing big nearby NGOs from starving distant shelters.
 */
public class FairnessMatchingService {
    public static final int PRIORITY_WINDOW_MINUTES = 10;
    public static final long PRIORITY_HUNGER_HOURS = 18L;

    public record FairnessScore(
            double score,
            int normalizedScore100,
            long hoursSinceLastMeal,
            int capacityFitPct,
            double distanceKm,
            String tier
    ) {}

    public FairnessScore scoreMatch(FoodDonation donation, Receiver receiver,
                                    LocalDateTime lastMealAt, LocalDateTime now) {
        long hoursSinceMeal = (lastMealAt == null)
                ? 72L // Never received or long ago -> highest fairness boost
                : Math.max(0L, Duration.between(lastMealAt, now).toHours());

        double distKm = (receiver != null && receiver.getLocation() != null && donation.getLocation() != null)
                ? DistanceUtil.calculateKm(receiver.getLocation(), donation.getLocation())
                : 2.0;

        int remaining = donation.getRemainingServings() > 0 ? donation.getRemainingServings() : donation.getQuantityServings();
        int cap = receiver != null ? receiver.getCapacityServings() : 60;
        double capacityRatio = (double) Math.min(remaining, cap) / Math.max(1, cap);
        double capacityFitBonus = Math.min(25.0, capacityRatio * 25.0);
        int capFitPct = (int) Math.round(Math.min(100.0, capacityRatio * 100.0));

        // Fairness dominates distance: +1.5 pts per hour since last meal, -2.0 pts per km
        double score = (Math.min(hoursSinceMeal, 72) * 1.5) + capacityFitBonus - (distKm * 2.0);
        int norm100 = (int) Math.max(5, Math.min(100, Math.round((score / 133.0) * 100.0)));
        String tier = hoursSinceMeal >= 18 ? "HIGH_PRIORITY" : (hoursSinceMeal >= 6 ? "BALANCED" : "RECENTLY_FED");
        return new FairnessScore(Math.round(score * 10.0) / 10.0, norm100, hoursSinceMeal, capFitPct, distKm, tier);
    }

    /** Anti-Hoarding Fair-Share Cap: prevents one large shelter from taking an entire mega-drop. */
    public int computeFairShareCap(int totalQty, int remainingQty, int shelterCapacity) {
        int cap = shelterCapacity > 0 ? shelterCapacity : 80;
        int fairMax = (totalQty >= 100) ? Math.max(25, (int) Math.round(totalQty * 0.60)) : totalQty;
        return Math.max(1, Math.min(remainingQty, Math.min(cap, fairMax)));
    }

    /** Hunger-First 10-Min Priority Window: returns remaining lock seconds for recently-fed shelters, or 0 if unlocked. */
    public long getPriorityWindowRemainingSeconds(FoodDonation donation, long hoursSinceMeal, LocalDateTime now) {
        if (hoursSinceMeal >= PRIORITY_HUNGER_HOURS) return 0L;
        LocalDateTime created = donation.getCreatedAt() != null ? donation.getCreatedAt() : donation.getPreparedTime();
        if (created == null) return 0L;
        long elapsedSec = Math.max(0L, Duration.between(created, now).getSeconds());
        long windowSec = PRIORITY_WINDOW_MINUTES * 60L;
        return elapsedSec < windowSec ? (windowSec - elapsedSec) : 0L;
    }

    /** Ranks donations for a receiver combining fairness & distance. */
    public List<FoodDonation> rankDonationsForReceiver(List<FoodDonation> donations, Receiver receiver,
                                                     LocalDateTime lastMealAt) {
        LocalDateTime now = LocalDateTime.now();
        return donations.stream()
                .sorted(Comparator.comparingDouble((FoodDonation d) ->
                        scoreMatch(d, receiver, lastMealAt, now).score()).reversed())
                .toList();
    }
}
