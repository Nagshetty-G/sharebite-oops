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
      const { donorName, donorPhone, donorLat, donorLng, name, type, qty, win, addr, dist } = req.body;
      const [created] = await sql`
        INSERT INTO web_donations (donor_name, donor_phone, donor_lat, donor_lng, name, food_type, qty, pickup_window, addr, dist, status, receiver, receiver_phone, volunteer_name)
        VALUES (${donorName || 'Community Donor'}, ${donorPhone || ''}, ${Number(donorLat || 12.9756)}, ${Number(donorLng || 77.6066)}, ${name}, ${type}, ${Number(qty)}, ${win}, ${addr}, ${Number(dist || 1.5)}, 'Posted', '-', '', '-')
        RETURNING *`;
      return res.status(201).json(created);
    }
    if (req.method === 'PATCH') {
      const { id, status, receiver, receiverPhone, receiverLat, receiverLng, volunteerName, volunteerLat, volunteerLng, volunteerId } = req.body;
      const [updated] = await sql`
        UPDATE web_donations
        SET status = COALESCE(${status}, status),
            receiver = COALESCE(${receiver}, receiver),
            receiver_phone = COALESCE(${receiverPhone}, receiver_phone),
            receiver_lat = COALESCE(${receiverLat != null ? Number(receiverLat) : null}, receiver_lat),
            receiver_lng = COALESCE(${receiverLng != null ? Number(receiverLng) : null}, receiver_lng),
            volunteer_name = COALESCE(${volunteerName}, volunteer_name),
            volunteer_lat = COALESCE(${volunteerLat != null ? Number(volunteerLat) : null}, volunteer_lat),
            volunteer_lng = COALESCE(${volunteerLng != null ? Number(volunteerLng) : null}, volunteer_lng)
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
