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
      const { donorName, name, type, qty, win, addr, dist } = req.body;
      const [created] = await sql`
        INSERT INTO web_donations (donor_name, name, food_type, qty, pickup_window, addr, dist, status, receiver, volunteer_name)
        VALUES (${donorName || 'Community Donor'}, ${name}, ${type}, ${Number(qty)}, ${win}, ${addr}, ${Number(dist || 1.5)}, 'Posted', '-', '-')
        RETURNING *`;
      return res.status(201).json(created);
    }
    if (req.method === 'PATCH') {
      const { id, status, receiver, volunteerName, volunteerId } = req.body;
      const [updated] = await sql`
        UPDATE web_donations
        SET status = COALESCE(${status}, status),
            receiver = COALESCE(${receiver}, receiver),
            volunteer_name = COALESCE(${volunteerName}, volunteer_name)
        WHERE id = ${Number(id)} RETURNING *`;
      if (status === 'Delivered' && volunteerId) {
        await sql`UPDATE web_users SET completed_deliveries = completed_deliveries + 1 WHERE id = ${Number(volunteerId)}`;
      }
      return res.status(200).json(updated);
    }
    return res.status(405).json({ error: 'Method not allowed' });
  } catch (err) {
    return res.status(500).json({ error: err.message });
  }
}
