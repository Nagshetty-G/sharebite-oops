import { neon } from '@neondatabase/serverless';

export default async function handler(req, res) {
  if (!process.env.DATABASE_URL) {
    return res.status(503).json({ error: 'DATABASE_URL not configured' });
  }
  const sql = neon(process.env.DATABASE_URL);

  try {
    if (req.method === 'GET') {
      await sql`ALTER TABLE web_users ADD COLUMN IF NOT EXISTS last_meal_received_at TIMESTAMP NULL`;
      await sql`ALTER TABLE web_users ADD COLUMN IF NOT EXISTS capacity_servings INT NOT NULL DEFAULT 80`;
      const rows = await sql`
        SELECT id, name, email, role, status, completed_deliveries, last_meal_received_at, capacity_servings, created_at
        FROM web_users ORDER BY id ASC`;
      return res.status(200).json(rows);
    }
    if (req.method === 'PATCH') {
      const { id, status, incrementDeliveries, lastMealHoursAgo, capacityServings } = req.body;
      if (lastMealHoursAgo != null || capacityServings != null) {
        const hrs = Math.max(0, Number(lastMealHoursAgo ?? 24));
        const cap = Math.max(10, Number(capacityServings ?? 80));
        const [updated] = await sql`
          UPDATE web_users
          SET last_meal_received_at = NOW() - (${hrs} * INTERVAL '1 hour'),
              capacity_servings = ${cap}
          WHERE id = ${Number(id)}
          RETURNING id, name, email, role, status, completed_deliveries, last_meal_received_at, capacity_servings`;
        return res.status(200).json(updated);
      }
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
