package com.sharebite.service;

import com.sharebite.exception.DonationExpiredException;
import com.sharebite.model.FoodDonation;
import com.sharebite.model.GeoLocation;
import com.sharebite.model.Receiver;
import com.sharebite.model.enums.DishPerishability;
import com.sharebite.model.enums.DonationStatus;
import com.sharebite.model.enums.FoodType;
import com.sharebite.util.DemoDataStore;
import com.sharebite.util.SessionManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SpoilageAndFairnessTest {

    @AfterEach
    void resetSession() {
        SessionManager.getInstance().setDemoMode(false);
    }

    @Test
    void dishPerishabilityInfersCorrectly() {
        assertEquals(DishPerishability.HIGH_RISK, DishPerishability.inferFromDish("Paneer Butter Masala", FoodType.VEG));
        assertEquals(DishPerishability.HIGH_RISK, DishPerishability.inferFromDish("Chicken Biryani", FoodType.NON_VEG));
        assertEquals(DishPerishability.LOW_RISK, DishPerishability.inferFromDish("Dry Bakery Biscuits", FoodType.VEG));
        assertEquals(DishPerishability.MEDIUM_RISK, DishPerishability.inferFromDish("Veg Pulao", FoodType.VEG));
    }

    @Test
    void spoilageEngineMarksFreshDryFoodSafeAndOldHotPaneerUnsafe() {
        SpoilageRiskEngine engine = new SpoilageRiskEngine();
        LocalDateTime now = LocalDateTime.now();

        FoodDonation freshDry = new FoodDonation();
        freshDry.setFoodName("Dry Bakery Biscuits");
        freshDry.setFoodType(FoodType.VEG);
        freshDry.setQuantityServings(50);
        freshDry.setPreparedTime(now.minusMinutes(30));
        freshDry.setBestBeforeTime(now.plusHours(10));

        var safeRes = engine.evaluatePure(freshDry, 24.0, false, 15, now);
        assertEquals(SpoilageRiskEngine.RiskLevel.SAFE, safeRes.riskLevel());
        assertTrue(safeRes.isSafeToClaim());
        assertTrue(safeRes.freshnessScore() >= 80);

        FoodDonation oldHotPaneer = new FoodDonation();
        oldHotPaneer.setFoodName("Paneer Gravy");
        oldHotPaneer.setFoodType(FoodType.VEG);
        oldHotPaneer.setQuantityServings(40);
        oldHotPaneer.setPreparedTime(now.minusHours(3));
        oldHotPaneer.setBestBeforeTime(now.plusMinutes(25));

        var unsafeRes = engine.evaluatePure(oldHotPaneer, 36.0, true, 45, now);
        assertEquals(SpoilageRiskEngine.RiskLevel.UNSAFE, unsafeRes.riskLevel());
        assertFalse(unsafeRes.isSafeToClaim());
    }

    @Test
    void fairnessMatchingPrioritizesHungrierShelterOverCloserRecentlyFedShelter() {
        FairnessMatchingService fairness = new FairnessMatchingService();
        LocalDateTime now = LocalDateTime.now();

        FoodDonation drop = new FoodDonation();
        drop.setFoodName("Veg Pulao");
        drop.setFoodType(FoodType.VEG);
        drop.setQuantityServings(60);
        drop.setLocation(new GeoLocation(12.9756, 77.6066));

        Receiver closeFedRecently = new Receiver();
        closeFedRecently.setCapacityServings(60);
        closeFedRecently.setLocation(new GeoLocation(12.9760, 77.6070)); // ~0.06 km away
        var closeScore = fairness.scoreMatch(drop, closeFedRecently, now.minusHours(1), now);

        Receiver distantHungry = new Receiver();
        distantHungry.setCapacityServings(60);
        distantHungry.setLocation(new GeoLocation(12.9352, 77.6245)); // ~4.9 km away
        var hungryScore = fairness.scoreMatch(drop, distantHungry, now.minusHours(48), now);

        assertTrue(hungryScore.score() > closeScore.score(),
                "Shelter waiting 48h should outrank shelter fed 1h ago");
        assertEquals("HIGH_PRIORITY", hungryScore.tier());
    }

    @Test
    void splitBatchClaimSplitsLargeDonationAcrossMultipleShelters() throws Exception {
        SessionManager.getInstance().setDemoMode(true);
        DonationService service = new DonationService();

        FoodDonation wedding = DemoDataStore.getDonations().stream()
                .filter(d -> d.getQuantityServings() == 200)
                .findFirst()
                .orElseThrow();

        int originalRem = wedding.getRemainingServings();
        service.claimBatch(wedding.getId(), 4, 80, new GeoLocation(12.9784, 77.6408));
        assertEquals(originalRem - 80, wedding.getRemainingServings());
        assertEquals(DonationStatus.POSTED, wedding.getStatus());

        // Shelter #2 (capacity 80) claims its fair-share cap of 80; Shelter #1 claims remaining 40
        service.claimBatch(wedding.getId(), 5, 80, new GeoLocation(12.9352, 77.6245));
        assertEquals(originalRem - 160, wedding.getRemainingServings());
        assertEquals(DonationStatus.POSTED, wedding.getStatus());

        // Simulate priority window having elapsed for third/follow-up claim
        wedding.setCreatedAt(LocalDateTime.now().minusMinutes(15));
        service.claimBatch(wedding.getId(), 4, wedding.getRemainingServings(), new GeoLocation(12.9784, 77.6408));
        assertEquals(0, wedding.getRemainingServings());
        assertEquals(DonationStatus.CLAIMED, wedding.getStatus());
    }

    @Test
    void unsafeTransitBlocksClaimBatch() {
        SessionManager.getInstance().setDemoMode(true);
        DonationService service = new DonationService();

        FoodDonation risky = new FoodDonation();
        risky.setDonorId(2);
        risky.setFoodName("Paneer Curry");
        risky.setFoodType(FoodType.VEG);
        risky.setQuantityServings(30);
        risky.setPreparedTime(LocalDateTime.now().minusHours(4));
        risky.setBestBeforeTime(LocalDateTime.now().plusMinutes(15));
        risky.setLocation(new GeoLocation(12.9756, 77.6066));
        risky.setSafetyChecked(true);
        risky.setStatus(DonationStatus.POSTED);
        DemoDataStore.addDonation(risky);

        // Far receiver (Mysuru ~128 km -> > 300 min transit > 15 min safe window)
        assertThrows(DonationExpiredException.class,
                () -> service.claimBatch(risky.getId(), 4, 30, new GeoLocation(12.2958, 76.6394)));
    }

    @Test
    void hotterWeatherShortensAutoPredictedShelfLife() {
        SpoilageRiskEngine engine = new SpoilageRiskEngine();
        var coolPaneer = engine.predictShelfLifePure("Paneer Butter Masala", FoodType.VEG, 20.0, true);
        var hotPaneer = engine.predictShelfLifePure("Paneer Butter Masala", FoodType.VEG, 36.0, true);
        var dryBiscuits = engine.predictShelfLifePure("Dry Bakery Biscuits", FoodType.VEG, 36.0, true);

        assertTrue(coolPaneer.safeMinutes() > hotPaneer.safeMinutes(),
                "Warmer outdoor temperature must shorten predicted safe duration");
        assertTrue(dryBiscuits.safeMinutes() > hotPaneer.safeMinutes(),
                "Dry snacks must last longer than paneer gravy at the same temperature");
    }

    @Test
    void autoCancelTriggersWhenUnder25MinSafeLifeRemainsInTransit() {
        SessionManager.getInstance().setDemoMode(true);
        DonationService service = new DonationService();

        FoodDonation delayed = new FoodDonation();
        delayed.setDonorId(2);
        delayed.setClaimedByReceiverId(4);
        delayed.setFoodName("Maggi Noodles");
        delayed.setFoodType(FoodType.VEG);
        delayed.setQuantityServings(50);
        delayed.setPreparedTime(LocalDateTime.now().minusHours(5));
        delayed.setBestBeforeTime(LocalDateTime.now().plusMinutes(18)); // under 25 min safe buffer
        delayed.setLocation(new GeoLocation(12.9756, 77.6066));
        delayed.setSafetyChecked(true);
        delayed.setStatus(DonationStatus.CLAIMED);
        DemoDataStore.addDonation(delayed);

        int cancelled = service.enforceInTransitSafetyAndAutoCancel();
        assertTrue(cancelled >= 1);
        assertEquals(DonationStatus.CANCELLED, delayed.getStatus());

        var receiverNotes = DemoDataStore.getNotifications(4);
        assertTrue(receiverNotes.stream().anyMatch(n ->
                n.getMessage().contains("Maggi Noodles") && n.getMessage().contains("automatically cancelled")),
                "Receiver must receive notification explaining why claimed food was cancelled");
    }

    @Test
    void fairnessCapPriorityWindowAndBreakdownWorkTogether() {
        FairnessMatchingService fms = new FairnessMatchingService();
        FoodDonation megaDrop = new FoodDonation();
        megaDrop.setQuantityServings(200);
        megaDrop.setRemainingServings(200);
        megaDrop.setCreatedAt(LocalDateTime.now().minusMinutes(2)); // inside 10-min priority window
        megaDrop.setLocation(new GeoLocation(12.9756, 77.6066));

        Receiver bigRecentlyFed = new Receiver();
        bigRecentlyFed.setCapacityServings(250);
        bigRecentlyFed.setLocation(new GeoLocation(12.9760, 77.6070));

        var score = fms.scoreMatch(megaDrop, bigRecentlyFed, LocalDateTime.now().minusHours(2), LocalDateTime.now());
        assertTrue(score.normalizedScore100() > 0 && score.hoursSinceLastMeal() == 2);
        assertEquals(120, fms.computeFairShareCap(200, 200, 250)); // 60% cap on 200-serving mega-drop
        assertTrue(fms.getPriorityWindowRemainingSeconds(megaDrop, 2, LocalDateTime.now()) > 0);
        assertEquals(0L, fms.getPriorityWindowRemainingSeconds(megaDrop, 24, LocalDateTime.now()));
    }
}
