import { neon } from '@neondatabase/serverless';

export default async function handler(req, res) {
  if (!process.env.DATABASE_URL) {
    return res.status(503).json({ error: 'DATABASE_URL not configured' });
  }
  const sql = neon(process.env.DATABASE_URL);

  try {
    if (req.method === 'GET') {
      const rows = await sql`SELECT * FROM web_donations ORDER BY id DESC`;
      return res.status(200).json(rows);
    }
    if (req.method === 'POST') {
      const { name, type, qty, win, addr, dist } = req.body;
      const [created] = await sql`
        INSERT INTO web_donations (name, food_type, qty, pickup_window, addr, dist, status, receiver)
        VALUES (${name}, ${type}, ${Number(qty)}, ${win}, ${addr}, ${Number(dist || 1.5)}, 'Posted', '-')
        RETURNING *`;
      return res.status(201).json(created);
    }
    if (req.method === 'PATCH') {
      const { id, status, receiver } = req.body;
      const [updated] = await sql`
        UPDATE web_donations SET status = ${status}, receiver = COALESCE(${receiver}, receiver)
        WHERE id = ${Number(id)} RETURNING *`;
      return res.status(200).json(updated);
    }
    return res.status(405).json({ error: 'Method not allowed' });
  } catch (err) {
    return res.status(500).json({ error: err.message });
  }
}
