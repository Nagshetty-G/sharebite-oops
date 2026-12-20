package com.sharebite.service;

import com.sharebite.dao.DonationDao;
import com.sharebite.util.ActivityLogger;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Background daemon using ScheduledExecutorService to auto-expire
 * food donations whose best_before_time has passed.
 */
public final class ExpirySchedulerService {
    private static ExpirySchedulerService instance;
    private ScheduledExecutorService scheduler;
    private final DonationDao donationDao = new DonationDao();
    private final DonationService donationService = new DonationService();

    private ExpirySchedulerService() {}

    public static synchronized ExpirySchedulerService getInstance() {
        if (instance == null) {
            instance = new ExpirySchedulerService();
        }
        return instance;
    }

    public void start() {
        if (scheduler != null && !scheduler.isShutdown()) {
            return;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "sharebite-expiry-scheduler");
            t.setDaemon(true);
            return t;
        });
        scheduler.scheduleAtFixedRate(this::runExpiryCheck, 10, 30, TimeUnit.SECONDS);
    }

    private void runExpiryCheck() {
        try {
            int expiredCount = donationDao.markExpiredDonations();
            if (expiredCount > 0) {
                ActivityLogger.log("ExpiryScheduler", "Auto-expired " + expiredCount + " stale donations.");
            }
            int cancelledInTransit = donationService.enforceInTransitSafetyAndAutoCancel();
            if (cancelledInTransit > 0) {
                ActivityLogger.log("ExpiryScheduler", "Auto-cancelled " + cancelledInTransit + " delayed in-transit donations (<= 25m safe life left).");
            }
        } catch (Exception e) {
            // Do not crash background thread if DB is temporarily unreachable
            System.err.println("Expiry check skipped: " + e.getMessage());
        }
    }

    public void stop() {
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
    }
}
