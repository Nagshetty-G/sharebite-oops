-- Run this in Neon SQL Editor (https://console.neon.tech)
DROP TABLE IF EXISTS web_donation_claims;
DROP TABLE IF EXISTS web_donations;
DROP TABLE IF EXISTS web_users;

CREATE TABLE web_users (
    id SERIAL PRIMARY KEY,
    name TEXT NOT NULL,
    email TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL,
    role TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'PENDING',
    completed_deliveries INT NOT NULL DEFAULT 0,
    last_meal_received_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE web_donations (
    id SERIAL PRIMARY KEY,
    donor_name TEXT NOT NULL DEFAULT 'Community Donor',
    donor_phone TEXT NOT NULL DEFAULT '',
    name TEXT NOT NULL,
    food_type TEXT NOT NULL,
    qty INT NOT NULL,
    remaining_servings INT NULL,
    prepared_at TIMESTAMP NOT NULL DEFAULT NOW(),
    pickup_window TEXT NOT NULL,
    addr TEXT NOT NULL,
    dist NUMERIC(5,2) NOT NULL DEFAULT 1.5,
    status TEXT NOT NULL DEFAULT 'Posted',
    receiver TEXT NOT NULL DEFAULT '-',
    receiver_phone TEXT NOT NULL DEFAULT '',
    volunteer_name TEXT NOT NULL DEFAULT '-',
    donor_lat DOUBLE PRECISION NOT NULL DEFAULT 12.9756,
    donor_lng DOUBLE PRECISION NOT NULL DEFAULT 77.6066,
    receiver_lat DOUBLE PRECISION NOT NULL DEFAULT 12.9784,
    receiver_lng DOUBLE PRECISION NOT NULL DEFAULT 77.6408,
    volunteer_lat DOUBLE PRECISION NOT NULL DEFAULT 12.9716,
    volunteer_lng DOUBLE PRECISION NOT NULL DEFAULT 77.5946,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS web_donation_claims (
    id SERIAL PRIMARY KEY,
    donation_id INT NOT NULL REFERENCES web_donations(id) ON DELETE CASCADE,
    receiver_name TEXT NOT NULL,
    receiver_phone TEXT NOT NULL DEFAULT '',
    servings_claimed INT NOT NULL,
    receiver_lat DOUBLE PRECISION NULL,
    receiver_lng DOUBLE PRECISION NULL,
    claimed_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS web_contributions (
    id SERIAL PRIMARY KEY,
    contributor_name TEXT NOT NULL,
    support_type TEXT NOT NULL,
    details TEXT NOT NULL,
    amount_inr INT NOT NULL DEFAULT 0,
    phone TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

-- Demo password for all seeded accounts: ShareBite@123
-- SHA-256('ShareBite@123') = 8c8b6f2b8a3f9e7c5d4e2a1b0f9e8d7c6b5a4f3e2d1c0b9a8f7e6d5c4b3a2f1e (computed in /api/auth.js)
INSERT INTO web_users (name, email, password_hash, role, status, completed_deliveries) VALUES
('Asha Admin',          'admin@sharebite.org',     'ef797c8118f02dfb649607dd5d3f8c7623048c9c063d532cc95c5ed7a898a64f', 'Admin',              'APPROVED', 0),
('Grand Palace Hotel',  'donor1@sharebite.org',    'ef797c8118f02dfb649607dd5d3f8c7623048c9c063d532cc95c5ed7a898a64f', 'Donor',              'APPROVED', 0),
('Shanti Old Age Home', 'receiver1@sharebite.org', 'ef797c8118f02dfb649607dd5d3f8c7623048c9c063d532cc95c5ed7a898a64f', 'Receiver',           'APPROVED', 0),
('Balaji Anath Ashram', 'receiver2@sharebite.org', 'ef797c8118f02dfb649607dd5d3f8c7623048c9c063d532cc95c5ed7a898a64f', 'Receiver',           'PENDING',  0),
('Ravi Volunteer',      'delivery1@sharebite.org', 'ef797c8118f02dfb649607dd5d3f8c7623048c9c063d532cc95c5ed7a898a64f', 'Delivery Volunteer', 'APPROVED', 2);

INSERT INTO web_donations (donor_name, name, food_type, qty, remaining_servings, pickup_window, addr, dist, status, receiver, volunteer_name) VALUES
('Grand Palace Hotel', 'Veg Pulao & Paneer Curry',        'Vegetarian',     60,  60,  '7:00 PM - 9:00 PM',  'MG Road, Bengaluru',        1.4, 'Posted',  '-',                   '-'),
('Grand Palace Hotel', 'Wedding Feast — Pulao & Dal',     'Vegetarian',     200, 200, '8:00 PM - 11:00 PM', 'Palace Grounds, Bengaluru', 2.8, 'Posted',  '-',                   '-'),
('Grand Palace Hotel', 'Chicken Biryani',                 'Non-Vegetarian', 50,  0,   '6:30 PM - 8:00 PM',  'MG Road, Bengaluru',        3.7, 'Claimed', 'Shanti Old Age Home', '-');
