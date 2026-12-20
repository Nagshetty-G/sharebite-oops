import { neon } from '@neondatabase/serverless';

let schemaReady = false;
async function ensureSchema(sql) {
  if (schemaReady) return;
  await sql`ALTER TABLE web_users ADD COLUMN IF NOT EXISTS last_meal_received_at TIMESTAMP NULL`;
  await sql`ALTER TABLE web_donations ADD COLUMN IF NOT EXISTS remaining_servings INT NULL`;
  await sql`ALTER TABLE web_donations ADD COLUMN IF NOT EXISTS prepared_at TIMESTAMP DEFAULT NOW()`;
  await sql`ALTER TABLE web_donations ADD COLUMN IF NOT EXISTS cancel_reason TEXT DEFAULT ''`;
  await sql`CREATE TABLE IF NOT EXISTS web_donation_claims (
    id SERIAL PRIMARY KEY,
    donation_id INT NOT NULL REFERENCES web_donations(id) ON DELETE CASCADE,
    receiver_name TEXT NOT NULL,
    receiver_phone TEXT NOT NULL DEFAULT '',
    servings_claimed INT NOT NULL,
    receiver_lat DOUBLE PRECISION NULL,
    receiver_lng DOUBLE PRECISION NULL,
    claimed_at TIMESTAMP NOT NULL DEFAULT NOW()
  )`;
  schemaReady = true;
}

export default async function handler(req, res) {
  if (!process.env.DATABASE_URL) {
    return res.status(503).json({ error: 'DATABASE_URL not configured' });
  }
  const sql = neon(process.env.DATABASE_URL);

  try {
    await ensureSchema(sql);
    if (req.method === 'GET') {
      const rows = await sql`
        SELECT d.*, COALESCE(d.remaining_servings, CASE WHEN d.status = 'Posted' THEN d.qty ELSE 0 END) AS remaining_servings
        FROM web_donations d
        ORDER BY d.id DESC`;
      const claims = await sql`
        SELECT donation_id, receiver_name, servings_claimed
        FROM web_donation_claims
        ORDER BY claimed_at ASC`;
      const claimsMap = {};
      for (const c of claims) {
        if (!claimsMap[c.donation_id]) claimsMap[c.donation_id] = [];
        claimsMap[c.donation_id].push({ receiver_name: c.receiver_name, servings_claimed: Number(c.servings_claimed) });
      }
      const enriched = rows.map(r => {
        const list = claimsMap[r.id] || [];
        const claimedSum = list.reduce((s, x) => s + x.servings_claimed, 0);
        const rem = Number(r.remaining_servings);
        return { ...r, claims: list, original_qty: r.status === 'Posted' ? rem + claimedSum : Number(r.qty) };
      });
      return res.status(200).json(enriched);
    }
    if (req.method === 'POST') {
      const { donorName, donorPhone, donorLat, donorLng, name, type, qty, win, addr, dist } = req.body;
      const numQty = Number(qty) || 25;
      const [created] = await sql`
        INSERT INTO web_donations (donor_name, donor_phone, donor_lat, donor_lng, name, food_type, qty, remaining_servings, prepared_at, pickup_window, addr, dist, status, receiver, receiver_phone, volunteer_name)
        VALUES (${donorName || 'Community Donor'}, ${donorPhone || ''}, ${Number(donorLat || 12.9756)}, ${Number(donorLng || 77.6066)}, ${name}, ${type}, ${numQty}, ${numQty}, NOW(), ${win}, ${addr}, ${Number(dist || 1.5)}, 'Posted', '-', '', '-')
        RETURNING *`;
      return res.status(201).json(created);
    }
    if (req.method === 'PATCH') {
      const { id, action, claimQty, status, cancelReason, receiver, receiverPhone, receiverLat, receiverLng, volunteerName, volunteerLat, volunteerLng, volunteerId } = req.body;
      if (action === 'claimBatch' || claimQty != null) {
        const rows = await sql`
          SELECT *, COALESCE(remaining_servings, CASE WHEN status = 'Posted' THEN qty ELSE 0 END) AS rem
          FROM web_donations WHERE id = ${Number(id)}`;
        if (!rows.length) return res.status(404).json({ error: 'Donation not found' });
        const cur = rows[0];
        const rem = Number(cur.rem);
        const take = claimQty > 0 ? Math.min(Number(claimQty), rem) : rem;
        if (rem <= 0 || take <= 0) return res.status(409).json({ error: 'No remaining servings left to claim.' });
        const newRem = rem - take;
        const recLabel = receiver || 'Shelter';
        let resultRow;
        if (newRem === 0) {
          const [updated] = await sql`
            UPDATE web_donations
            SET remaining_servings = 0,
                status = 'Claimed',
                receiver = ${recLabel},
                receiver_phone = COALESCE(${receiverPhone || null}, receiver_phone),
                receiver_lat = COALESCE(${receiverLat != null ? Number(receiverLat) : null}, receiver_lat),
                receiver_lng = COALESCE(${receiverLng != null ? Number(receiverLng) : null}, receiver_lng)
            WHERE id = ${Number(id)} RETURNING *`;
          resultRow = updated;
        } else {
          // Keep parent Posted with remaining servings, and create a Claimed batch child for delivery volunteers
          await sql`UPDATE web_donations SET qty = ${newRem}, remaining_servings = ${newRem} WHERE id = ${Number(id)}`;
          const [child] = await sql`
            INSERT INTO web_donations (donor_name, donor_phone, donor_lat, donor_lng, name, food_type, qty, remaining_servings, prepared_at, pickup_window, addr, dist, status, receiver, receiver_phone, receiver_lat, receiver_lng, volunteer_name)
            VALUES (${cur.donor_name}, ${cur.donor_phone || ''}, ${cur.donor_lat}, ${cur.donor_lng}, ${cur.name}, ${cur.food_type}, ${take}, 0, ${cur.prepared_at}, ${cur.pickup_window}, ${cur.addr}, ${cur.dist}, 'Claimed', ${recLabel}, ${receiverPhone || ''}, ${Number(receiverLat || cur.receiver_lat)}, ${Number(receiverLng || cur.receiver_lng)}, '-')
            RETURNING *`;
          resultRow = child;
        }
        await sql`
          INSERT INTO web_donation_claims (donation_id, receiver_name, receiver_phone, servings_claimed, receiver_lat, receiver_lng)
          VALUES (${Number(id)}, ${recLabel}, ${receiverPhone || ''}, ${take}, ${receiverLat != null ? Number(receiverLat) : null}, ${receiverLng != null ? Number(receiverLng) : null})`;
        await sql`UPDATE web_users SET last_meal_received_at = NOW() WHERE LOWER(name) = LOWER(${recLabel})`;
        return res.status(200).json(resultRow);
      }
      const [updated] = await sql`
        UPDATE web_donations
        SET status = COALESCE(${status}, status),
            cancel_reason = COALESCE(${cancelReason || null}, cancel_reason),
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
