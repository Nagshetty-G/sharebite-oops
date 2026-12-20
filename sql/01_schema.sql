-- ============================================================================
-- ShareBite Database Schema (MySQL 8.0+)
-- Database: sharebite_db
-- ============================================================================

CREATE DATABASE IF NOT EXISTS sharebite_db
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE sharebite_db;

-- Drop tables in reverse dependency order for clean re-runs
DROP TABLE IF EXISTS feedback;
DROP TABLE IF EXISTS notifications;
DROP TABLE IF EXISTS delivery_tasks;
DROP TABLE IF EXISTS donation_claims;
DROP TABLE IF EXISTS food_donations;
DROP TABLE IF EXISTS delivery_profiles;
DROP TABLE IF EXISTS receiver_profiles;
DROP TABLE IF EXISTS donor_profiles;
DROP TABLE IF EXISTS users;

-- 1. Core Users Table
CREATE TABLE users (
    id            INT AUTO_INCREMENT PRIMARY KEY,
    name          VARCHAR(100) NOT NULL,
    email         VARCHAR(150) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    phone         VARCHAR(20)  NOT NULL,
    role          ENUM('DONOR', 'RECEIVER', 'DELIVERY_PERSON', 'ADMIN') NOT NULL,
    status        ENUM('PENDING', 'APPROVED', 'REJECTED') NOT NULL DEFAULT 'PENDING',
    created_at    TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

-- 2. Donor Profiles
CREATE TABLE donor_profiles (
    user_id           INT PRIMARY KEY,
    organization_name VARCHAR(150) NOT NULL,
    donor_type        VARCHAR(80)  NOT NULL,
    address           VARCHAR(255) NOT NULL,
    latitude          DECIMAL(9,6) NOT NULL,
    longitude         DECIMAL(9,6) NOT NULL,
    CONSTRAINT fk_donor_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- 3. Receiver Profiles
CREATE TABLE receiver_profiles (
    user_id           INT PRIMARY KEY,
    organization_name VARCHAR(150) NOT NULL,
    receiver_type     VARCHAR(80)  NOT NULL,
    capacity_servings INT          NOT NULL CHECK (capacity_servings > 0),
    address               VARCHAR(255) NOT NULL,
    latitude              DECIMAL(9,6) NOT NULL,
    longitude             DECIMAL(9,6) NOT NULL,
    last_meal_received_at TIMESTAMP    NULL,
    CONSTRAINT fk_receiver_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- 4. Delivery Person Profiles
CREATE TABLE delivery_profiles (
    user_id      INT PRIMARY KEY,
    vehicle_type VARCHAR(50)  NOT NULL,
    is_available BOOLEAN      NOT NULL DEFAULT TRUE,
    current_lat  DECIMAL(9,6) NOT NULL,
    current_lng  DECIMAL(9,6) NOT NULL,
    CONSTRAINT fk_delivery_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- 5. Food Donations
CREATE TABLE food_donations (
    id                     INT AUTO_INCREMENT PRIMARY KEY,
    donor_id               INT          NOT NULL,
    claimed_by_receiver_id INT          NULL,
    food_name              VARCHAR(150) NOT NULL,
    food_type              ENUM('VEG', 'NON_VEG', 'VEGAN') NOT NULL,
    quantity_servings      INT          NOT NULL CHECK (quantity_servings > 0 AND quantity_servings <= 5000),
    remaining_servings     INT          NOT NULL DEFAULT 0,
    prepared_time          DATETIME     NOT NULL,
    best_before_time       DATETIME     NOT NULL,
    pickup_window          VARCHAR(100) NOT NULL,
    pickup_address         VARCHAR(255) NOT NULL,
    latitude               DECIMAL(9,6) NOT NULL,
    longitude              DECIMAL(9,6) NOT NULL,
    notes                  TEXT         NULL,
    safety_checked         BOOLEAN      NOT NULL DEFAULT TRUE,
    status                 ENUM('POSTED', 'CLAIMED', 'ASSIGNED', 'PICKED_UP', 'DELIVERED', 'EXPIRED', 'CANCELLED')
                           NOT NULL DEFAULT 'POSTED',
    created_at             TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_donation_donor    FOREIGN KEY (donor_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_donation_receiver FOREIGN KEY (claimed_by_receiver_id) REFERENCES users(id) ON DELETE SET NULL,
    INDEX idx_donation_status (status),
    INDEX idx_donation_expiry (best_before_time)
) ENGINE=InnoDB;

-- 5b. Split-Batch Claims (Allows multiple shelters to split one large donation)
CREATE TABLE donation_claims (
    id               INT AUTO_INCREMENT PRIMARY KEY,
    donation_id      INT NOT NULL,
    receiver_id      INT NOT NULL,
    claimed_servings INT NOT NULL CHECK (claimed_servings > 0),
    status           ENUM('CLAIMED', 'ASSIGNED', 'PICKED_UP', 'DELIVERED') NOT NULL DEFAULT 'CLAIMED',
    claimed_at       TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_claim_donation FOREIGN KEY (donation_id) REFERENCES food_donations(id) ON DELETE CASCADE,
    CONSTRAINT fk_claim_receiver FOREIGN KEY (receiver_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- 6. Delivery Tasks
CREATE TABLE delivery_tasks (
    id                 INT AUTO_INCREMENT PRIMARY KEY,
    donation_id        INT NOT NULL UNIQUE,
    delivery_person_id INT NULL,
    status             ENUM('OPEN', 'ASSIGNED', 'PICKED_UP', 'DELIVERED') NOT NULL DEFAULT 'OPEN',
    assigned_at        TIMESTAMP NULL,
    picked_up_at       TIMESTAMP NULL,
    delivered_at       TIMESTAMP NULL,
    CONSTRAINT fk_task_donation FOREIGN KEY (donation_id) REFERENCES food_donations(id) ON DELETE CASCADE,
    CONSTRAINT fk_task_delivery FOREIGN KEY (delivery_person_id) REFERENCES users(id) ON DELETE SET NULL
) ENGINE=InnoDB;

-- 7. Notifications
CREATE TABLE notifications (
    id         INT AUTO_INCREMENT PRIMARY KEY,
    user_id    INT          NOT NULL,
    title      VARCHAR(150) NOT NULL,
    message    TEXT         NOT NULL,
    is_read    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_notif_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_notif_user (user_id, is_read)
) ENGINE=InnoDB;

-- 8. Feedback & Ratings
CREATE TABLE feedback (
    id           INT AUTO_INCREMENT PRIMARY KEY,
    donation_id  INT          NOT NULL,
    from_user_id INT          NOT NULL,
    rating       TINYINT      NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment      VARCHAR(500) NULL,
    created_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_feedback_donation FOREIGN KEY (donation_id) REFERENCES food_donations(id) ON DELETE CASCADE,
    CONSTRAINT fk_feedback_user     FOREIGN KEY (from_user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;
