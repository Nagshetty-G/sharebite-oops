package com.sharebite.service;

import com.sharebite.dao.TaskDao;
import com.sharebite.dao.UserDao;
import com.sharebite.model.DeliveryPerson;
import com.sharebite.model.DeliveryTask;
import com.sharebite.model.FoodDonation;
import com.sharebite.model.GeoLocation;
import com.sharebite.model.User;
import com.sharebite.util.ActivityLogger;
import com.sharebite.util.DemoDataStore;
import com.sharebite.util.DistanceUtil;
import com.sharebite.util.SessionManager;

import java.util.Comparator;
import java.util.List;

/** Service managing delivery partner availability and last-mile task lifecycle. */
public class DeliveryService {
    private final TaskDao taskDao = new TaskDao();
    private final UserDao userDao = new UserDao();
    private final DonationService donationService = new DonationService();
    private final SpoilageRiskEngine spoilageEngine = new SpoilageRiskEngine();

    public boolean toggleAvailability(int deliveryPersonId, boolean available) {
        if (SessionManager.getInstance().isDemoMode()) return true;
        return userDao.updateDeliveryAvailability(deliveryPersonId, available);
    }

    public boolean updateLiveLocation(int deliveryPersonId, double lat, double lng) {
        if (SessionManager.getInstance().isDemoMode()) {
            DemoDataStore.getUsers().stream()
                    .filter(u -> u.getId() == deliveryPersonId && u instanceof DeliveryPerson)
                    .map(u -> (DeliveryPerson) u)
                    .findFirst()
                    .ifPresent(dp -> dp.setCurrentLocation(new GeoLocation(lat, lng)));
            DemoDataStore.getTasks().stream()
                    .filter(t -> Integer.valueOf(deliveryPersonId).equals(t.getDeliveryPersonId()))
                    .forEach(t -> { t.setRiderLat(lat); t.setRiderLng(lng); });
            return true;
        }
        boolean ok = userDao.updateDeliveryLocation(deliveryPersonId, lat, lng);
        if (ok) ActivityLogger.log("Delivery#" + deliveryPersonId, String.format("Updated live location (%.5f, %.5f)", lat, lng));
        return ok;
    }

    public List<DeliveryPerson> getActiveRiders() {
        List<User> users = SessionManager.getInstance().isDemoMode()
                ? DemoDataStore.getUsers()
                : userDao.findAll();
        return users.stream()
                .filter(u -> u instanceof DeliveryPerson dp && dp.isAvailable())
                .map(u -> (DeliveryPerson) u)
                .toList();
    }

    public List<DeliveryTask> getOpenTasksSortedByDistance(GeoLocation riderLocation) {
        List<DeliveryTask> tasks = SessionManager.getInstance().isDemoMode()
                ? DemoDataStore.getTasks().stream().filter(t -> "OPEN".equals(t.getStatus())).toList()
                : taskDao.findOpenTasks();
        tasks.forEach(t -> t.setDistanceKm(DistanceUtil.calculateKm(riderLocation, t.getPickupLocation())));
        return tasks.stream()
                .sorted(Comparator.comparingDouble(DeliveryTask::getDistanceKm))
                .toList();
    }

    public List<DeliveryTask> getMyTasks(int deliveryPersonId) {
        if (SessionManager.getInstance().isDemoMode()) {
            return DemoDataStore.getTasks().stream()
                    .filter(t -> Integer.valueOf(deliveryPersonId).equals(t.getDeliveryPersonId()))
                    .toList();
        }
        return taskDao.findByDeliveryPerson(deliveryPersonId);
    }

    public boolean acceptTask(int taskId, int deliveryPersonId) {
        if (SessionManager.getInstance().isDemoMode()) {
            DemoDataStore.getTasks().stream().filter(t -> t.getId() == taskId).findFirst().ifPresent(t -> {
                t.setDeliveryPersonId(deliveryPersonId);
                t.setStatus("ASSIGNED");
                syncDemoDonationStatus(t.getDonationId(), com.sharebite.model.enums.DonationStatus.ASSIGNED);
            });
            return true;
        }
        boolean ok = taskDao.acceptTask(taskId, deliveryPersonId);
        if (ok) ActivityLogger.log("Delivery#" + deliveryPersonId, "Accepted task #" + taskId);
        return ok;
    }

    public boolean markPickedUp(int taskId, int deliveryPersonId) {
        if (SessionManager.getInstance().isDemoMode()) {
            DemoDataStore.getTasks().stream().filter(t -> t.getId() == taskId).findFirst().ifPresent(t -> {
                t.setStatus("PICKED_UP");
                syncDemoDonationStatus(t.getDonationId(), com.sharebite.model.enums.DonationStatus.PICKED_UP);
            });
            return true;
        }
        boolean ok = taskDao.advanceTaskStatus(taskId, "PICKED_UP");
        if (ok) ActivityLogger.log("Delivery#" + deliveryPersonId, "Marked task #" + taskId + " PICKED_UP");
        return ok;
    }

    public boolean markDelivered(int taskId, int deliveryPersonId) {
        if (SessionManager.getInstance().isDemoMode()) {
            DeliveryTask task = DemoDataStore.getTasks().stream()
                    .filter(t -> t.getId() == taskId).findFirst().orElse(null);
            if (task == null) return false;
            FoodDonation don = DemoDataStore.getDonations().stream()
                    .filter(d -> d.getId() == task.getDonationId()).findFirst().orElse(null);
            if (don != null) {
                SpoilageRiskEngine.SpoilageAssessment sp = spoilageEngine.assess(don, task.getDropLocation());
                if (spoilageEngine.isCriticalInTransit(sp)) {
                    donationService.cancelForInTransitSpoilage(don, sp.safeRemainingMinutes());
                    return false;
                }
            }
            task.setStatus("DELIVERED");
            syncDemoDonationStatus(task.getDonationId(), com.sharebite.model.enums.DonationStatus.DELIVERED);
            return true;
        }
        donationService.enforceInTransitSafetyAndAutoCancel();
        boolean ok = taskDao.advanceTaskStatus(taskId, "DELIVERED");
        if (ok) ActivityLogger.log("Delivery#" + deliveryPersonId, "Marked task #" + taskId + " DELIVERED");
        return ok;
    }

    private void syncDemoDonationStatus(int donationId, com.sharebite.model.enums.DonationStatus status) {
        DemoDataStore.getDonations().stream()
                .filter(d -> d.getId() == donationId)
                .findFirst()
                .ifPresent(d -> d.setStatus(status));
    }
}
