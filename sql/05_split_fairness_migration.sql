-- Migration for existing sharebite_db instances to support Split-Batch Claiming & Fairness Matching
USE sharebite_db;

ALTER TABLE receiver_profiles
    ADD COLUMN IF NOT EXISTS last_meal_received_at TIMESTAMP NULL;

ALTER TABLE food_donations
    ADD COLUMN IF NOT EXISTS remaining_servings INT NOT NULL DEFAULT 0;

UPDATE food_donations
SET remaining_servings = quantity_servings
WHERE remaining_servings = 0 AND status = 'POSTED';

CREATE TABLE IF NOT EXISTS donation_claims (
    id               INT AUTO_INCREMENT PRIMARY KEY,
    donation_id      INT NOT NULL,
    receiver_id      INT NOT NULL,
    claimed_servings INT NOT NULL CHECK (claimed_servings > 0),
    status           ENUM('CLAIMED', 'ASSIGNED', 'PICKED_UP', 'DELIVERED') NOT NULL DEFAULT 'CLAIMED',
    claimed_at       TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_claim_donation FOREIGN KEY (donation_id) REFERENCES food_donations(id) ON DELETE CASCADE,
    CONSTRAINT fk_claim_receiver FOREIGN KEY (receiver_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;
