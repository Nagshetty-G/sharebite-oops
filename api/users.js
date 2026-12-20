import { neon } from '@neondatabase/serverless';

export default async function handler(req, res) {
  if (!process.env.DATABASE_URL) {
    return res.status(503).json({ error: 'DATABASE_URL not configured' });
  }
  const sql = neon(process.env.DATABASE_URL);

  try {
    if (req.method === 'GET') {
      await sql`ALTER TABLE web_users ADD COLUMN IF NOT EXISTS last_meal_received_at TIMESTAMP NULL`;
      const rows = await sql`
        SELECT id, name, email, role, status, completed_deliveries, last_meal_received_at, created_at
        FROM web_users ORDER BY id ASC`;
      return res.status(200).json(rows);
    }
    if (req.method === 'PATCH') {
      const { id, status, incrementDeliveries } = req.body;
      if (incrementDeliveries) {
        const [updated] = await sql`
          UPDATE web_users SET completed_deliveries = completed_deliveries + 1
          WHERE id = ${Number(id)} RETURNING id, name, email, role, status, completed_deliveries`;
        return res.status(200).json(updated);
      }
      const [updated] = await sql`
        UPDATE web_users SET status = ${status}
        WHERE id = ${Number(id)} RETURNING id, name, email, role, status, completed_deliveries`;
      return res.status(200).json(updated);
    }
    return res.status(405).json({ error: 'Method not allowed' });
  } catch (err) {
    return res.status(500).json({ error: err.message });
  }
}
