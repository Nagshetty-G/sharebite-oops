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
    public record FairnessScore(double score, long hoursSinceLastMeal, double distanceKm, String tier) {}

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
        double capacityFitBonus = Math.min(25.0, (double) Math.min(remaining, cap) / Math.max(1, cap) * 25.0);

        // Fairness dominates distance: +1.5 pts per hour since last meal, -2.0 pts per km
        double score = (Math.min(hoursSinceMeal, 72) * 1.5) + capacityFitBonus - (distKm * 2.0);
        String tier = hoursSinceMeal >= 24 ? "HIGH_PRIORITY" : (hoursSinceMeal >= 8 ? "BALANCED" : "RECENTLY_FED");
        return new FairnessScore(Math.round(score * 10.0) / 10.0, hoursSinceMeal, distKm, tier);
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
