import { neon } from '@neondatabase/serverless';

export default async function handler(req, res) {
  if (!process.env.DATABASE_URL) {
    return res.status(503).json({ error: 'DATABASE_URL not configured' });
  }
  const sql = neon(process.env.DATABASE_URL);

  try {
    if (req.method === 'GET') {
      const rows = await sql`SELECT * FROM web_users ORDER BY id ASC`;
      return res.status(200).json(rows);
    }
    if (req.method === 'PATCH') {
      const { id, status } = req.body;
      const [updated] = await sql`
        UPDATE web_users SET status = ${status} WHERE id = ${Number(id)} RETURNING *`;
      return res.status(200).json(updated);
    }
    return res.status(405).json({ error: 'Method not allowed' });
  } catch (err) {
    return res.status(500).json({ error: err.message });
  }
}
