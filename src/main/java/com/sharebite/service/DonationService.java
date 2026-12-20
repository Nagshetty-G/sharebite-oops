package com.sharebite.service;

import com.sharebite.dao.DonationDao;
import com.sharebite.dao.NotificationDao;
import com.sharebite.exception.DonationAlreadyClaimedException;
import com.sharebite.exception.DonationExpiredException;
import com.sharebite.exception.InvalidInputException;
import com.sharebite.model.FoodDonation;
import com.sharebite.model.GeoLocation;
import com.sharebite.model.Notification;
import com.sharebite.model.enums.DonationStatus;
import com.sharebite.model.enums.FoodType;
import com.sharebite.util.ActivityLogger;
import com.sharebite.util.DemoDataStore;
import com.sharebite.util.DistanceUtil;
import com.sharebite.util.SessionManager;

import java.time.LocalDateTime;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Donation business logic featuring:
 * - Method overloading (searchDonations)
 * - Java Streams & Lambdas for filtering/sorting
 * - Atomic transaction delegation for claiming
 */
public class DonationService {
    private final DonationDao donationDao = new DonationDao();
    private final NotificationDao notificationDao = new NotificationDao();
    private final SpoilageRiskEngine spoilageEngine = new SpoilageRiskEngine();
    private final FairnessMatchingService fairnessService = new FairnessMatchingService();

    public FoodDonation postDonation(FoodDonation donation) throws InvalidInputException {
        if (!donation.isSafetyChecked()) {
            throw new InvalidInputException("You must complete the food-safety checklist before posting.");
        }
        if (donation.getBestBeforeTime() == null || donation.getBestBeforeTime().isBefore(donation.getPreparedTime())) {
            throw new InvalidInputException("Best-before time must be after prepared time.");
        }
        donation.setStatus(DonationStatus.POSTED);
        if (SessionManager.getInstance().isDemoMode()) {
            return DemoDataStore.addDonation(donation);
        }
        FoodDonation saved = donationDao.save(donation);
        ActivityLogger.log("Donor#" + donation.getDonorId(), "Posted donation #" + saved.getId() + " (" + saved.getFoodName() + ")");
        return saved;
    }

    public List<FoodDonation> getDonationsByDonor(int donorId) {
        if (SessionManager.getInstance().isDemoMode()) {
            return DemoDataStore.getDonations().stream().filter(d -> d.getDonorId() == donorId).toList();
        }
        return donationDao.findByDonorId(donorId);
    }

    public List<FoodDonation> getDonationsByReceiver(int receiverId) {
        if (SessionManager.getInstance().isDemoMode()) {
            return DemoDataStore.getDonations().stream()
                    .filter(d -> Integer.valueOf(receiverId).equals(d.getClaimedByReceiverId()))
                    .toList();
        }
        return donationDao.findByReceiverId(receiverId);
    }

    public List<FoodDonation> getAvailableDonationsSorted(GeoLocation receiverOrigin) {
        List<FoodDonation> available = SessionManager.getInstance().isDemoMode()
                ? DemoDataStore.getDonations().stream().filter(d -> d.getStatus() == DonationStatus.POSTED).toList()
                : donationDao.findAvailable();
        return DistanceUtil.sortNearestFirst(available, receiverOrigin);
    }

    /** Ranks available drops by Fairness-Weighted Matching (time since last meal + capacity + distance). */
    public List<FoodDonation> getAvailableDonationsFairnessRanked(com.sharebite.model.Receiver receiver) {
        List<FoodDonation> available = SessionManager.getInstance().isDemoMode()
                ? DemoDataStore.getDonations().stream().filter(d -> d.getStatus() == DonationStatus.POSTED).toList()
                : donationDao.findAvailable();
        return fairnessService.rankDonationsForReceiver(available, receiver,
                receiver != null ? receiver.getLastMealReceivedAt() : null);
    }

    public SpoilageRiskEngine.SpoilageAssessment assessSpoilage(FoodDonation d, GeoLocation receiverOrigin) {
        return spoilageEngine.assess(d, receiverOrigin);
    }

    public FairnessMatchingService.FairnessScore assessFairness(FoodDonation d, com.sharebite.model.Receiver receiver) {
        return fairnessService.scoreMatch(d, receiver,
                receiver != null ? receiver.getLastMealReceivedAt() : null, LocalDateTime.now());
    }

    public int getFairShareCap(FoodDonation d, com.sharebite.model.Receiver receiver) {
        int cap = receiver != null ? receiver.getCapacityServings() : 80;
        return fairnessService.computeFairShareCap(d.getQuantityServings(), d.getRemainingServings(), cap);
    }

    public long getPriorityWindowRemainingSeconds(FoodDonation d, com.sharebite.model.Receiver receiver) {
        long hrs = (receiver != null && receiver.getLastMealReceivedAt() != null)
                ? Math.max(0L, java.time.Duration.between(receiver.getLastMealReceivedAt(), LocalDateTime.now()).toHours())
                : 72L;
        return fairnessService.getPriorityWindowRemainingSeconds(d, hrs, LocalDateTime.now());
    }

    public List<String> getClaimsLedger(int donationId) {
        if (SessionManager.getInstance().isDemoMode()) {
            return DemoDataStore.getTasks().stream()
                    .filter(t -> t.getDonationId() == donationId)
                    .map(t -> (t.getDropAddress() != null ? t.getDropAddress() : "Shelter") + ": " + t.getQuantityServings())
                    .toList();
        }
        return donationDao.findClaimsSummary(donationId);
    }

    // --- Method Overloading Demo (3 overloads of searchDonations) ---

    public List<FoodDonation> searchDonations(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return donationDao.findAvailable();
        }
        return donationDao.searchByKeyword(keyword);
    }

    public List<FoodDonation> searchDonations(FoodType type) {
        return donationDao.findAvailable().stream()
                .filter(d -> type == null || d.getFoodType() == type)
                .toList();
    }

    public List<FoodDonation> searchDonations(double lat, double lng, double radiusKm) {
        GeoLocation origin = new GeoLocation(lat, lng);
        List<FoodDonation> withinRadius = donationDao.findAvailable().stream()
                .filter(d -> DistanceUtil.calculateKm(origin, d.getLocation()) <= radiusKm)
                .toList();
        return DistanceUtil.sortNearestFirst(withinRadius, origin);
    }

    public void claimDonation(int donationId, int receiverId)
            throws DonationExpiredException, DonationAlreadyClaimedException {
        claimBatch(donationId, receiverId, -1, null);
    }

    /**
     * Split-Batch Claim with Dynamic Spoilage & Safe-Transit check.
     * Multiple shelters can split a large donation concurrently; unsafe transit is blocked.
     */
    public void claimBatch(int donationId, int receiverId, int requestedServings, GeoLocation receiverOrigin)
            throws DonationExpiredException, DonationAlreadyClaimedException {
        if (SessionManager.getInstance().isDemoMode()) {
            FoodDonation target = DemoDataStore.getDonations().stream()
                    .filter(d -> d.getId() == donationId).findFirst()
                    .orElseThrow(() -> new DonationAlreadyClaimedException("Donation not found."));
            if (target.getBestBeforeTime().isBefore(LocalDateTime.now())) {
                throw new DonationExpiredException("This food donation has already expired.");
            }
            SpoilageRiskEngine.SpoilageAssessment assessment = spoilageEngine.assess(target, receiverOrigin);
            if (!assessment.isSafeToClaim()) {
                throw new DonationExpiredException("Blocked by Safe-Transit Engine: food freshness ("
                        + assessment.freshnessScore() + "%) is too low for "
                        + assessment.estimatedTransitMinutes() + " min ride at "
                        + String.format("%.1f°C", assessment.ambientTempC()) + ".");
            }
            int remaining = target.getRemainingServings();
            if (target.getStatus() != DonationStatus.POSTED || remaining <= 0) {
                throw new DonationAlreadyClaimedException("This donation was already fully claimed.");
            }
            com.sharebite.model.Receiver rec = DemoDataStore.getUsers().stream()
                    .filter(u -> u.getId() == receiverId && u instanceof com.sharebite.model.Receiver)
                    .map(u -> (com.sharebite.model.Receiver) u)
                    .findFirst().orElse(null);
            long lockSec = getPriorityWindowRemainingSeconds(target, rec);
            if (lockSec > 0) {
                throw new DonationAlreadyClaimedException("Hunger-First Priority Window active ("
                        + (lockSec / 60 + 1) + "m left) for shelters waiting 18+ hours.");
            }
            int fairCap = getFairShareCap(target, rec);
            int claimQty = (requestedServings <= 0) ? Math.min(remaining, fairCap) : Math.min(requestedServings, remaining);
            if (requestedServings > fairCap && target.getQuantityServings() >= 100) {
                throw new DonationAlreadyClaimedException("Fair-Share Cap: max " + fairCap
                        + " servings per shelter on large drops so others can share.");
            }
            int newRem = remaining - claimQty;
            target.setRemainingServings(newRem);
            if (newRem == 0) target.setStatus(DonationStatus.CLAIMED);
            target.setClaimedByReceiverId(receiverId);
            DemoDataStore.getUsers().stream()
                    .filter(u -> u.getId() == receiverId && u instanceof com.sharebite.model.Receiver)
                    .map(u -> (com.sharebite.model.Receiver) u)
                    .findFirst()
                    .ifPresent(r -> r.setLastMealReceivedAt(LocalDateTime.now()));
            FoodDonation batchCopy = new FoodDonation(target);
            batchCopy.setQuantityServings(claimQty);
            DemoDataStore.addTaskForDonation(batchCopy);
            return;
        }
        java.util.Optional<FoodDonation> existingOpt = donationDao.findById(donationId);
        if (existingOpt.isPresent()) {
            SpoilageRiskEngine.SpoilageAssessment assessment = spoilageEngine.assess(existingOpt.get(), receiverOrigin);
            if (!assessment.isSafeToClaim()) {
                throw new DonationExpiredException("Blocked by Safe-Transit Engine: freshness "
                        + assessment.freshnessScore() + "% is unsafe for "
                        + assessment.estimatedTransitMinutes() + " min ride at "
                        + String.format("%.1f°C", assessment.ambientTempC()) + ".");
            }
        }
        donationDao.claimBatch(donationId, receiverId, requestedServings);
        donationDao.findById(donationId).ifPresent(d ->
                notificationDao.save(new Notification(d.getDonorId(),
                        "Donation Batch Claimed!",
                        "A shelter claimed " + (requestedServings > 0 ? requestedServings + " servings from '" : "'") + d.getFoodName() + "'.")));
        ActivityLogger.log("Receiver#" + receiverId, "Claimed batch (" + requestedServings + ") of donation #" + donationId);
    }

    public boolean cancelDonation(FoodDonation donation) throws InvalidInputException {
        if (!donation.getStatus().canTransitionTo(DonationStatus.CANCELLED)) {
            throw new InvalidInputException("Cannot cancel donation in status: " + donation.getStatus());
        }
        if (SessionManager.getInstance().isDemoMode()) {
            donation.setStatus(DonationStatus.CANCELLED);
            return true;
        }
        boolean ok = donationDao.updateStatus(donation.getId(), DonationStatus.CANCELLED);
        if (ok) {
            ActivityLogger.log("Donor#" + donation.getDonorId(), "Cancelled donation #" + donation.getId());
        }
        return ok;
    }

    public boolean confirmReceipt(FoodDonation donation) throws InvalidInputException {
        if (donation.getStatus() != DonationStatus.PICKED_UP && donation.getStatus() != DonationStatus.DELIVERED) {
            throw new InvalidInputException("Receipt can only be confirmed after pickup/delivery.");
        }
        if (SessionManager.getInstance().isDemoMode()) {
            donation.setStatus(DonationStatus.DELIVERED);
            return true;
        }
        boolean ok = donationDao.updateStatus(donation.getId(), DonationStatus.DELIVERED);
        if (ok) {
            ActivityLogger.log("Receiver", "Confirmed receipt of donation #" + donation.getId());
        }
        return ok;
    }

    /**
     * In-Transit Spoilage Guard:
     * Automatically cancels undelivered claimed/assigned/picked-up food if <= 25 min of safe shelf life remains,
     * and notifies the Receiver with the exact reason.
     */
    public int enforceInTransitSafetyAndAutoCancel() {
        List<FoodDonation> list = SessionManager.getInstance().isDemoMode()
                ? new java.util.ArrayList<>(DemoDataStore.getDonations())
                : donationDao.findAll();
        int cancelledCount = 0;
        for (FoodDonation d : list) {
            DonationStatus st = d.getStatus();
            if (st != DonationStatus.CLAIMED && st != DonationStatus.ASSIGNED && st != DonationStatus.PICKED_UP) {
                continue;
            }
            SpoilageRiskEngine.SpoilageAssessment sp = spoilageEngine.assess(d, null);
            if (spoilageEngine.isCriticalInTransit(sp)) {
                if (cancelForInTransitSpoilage(d, sp.safeRemainingMinutes())) {
                    cancelledCount++;
                }
            }
        }
        return cancelledCount;
    }

    public boolean cancelForInTransitSpoilage(FoodDonation d, long safeMinsLeft) {
        if (d == null || !d.getStatus().canTransitionTo(DonationStatus.CANCELLED)) {
            return false;
        }
        String reason = "Claimed food '" + d.getFoodName() + "' was automatically cancelled because only "
                + safeMinsLeft + " min of safe shelf-life remained during transit (safety limit: "
                + SpoilageRiskEngine.AUTO_CANCEL_BUFFER_MINUTES + " min).";

        if (SessionManager.getInstance().isDemoMode()) {
            d.setStatus(DonationStatus.CANCELLED);
            DemoDataStore.getTasks().stream()
                    .filter(t -> t.getDonationId() == d.getId()
                            && ("OPEN".equals(t.getStatus()) || "ASSIGNED".equals(t.getStatus()) || "PICKED_UP".equals(t.getStatus())))
                    .forEach(t -> t.setStatus("CANCELLED"));
            if (d.getClaimedByReceiverId() != null) {
                DemoDataStore.addNotification(new Notification(d.getClaimedByReceiverId(), "Food Cancelled (Safety Alert)", reason));
            }
            DemoDataStore.addNotification(new Notification(1, "In-Transit Auto-Cancel", reason));
            ActivityLogger.log("SpoilageGuard", reason);
            return true;
        }
        boolean ok = donationDao.updateStatus(d.getId(), DonationStatus.CANCELLED);
        if (ok) {
            if (d.getClaimedByReceiverId() != null) {
                notificationDao.save(new Notification(d.getClaimedByReceiverId(), "Food Cancelled (Safety Alert)", reason));
            }
            notificationDao.save(new Notification(1, "In-Transit Auto-Cancel", reason));
            ActivityLogger.log("SpoilageGuard", reason);
        }
        return ok;
    }
}
