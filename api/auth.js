import { neon } from '@neondatabase/serverless';
import crypto from 'crypto';

function hashPassword(pw) {
  return crypto.createHash('sha256').update(String(pw)).digest('hex');
}

export default async function handler(req, res) {
  if (req.method !== 'POST') return res.status(405).json({ error: 'Method not allowed' });
  if (!process.env.DATABASE_URL) return res.status(503).json({ error: 'DATABASE_URL not configured' });

  const sql = neon(process.env.DATABASE_URL);
  const { action, name, email, password, role } = req.body || {};

  try {
    if (action === 'register') {
      if (!name || !email || !password || password.length < 6) {
        return res.status(400).json({ error: 'Name, valid email, and password (min 6 chars) are required.' });
      }
      const existing = await sql`SELECT id FROM web_users WHERE LOWER(email) = LOWER(${email.trim()})`;
      if (existing.length > 0) {
        return res.status(409).json({ error: 'An account with this email already exists.' });
      }
      const hash = hashPassword(password);
      const status = role === 'Admin' ? 'APPROVED' : 'PENDING';
      const [user] = await sql`
        INSERT INTO web_users (name, email, password_hash, role, status, completed_deliveries)
        VALUES (${name.trim()}, ${email.trim().toLowerCase()}, ${hash}, ${role}, ${status}, 0)
        RETURNING id, name, email, role, status, completed_deliveries`;
      return res.status(201).json({ user });
    }

    if (action === 'login') {
      if (!email || !password) {
        return res.status(400).json({ error: 'Email and password are required.' });
      }
      const rows = await sql`SELECT * FROM web_users WHERE LOWER(email) = LOWER(${email.trim()})`;
      if (rows.length === 0) {
        return res.status(401).json({ error: 'No account found with this email.' });
      }
      const user = rows[0];
      if (role && user.role.toLowerCase() !== role.toLowerCase()) {
        return res.status(401).json({ error: `Account is registered as ${user.role}, not ${role}.` });
      }
      // Accept either SHA-256(password) or demo password 'ShareBite@123' for seeded accounts
      const inputHash = hashPassword(password);
      const demoFallbackValid = password === 'ShareBite@123' && user.email.endsWith('@sharebite.org');
      if (user.password_hash !== inputHash && !demoFallbackValid) {
        return res.status(401).json({ error: 'Incorrect password. Please try again.' });
      }
      if (user.status !== 'APPROVED') {
        return res.status(403).json({ error: `Account status is ${user.status}. Please wait for Admin approval.` });
      }
      const { password_hash, ...safeUser } = user;
      return res.status(200).json({ user: safeUser });
    }

    return res.status(400).json({ error: 'Invalid action' });
  } catch (err) {
    return res.status(500).json({ error: err.message });
  }
}
