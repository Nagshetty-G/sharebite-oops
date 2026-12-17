export default async function handler(req, res) {
  if (req.method !== 'POST') return res.status(405).json({ error: 'Method not allowed' });

  const { to, message } = req.body || {};
  if (!to || !message) return res.status(400).json({ error: 'Phone number (to) and message are required.' });

  const digits = String(to).replace(/[^0-9]/g, '').slice(-10);
  const ntfyTopic = `sharebite-${digits}`;
  let ntfySent = false;

  // 1. Free real-time phone push via ntfy.sh (zero API key, works for all users simultaneously)
  try {
    const ntfyResp = await fetch(`https://ntfy.sh/${ntfyTopic}`, {
      method: 'POST',
      headers: { Title: 'ShareBite Alert', Priority: 'high', Tags: 'green_heart,incoming_envelope' },
      body: message
    });
    ntfySent = ntfyResp.ok;
  } catch (_) {}

  // 2. Optional Twilio SMS if credentials are configured in Vercel
  const sid = process.env.TWILIO_ACCOUNT_SID;
  const token = process.env.TWILIO_AUTH_TOKEN;
  const from = process.env.TWILIO_PHONE_NUMBER;
  let twilioSent = false;

  if (sid && token && from) {
    try {
      const auth = Buffer.from(`${sid}:${token}`).toString('base64');
      const body = new URLSearchParams({ To: to, From: from, Body: message });
      const resp = await fetch(`https://api.twilio.com/2010-04-01/Accounts/${sid}/Messages.json`, {
        method: 'POST',
        headers: { Authorization: `Basic ${auth}`, 'Content-Type': 'application/x-www-form-urlencoded' },
        body
      });
      twilioSent = resp.ok;
    } catch (_) {}
  }

  return res.status(200).json({
    sent: ntfySent || twilioSent,
    ntfyTopic,
    ntfyUrl: `https://ntfy.sh/${ntfyTopic}`,
    twilioSent
  });
}
