import { neon } from '@neondatabase/serverless';

export default async function handler(req, res) {
  if (!process.env.DATABASE_URL) {
    return res.status(503).json({ error: 'DATABASE_URL not configured' });
  }
  const sql = neon(process.env.DATABASE_URL);

  try {
    if (req.method === 'GET') {
      const rows = await sql`SELECT * FROM web_contributions ORDER BY id DESC LIMIT 50`;
      return res.status(200).json(rows);
    }
    if (req.method === 'POST') {
      const { contributorName, supportType, details, amountInr, phone } = req.body || {};
      if (!contributorName || !supportType || !details) {
        return res.status(400).json({ error: 'Name, support type, and details are required.' });
      }
      const [created] = await sql`
        INSERT INTO web_contributions (contributor_name, support_type, details, amount_inr, phone)
        VALUES (${contributorName.trim()}, ${supportType}, ${details.trim()}, ${Number(amountInr || 0)}, ${phone || ''})
        RETURNING *`;
      return res.status(201).json(created);
    }
    return res.status(405).json({ error: 'Method not allowed' });
  } catch (err) {
    return res.status(500).json({ error: err.message });
  }
}
