export default async function handler(req, res) {
  if (req.method !== 'POST') return res.status(405).json({ error: 'Method not allowed' });

  const { texts = [], lang = 'en' } = req.body || {};
  if (!Array.isArray(texts) || texts.length === 0 || lang === 'en') {
    return res.status(200).json({ translations: {} });
  }

  const unique = [...new Set(texts.filter(t => t && typeof t === 'string' && t.trim() && t !== '-'))];
  if (unique.length === 0) return res.status(200).json({ translations: {} });

  const langNames = { hi: 'Hindi', kn: 'Kannada', te: 'Telugu', ta: 'Tamil', mr: 'Marathi' };
  const targetLang = langNames[lang] || 'Hindi';

  // 1. Try Gemini batch JSON translation if GEMINI_API_KEY is set
  const geminiKey = process.env.GEMINI_API_KEY;
  if (geminiKey) {
    try {
      const prompt = `Translate each string in this JSON array into natural ${targetLang} script (transliterate proper names/brands into ${targetLang} script, translate food names naturally). Return ONLY a valid JSON object mapping each original string to its ${targetLang} translation.\n${JSON.stringify(unique)}`;
      const resp = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=${geminiKey}`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ contents: [{ role: 'user', parts: [{ text: prompt }] }] })
      });
      if (resp.ok) {
        const data = await resp.json();
        const raw = data?.candidates?.[0]?.content?.parts?.[0]?.text || '';
        const cleaned = raw.replace(/```json|```/g, '').trim();
        const parsed = JSON.parse(cleaned);
        if (parsed && typeof parsed === 'object') {
          return res.status(200).json({ translations: parsed });
        }
      }
    } catch (_) {}
  }

  // 2. Free Google Translate endpoint fallback (no API key needed)
  const translations = {};
  await Promise.all(unique.map(async (txt) => {
    try {
      const url = `https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=${encodeURIComponent(lang)}&dt=t&q=${encodeURIComponent(txt)}`;
      const r = await fetch(url);
      if (r.ok) {
        const j = await r.json();
        const out = Array.isArray(j?.[0]) ? j[0].map(p => p[0]).join('') : txt;
        translations[txt] = out || txt;
      }
    } catch (_) {
      translations[txt] = txt;
    }
  }));

  return res.status(200).json({ translations });
}
