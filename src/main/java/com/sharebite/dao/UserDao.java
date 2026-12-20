package com.sharebite.dao;

import com.sharebite.exception.DatabaseException;
import com.sharebite.model.*;
import com.sharebite.model.enums.Role;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * JDBC DAO for User and role-specific profile tables using PreparedStatement & transactions.
 */
public class UserDao implements CrudDao<User, Integer> {

    @Override
    public User save(User user) {
        String insertUser = "INSERT INTO users (name, email, password_hash, phone, role, status) VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection conn = DBConnection.getInstance().getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(insertUser, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, user.getName());
                ps.setString(2, user.getEmail());
                ps.setString(3, user.getPasswordHash());
                ps.setString(4, user.getPhone());
                ps.setString(5, user.getRole().name());
                ps.setString(6, user.getStatus());
                ps.executeUpdate();

                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        user.setId(keys.getInt(1));
                    }
                }
                insertRoleProfile(conn, user);
                conn.commit();
                return user;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new DatabaseException("Failed to save user: " + user.getEmail(), e);
        }
    }

    private void insertRoleProfile(Connection conn, User user) throws SQLException {
        if (user instanceof Donor d) {
            String sql = "INSERT INTO donor_profiles (user_id, organization_name, donor_type, address, latitude, longitude) VALUES (?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, d.getId());
                ps.setString(2, d.getOrganizationName());
                ps.setString(3, d.getDonorType());
                ps.setString(4, d.getAddress());
                ps.setDouble(5, d.getLocation().getLatitude());
                ps.setDouble(6, d.getLocation().getLongitude());
                ps.executeUpdate();
            }
        } else if (user instanceof Receiver r) {
            String sql = "INSERT INTO receiver_profiles (user_id, organization_name, receiver_type, capacity_servings, address, latitude, longitude) VALUES (?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, r.getId());
                ps.setString(2, r.getOrganizationName());
                ps.setString(3, r.getReceiverType());
                ps.setInt(4, r.getCapacityServings());
                ps.setString(5, r.getAddress());
                ps.setDouble(6, r.getLocation().getLatitude());
                ps.setDouble(7, r.getLocation().getLongitude());
                ps.executeUpdate();
            }
        } else if (user instanceof DeliveryPerson dp) {
            String sql = "INSERT INTO delivery_profiles (user_id, vehicle_type, is_available, current_lat, current_lng) VALUES (?, ?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, dp.getId());
                ps.setString(2, dp.getVehicleType());
                ps.setBoolean(3, dp.isAvailable());
                ps.setDouble(4, dp.getCurrentLocation().getLatitude());
                ps.setDouble(5, dp.getCurrentLocation().getLongitude());
                ps.executeUpdate();
            }
        }
    }

    public Optional<User> findByEmail(String email) {
        String sql = """
                SELECT u.*,
                       dp.organization_name AS donor_org, dp.donor_type, dp.address AS donor_addr, dp.latitude AS donor_lat, dp.longitude AS donor_lng,
                       rp.organization_name AS rec_org, rp.receiver_type, rp.capacity_servings, rp.address AS rec_addr, rp.latitude AS rec_lat, rp.longitude AS rec_lng, rp.last_meal_received_at,
                       dl.vehicle_type, dl.is_available, dl.current_lat, dl.current_lng
                FROM users u
                LEFT JOIN donor_profiles dp ON u.id = dp.user_id
                LEFT JOIN receiver_profiles rp ON u.id = rp.user_id
                LEFT JOIN delivery_profiles dl ON u.id = dl.user_id
                WHERE u.email = ?
                """;
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, email.trim().toLowerCase());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapJoinedUser(rs));
                }
                return Optional.empty();
            }
        } catch (SQLException e) {
            throw new DatabaseException("Error finding user by email: " + e.getMessage(), e);
        }
    }

    @Override
    public Optional<User> findById(Integer id) {
        String sql = "SELECT * FROM users WHERE id = ?";
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapBasicUser(rs));
                }
                return Optional.empty();
            }
        } catch (SQLException e) {
            throw new DatabaseException("Error finding user by id", e);
        }
    }

    @Override
    public List<User> findAll() {
        String sql = "SELECT * FROM users ORDER BY created_at DESC";
        List<User> list = new ArrayList<>();
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapBasicUser(rs));
            }
            return list;
        } catch (SQLException e) {
            throw new DatabaseException("Error listing users", e);
        }
    }

    public boolean updateStatus(int userId, String newStatus) {
        String sql = "UPDATE users SET status = ? WHERE id = ?";
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newStatus);
            ps.setInt(2, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException("Error updating user status", e);
        }
    }

    public boolean updateDeliveryAvailability(int userId, boolean available) {
        String sql = "UPDATE delivery_profiles SET is_available = ? WHERE user_id = ?";
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setBoolean(1, available);
            ps.setInt(2, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException("Error updating delivery availability", e);
        }
    }

    public boolean updateDeliveryLocation(int userId, double lat, double lng) {
        String sql = "UPDATE delivery_profiles SET current_lat = ?, current_lng = ? WHERE user_id = ?";
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDouble(1, lat);
            ps.setDouble(2, lng);
            ps.setInt(3, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException("Error updating delivery live location", e);
        }
    }

    public int countApprovedByRole(Role role) {
        String sql = "SELECT COUNT(*) FROM users WHERE role = ? AND status = 'APPROVED'";
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, role.name());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException e) {
            throw new DatabaseException("Error counting users by role", e);
        }
    }

    public int countApprovedUsers() {
        String sql = "SELECT COUNT(*) FROM users WHERE status = 'APPROVED'";
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException e) {
            throw new DatabaseException("Error counting approved users", e);
        }
    }

    @Override
    public boolean update(User user) {
        String sql = "UPDATE users SET name = ?, phone = ?, status = ? WHERE id = ?";
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, user.getName());
            ps.setString(2, user.getPhone());
            ps.setString(3, user.getStatus());
            ps.setInt(4, user.getId());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException("Error updating user", e);
        }
    }

    @Override
    public boolean delete(Integer id) {
        String sql = "DELETE FROM users WHERE id = ?";
        try (Connection conn = DBConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException("Error deleting user", e);
        }
    }

    private User mapBasicUser(ResultSet rs) throws SQLException {
        Role role = Role.valueOf(rs.getString("role"));
        User u = switch (role) {
            case DONOR -> new Donor();
            case RECEIVER -> new Receiver();
            case DELIVERY_PERSON -> new DeliveryPerson();
            case ADMIN -> new Admin();
        };
        u.setId(rs.getInt("id"));
        u.setName(rs.getString("name"));
        u.setEmail(rs.getString("email"));
        u.setPasswordHash(rs.getString("password_hash"));
        u.setPhone(rs.getString("phone"));
        u.setRole(role);
        u.setStatus(rs.getString("status"));
        Timestamp ts = rs.getTimestamp("created_at");
        if (ts != null) u.setCreatedAt(ts.toLocalDateTime());
        return u;
    }

    private User mapJoinedUser(ResultSet rs) throws SQLException {
        User base = mapBasicUser(rs);
        if (base instanceof Donor d && rs.getString("donor_org") != null) {
            d.setOrganizationName(rs.getString("donor_org"));
            d.setDonorType(rs.getString("donor_type"));
            d.setAddress(rs.getString("donor_addr"));
            d.setLocation(new GeoLocation(rs.getDouble("donor_lat"), rs.getDouble("donor_lng")));
        } else if (base instanceof Receiver r && rs.getString("rec_org") != null) {
            r.setOrganizationName(rs.getString("rec_org"));
            r.setReceiverType(rs.getString("receiver_type"));
            r.setCapacityServings(rs.getInt("capacity_servings"));
            r.setAddress(rs.getString("rec_addr"));
            r.setLocation(new GeoLocation(rs.getDouble("rec_lat"), rs.getDouble("rec_lng")));
            Timestamp lastMeal = rs.getTimestamp("last_meal_received_at");
            if (lastMeal != null) r.setLastMealReceivedAt(lastMeal.toLocalDateTime());
        } else if (base instanceof DeliveryPerson dp && rs.getString("vehicle_type") != null) {
            dp.setVehicleType(rs.getString("vehicle_type"));
            dp.setAvailable(rs.getBoolean("is_available"));
            dp.setCurrentLocation(new GeoLocation(rs.getDouble("current_lat"), rs.getDouble("current_lng")));
        }
        return base;
    }
}
