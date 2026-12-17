-- Run this in Neon SQL Editor (https://console.neon.tech)
CREATE TABLE IF NOT EXISTS web_users (
    id SERIAL PRIMARY KEY,
    name TEXT NOT NULL,
    role TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'PENDING'
);

CREATE TABLE IF NOT EXISTS web_donations (
    id SERIAL PRIMARY KEY,
    name TEXT NOT NULL,
    food_type TEXT NOT NULL,
    qty INT NOT NULL,
    pickup_window TEXT NOT NULL,
    addr TEXT NOT NULL,
    dist NUMERIC(5,2) NOT NULL DEFAULT 1.5,
    status TEXT NOT NULL DEFAULT 'Posted',
    receiver TEXT NOT NULL DEFAULT '-'
);

INSERT INTO web_users (name, role, status) VALUES
('Grand Palace Hotel', 'Donor', 'APPROVED'),
('Shanti Old Age Home', 'Receiver', 'APPROVED'),
('Balaji Anath Ashram', 'Receiver', 'PENDING'),
('Ravi Volunteer', 'Delivery Partner', 'APPROVED')
ON CONFLICT DO NOTHING;

INSERT INTO web_donations (name, food_type, qty, pickup_window, addr, dist, status, receiver) VALUES
('Veg Pulao & Paneer Curry', 'Vegetarian', 60, '7:00 PM - 9:00 PM', 'MG Road, Bengaluru', 1.4, 'Posted', '-'),
('Chicken Biryani', 'Non-Vegetarian', 50, '6:30 PM - 8:00 PM', 'MG Road, Bengaluru', 3.7, 'Claimed', 'Shanti Old Age Home')
ON CONFLICT DO NOTHING;
