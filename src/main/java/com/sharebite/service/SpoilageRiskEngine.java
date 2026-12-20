package com.sharebite.service;

import com.sharebite.model.FoodDonation;
import com.sharebite.model.GeoLocation;
import com.sharebite.model.enums.DishPerishability;
import com.sharebite.model.enums.FoodType;
import com.sharebite.util.DistanceUtil;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Dynamic Spoilage & Safe-Transit Risk Engine.
 * Calculates live freshness (0-100%) and automatically predicts safe shelf-life duration
 * using dish perishability, elapsed time, outdoor ambient temperature, and estimated transit time.
 */
public class SpoilageRiskEngine {
    public static final long AUTO_CANCEL_BUFFER_MINUTES = 25L;
    public static final long DELAY_WARNING_MINUTES = 30L;

    public enum RiskLevel { SAFE, CAUTION, UNSAFE }

    public boolean isCriticalInTransit(SpoilageAssessment a) {
        return a != null && a.safeRemainingMinutes() <= AUTO_CANCEL_BUFFER_MINUTES;
    }

    public boolean isDelayWarning(SpoilageAssessment a) {
        return a != null && a.safeRemainingMinutes() <= DELAY_WARNING_MINUTES && a.safeRemainingMinutes() > AUTO_CANCEL_BUFFER_MINUTES;
    }

    public record ShelfLifePrediction(
            long safeMinutes,
            double ambientTempC,
            boolean liveWeatherUsed,
            DishPerishability perishability
    ) {}

    public record SpoilageAssessment(
            int freshnessScore,
            RiskLevel riskLevel,
            DishPerishability perishability,
            double ambientTempC,
            boolean liveWeatherUsed,
            long estimatedTransitMinutes,
            long safeRemainingMinutes
    ) {
        public boolean isSafeToClaim() {
            return riskLevel != RiskLevel.UNSAFE;
        }
    }

    private final WeatherService weatherService;

    public SpoilageRiskEngine() {
        this(new WeatherService());
    }

    public SpoilageRiskEngine(WeatherService weatherService) {
        this.weatherService = weatherService;
    }

    /** Automatically predicts how long a dish stays safe at the location's live temperature. */
    public ShelfLifePrediction predictShelfLife(String foodName, FoodType foodType, double lat, double lng) {
        WeatherService.WeatherReading weather = weatherService.getAmbientTemperature(lat, lng);
        return predictShelfLifePure(foodName, foodType, weather.tempCelsius(), weather.liveFromApi());
    }

    public ShelfLifePrediction predictShelfLifePure(String foodName, FoodType foodType,
                                                      double ambientTempC, boolean liveWeather) {
        DishPerishability perishability = DishPerishability.inferFromDish(foodName, foodType);
        double safeHours = computeSafeHours(perishability, ambientTempC);
        return new ShelfLifePrediction(Math.max(15L, Math.round(safeHours * 60.0)), ambientTempC, liveWeather, perishability);
    }

    private double computeSafeHours(DishPerishability perishability, double ambientTempC) {
        double tempFactor = 1.0 + Math.max(0.0, ambientTempC - 20.0) * 0.065;
        return perishability.getBaseSafeHoursAt25C() / (perishability.getDecayMultiplier() * tempFactor / 1.3);
    }

    public SpoilageAssessment assess(FoodDonation donation, GeoLocation receiverLocation) {
        double lat = donation.getLocation() != null ? donation.getLocation().getLatitude() : 12.9716;
        double lng = donation.getLocation() != null ? donation.getLocation().getLongitude() : 77.5946;
        WeatherService.WeatherReading weather = weatherService.getAmbientTemperature(lat, lng);

        double distanceKm = (receiverLocation != null && donation.getLocation() != null)
                ? DistanceUtil.calculateKm(receiverLocation, donation.getLocation())
                : 2.0;
        long transitMins = Math.max(8L, Math.round((distanceKm / 24.0) * 60.0) + 5L);

        return evaluatePure(donation, weather.tempCelsius(), weather.liveFromApi(), transitMins, LocalDateTime.now());
    }

    /** Pure deterministic calculation (ideal for JUnit testing and offline computation). */
    public SpoilageAssessment evaluatePure(FoodDonation donation, double ambientTempC,
                                           boolean liveWeather, long transitMins, LocalDateTime now) {
        DishPerishability perishability = DishPerishability.inferFromDish(donation.getFoodName(), donation.getFoodType());
        LocalDateTime prep = donation.getPreparedTime() != null ? donation.getPreparedTime() : now.minusHours(1);
        double elapsedHours = Math.max(0.0, Duration.between(prep, now).toMinutes() / 60.0);

        double effectiveSafeHours = computeSafeHours(perishability, ambientTempC);

        // Respect explicit bestBeforeTime if stricter
        if (donation.getBestBeforeTime() != null) {
            long hardRemainingMins = Duration.between(now, donation.getBestBeforeTime()).toMinutes();
            double totalHardHours = elapsedHours + Math.max(0, hardRemainingMins) / 60.0;
            if (hardRemainingMins <= 0) {
                return new SpoilageAssessment(0, RiskLevel.UNSAFE, perishability, ambientTempC, liveWeather, transitMins, 0);
            }
            effectiveSafeHours = Math.min(effectiveSafeHours, Math.max(0.25, totalHardHours));
        }

        double ratioUsed = elapsedHours / Math.max(0.25, effectiveSafeHours);
        int freshnessScore = (int) Math.max(0, Math.min(100, Math.round((1.0 - ratioUsed) * 100.0)));
        long safeRemainingMinutes = Math.max(0L, Math.round((effectiveSafeHours - elapsedHours) * 60.0));

        RiskLevel level;
        if (freshnessScore < 20 || transitMins > safeRemainingMinutes) {
            level = RiskLevel.UNSAFE;
        } else if (freshnessScore < 55 || transitMins > safeRemainingMinutes * 0.65) {
            level = RiskLevel.CAUTION;
        } else {
            level = RiskLevel.SAFE;
        }

        return new SpoilageAssessment(freshnessScore, level, perishability, ambientTempC, liveWeather, transitMins, safeRemainingMinutes);
    }
}
