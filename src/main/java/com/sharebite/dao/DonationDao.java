package com.sharebite.dao;

import com.sharebite.exception.DatabaseException;
import com.sharebite.exception.DonationAlreadyClaimedException;
import com.sharebite.exception.DonationExpiredException;
import com.sharebite.model.FoodDonation;
import com.sharebite.model.GeoLocation;
import com.sharebite.model.enums.DonationStatus;
import com.sharebite.model.enums.FoodType;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;

/**
 * JDBC DAO for FoodDonation featuring JOINs, LIKE filters, GROUP BY statistics,
 * SUM/COUNT aggregates, and an atomic JDBC transaction for claiming donations.
 */
public class DonationDao implements CrudDao<FoodDonation, Integer> {

    private static final String BASE_JOIN_SELECT = """
            SELECT fd.*, d.name AS donor_name, r.name AS receiver_name
            FROM food_donations fd
            JOIN users d ON fd.donor_id = d.id
            LEFT JOIN users r ON fd.claimed_by_receiver_id = r.id
            """;

    @Override
    public FoodDonation save(FoodDonation d) {
        String sql = """
                INSERT INTO food_donations
                (donor_id, food_name, food_type, quantity_servings, remaining_servings, prepared_time, best_before_time,
                 pickup_window, pickup_address, latitude, longitude, notes, safety_checked, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, d.getDonorId());
            ps.setString(2, d.getFoodName());
            ps.setString(3, d.getFoodType().name());
            ps.setInt(4, d.getQuantityServings());
            ps.setInt(5, d.getRemainingServings());
            ps.setTimestamp(6, Timestamp.valueOf(d.getPreparedTime()));
            ps.setTimestamp(7, Timestamp.valueOf(d.getBestBeforeTime()));
            ps.setString(8, d.getPickupWindow());
            ps.setString(9, d.getPickupAddress());
            ps.setDouble(10, d.getLocation().getLatitude());
            ps.setDouble(11, d.getLocation().getLongitude());
            ps.setString(12, d.getNotes());
            ps.setBoolean(13, d.isSafetyChecked());
            ps.setString(14, d.getStatus().name());
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    d.setId(keys.getInt(1));
                }
            }
            return d;
        } catch (SQLException e) {
            throw new DatabaseException("Failed to save food donation", e);
        }
    }

    @Override
    public Optional<FoodDonation> findById(Integer id) {
        String sql = BASE_JOIN_SELECT + " WHERE fd.id = ?";
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DatabaseException("Error finding donation by id", e);
        }
    }

    @Override
    public List<FoodDonation> findAll() {
        String sql = BASE_JOIN_SELECT + " ORDER BY fd.created_at DESC";
        return queryList(sql, ps -> {});
    }

    public List<FoodDonation> findByDonorId(int donorId) {
        String sql = BASE_JOIN_SELECT + " WHERE fd.donor_id = ? ORDER BY fd.created_at DESC";
        return queryList(sql, ps -> ps.setInt(1, donorId));
    }

    public List<FoodDonation> findByReceiverId(int receiverId) {
        String sql = BASE_JOIN_SELECT + " WHERE fd.claimed_by_receiver_id = ? ORDER BY fd.created_at DESC";
        return queryList(sql, ps -> ps.setInt(1, receiverId));
    }

    public List<FoodDonation> findAvailable() {
        String sql = BASE_JOIN_SELECT + " WHERE fd.status = 'POSTED' AND fd.best_before_time > NOW() ORDER BY fd.best_before_time ASC";
        return queryList(sql, ps -> {});
    }

    public List<FoodDonation> searchByKeyword(String keyword) {
        String sql = BASE_JOIN_SELECT + " WHERE fd.status = 'POSTED' AND fd.food_name LIKE ? ORDER BY fd.best_before_time ASC";
        return queryList(sql, ps -> ps.setString(1, "%" + keyword.trim() + "%"));
    }

    /**
     * Atomic JDBC transaction preventing two receivers from claiming the same donation.
     */
    public void claimDonation(int donationId, int receiverId)
            throws DonationExpiredException, DonationAlreadyClaimedException {
        claimBatch(donationId, receiverId, -1);
    }

    /**
     * Atomic Split-Batch Claim transaction: lets multiple shelters claim portions of a large
     * donation concurrently using SELECT ... FOR UPDATE, updating remaining_servings and last_meal_received_at.
     *
     * @param requestedServings number of servings to claim, or -1 to claim all remaining servings
     */
    public void claimBatch(int donationId, int receiverId, int requestedServings)
            throws DonationExpiredException, DonationAlreadyClaimedException {
        String lockSql = "SELECT status, best_before_time, quantity_servings, remaining_servings FROM food_donations WHERE id = ? FOR UPDATE";
        String updateSql = "UPDATE food_donations SET status = ?, remaining_servings = ?, claimed_by_receiver_id = ? WHERE id = ?";
        String insertClaimSql = "INSERT INTO donation_claims (donation_id, receiver_id, claimed_servings, status) VALUES (?, ?, ?, 'CLAIMED')";
        String insertTaskSql = "INSERT IGNORE INTO delivery_tasks (donation_id, status) VALUES (?, 'OPEN')";
        String updateLastMealSql = "UPDATE receiver_profiles SET last_meal_received_at = NOW() WHERE user_id = ?";

        try (Connection conn = DBConnection.getInstance().getConnection()) {
            conn.setAutoCommit(false);
            try {
                DonationStatus currentStatus;
                LocalDateTime bestBefore;
                int remaining;

                try (PreparedStatement lockPs = conn.prepareStatement(lockSql)) {
                    lockPs.setInt(1, donationId);
                    try (ResultSet rs = lockPs.executeQuery()) {
                        if (!rs.next()) {
                            throw new DatabaseException("Donation #" + donationId + " not found.");
                        }
                        currentStatus = DonationStatus.valueOf(rs.getString("status"));
                        bestBefore = rs.getTimestamp("best_before_time").toLocalDateTime();
                        int remCol = rs.getInt("remaining_servings");
                        remaining = remCol > 0 ? remCol : rs.getInt("quantity_servings");
                    }
                }

                if (bestBefore.isBefore(LocalDateTime.now()) || currentStatus == DonationStatus.EXPIRED) {
                    conn.rollback();
                    throw new DonationExpiredException("This food donation has already expired.");
                }
                if (currentStatus != DonationStatus.POSTED || remaining <= 0) {
                    conn.rollback();
                    throw new DonationAlreadyClaimedException("This donation was already fully claimed or closed.");
                }

                int claimQty = (requestedServings <= 0) ? remaining : Math.min(requestedServings, remaining);
                int newRemaining = remaining - claimQty;
                DonationStatus nextStatus = (newRemaining == 0) ? DonationStatus.CLAIMED : DonationStatus.POSTED;

                try (PreparedStatement updPs = conn.prepareStatement(updateSql)) {
                    updPs.setString(1, nextStatus.name());
                    updPs.setInt(2, newRemaining);
                    updPs.setInt(3, receiverId);
                    updPs.setInt(4, donationId);
                    updPs.executeUpdate();
                }

                try (PreparedStatement claimPs = conn.prepareStatement(insertClaimSql)) {
                    claimPs.setInt(1, donationId);
                    claimPs.setInt(2, receiverId);
                    claimPs.setInt(3, claimQty);
                    claimPs.executeUpdate();
                }

                try (PreparedStatement taskPs = conn.prepareStatement(insertTaskSql)) {
                    taskPs.setInt(1, donationId);
                    taskPs.executeUpdate();
                }

                try (PreparedStatement mealPs = conn.prepareStatement(updateLastMealSql)) {
                    mealPs.setInt(1, receiverId);
                    mealPs.executeUpdate();
                }

                conn.commit();
            } catch (DonationExpiredException | DonationAlreadyClaimedException ex) {
                throw ex;
            } catch (SQLException ex) {
                conn.rollback();
                throw new DatabaseException("Transaction failed while claiming donation batch", ex);
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new DatabaseException("Database connection error during split-batch claim", e);
        }
    }

    public boolean updateStatus(int donationId, DonationStatus newStatus) {
        String sql = "UPDATE food_donations SET status = ? WHERE id = ?";
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newStatus.name());
            ps.setInt(2, donationId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException("Error updating donation status", e);
        }
    }

    /** Called by ExpirySchedulerService to auto-expire stale POSTED donations. */
    public int markExpiredDonations() {
        String sql = "UPDATE food_donations SET status = 'EXPIRED' WHERE status = 'POSTED' AND best_before_time <= NOW()";
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new DatabaseException("Error auto-expiring donations", e);
        }
    }

    /** Aggregate SUM of servings delivered (for Admin Dashboard). */
    public int getTotalMealsSaved() {
        String sql = "SELECT COALESCE(SUM(quantity_servings), 0) FROM food_donations WHERE status IN ('CLAIMED', 'ASSIGNED', 'PICKED_UP', 'DELIVERED')";
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException e) {
            throw new DatabaseException("Error calculating total meals saved", e);
        }
    }

    /** GROUP BY statistics for Admin BarChart. */
    public Map<DonationStatus, Integer> getDonationCountsByStatus() {
        String sql = "SELECT status, COUNT(*) AS cnt FROM food_donations GROUP BY status";
        Map<DonationStatus, Integer> map = new TreeMap<>();
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                map.put(DonationStatus.valueOf(rs.getString("status")), rs.getInt("cnt"));
            }
            return map;
        } catch (SQLException e) {
            throw new DatabaseException("Error grouping donations by status", e);
        }
    }

    @Override
    public boolean update(FoodDonation d) {
        String sql = "UPDATE food_donations SET food_name = ?, quantity_servings = ?, notes = ?, status = ? WHERE id = ?";
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, d.getFoodName());
            ps.setInt(2, d.getQuantityServings());
            ps.setString(3, d.getNotes());
            ps.setString(4, d.getStatus().name());
            ps.setInt(5, d.getId());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException("Error updating donation", e);
        }
    }

    @Override
    public boolean delete(Integer id) {
        String sql = "DELETE FROM food_donations WHERE id = ?";
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException("Error deleting donation", e);
        }
    }

    @FunctionalInterface
    private interface StatementBinder {
        void bind(PreparedStatement ps) throws SQLException;
    }

    private List<FoodDonation> queryList(String sql, StatementBinder binder) {
        List<FoodDonation> list = new ArrayList<>();
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            binder.bind(ps);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
            return list;
        } catch (SQLException e) {
            throw new DatabaseException("Error querying donations", e);
        }
    }

    private FoodDonation mapRow(ResultSet rs) throws SQLException {
        FoodDonation d = new FoodDonation();
        d.setId(rs.getInt("id"));
        d.setDonorId(rs.getInt("donor_id"));
        d.setDonorName(rs.getString("donor_name"));
        int recId = rs.getInt("claimed_by_receiver_id");
        d.setClaimedByReceiverId(rs.wasNull() ? null : recId);
        d.setReceiverName(rs.getString("receiver_name"));
        d.setFoodName(rs.getString("food_name"));
        d.setFoodType(FoodType.valueOf(rs.getString("food_type")));
        d.setQuantityServings(rs.getInt("quantity_servings"));
        int rem = rs.getInt("remaining_servings");
        d.setRemainingServings(rem > 0 ? rem : d.getQuantityServings());
        d.setPreparedTime(rs.getTimestamp("prepared_time").toLocalDateTime());
        d.setBestBeforeTime(rs.getTimestamp("best_before_time").toLocalDateTime());
        d.setPickupWindow(rs.getString("pickup_window"));
        d.setPickupAddress(rs.getString("pickup_address"));
        d.setLocation(new GeoLocation(rs.getDouble("latitude"), rs.getDouble("longitude")));
        d.setNotes(rs.getString("notes"));
        d.setSafetyChecked(rs.getBoolean("safety_checked"));
        d.setStatus(DonationStatus.valueOf(rs.getString("status")));
        Timestamp created = rs.getTimestamp("created_at");
        if (created != null) d.setCreatedAt(created.toLocalDateTime());
        return d;
    }

    public List<String> findClaimsSummary(int donationId) {
        String sql = "SELECT u.full_name, dc.claimed_servings FROM donation_claims dc JOIN users u ON u.id = dc.receiver_id WHERE dc.donation_id = ? ORDER BY dc.claimed_at ASC";
        List<String> list = new ArrayList<>();
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, donationId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(rs.getString("full_name") + ": " + rs.getInt("claimed_servings"));
                }
            }
        } catch (SQLException ignored) {}
        return list;
    }
}
