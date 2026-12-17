export default async function handler(req, res) {
  if (req.method !== 'POST') return res.status(405).json({ error: 'Method not allowed' });

  const { to, message } = req.body || {};
  if (!to || !message) return res.status(400).json({ error: 'Phone number (to) and message are required.' });

  const sid = process.env.TWILIO_ACCOUNT_SID;
  const token = process.env.TWILIO_AUTH_TOKEN;
  const from = process.env.TWILIO_PHONE_NUMBER;

  if (!sid || !token || !from) {
    return res.status(200).json({
      sent: false,
      simulated: true,
      to,
      message,
      note: 'Set TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN, and TWILIO_PHONE_NUMBER in Vercel to send real cellular SMS.'
    });
  }

  try {
    const auth = Buffer.from(`${sid}:${token}`).toString('base64');
    const body = new URLSearchParams({ To: to, From: from, Body: message });
    const resp = await fetch(`https://api.twilio.com/2010-04-01/Accounts/${sid}/Messages.json`, {
      method: 'POST',
      headers: {
        Authorization: `Basic ${auth}`,
        'Content-Type': 'application/x-www-form-urlencoded'
      },
      body
    });
    const data = await resp.json();
    if (!resp.ok) return res.status(resp.status).json({ sent: false, error: data.message || 'Twilio error' });
    return res.status(200).json({ sent: true, sid: data.sid, to });
  } catch (err) {
    return res.status(500).json({ sent: false, error: err.message });
  }
}
