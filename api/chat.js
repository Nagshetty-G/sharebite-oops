export default async function handler(req, res) {
  if (req.method !== 'POST') return res.status(405).json({ error: 'Method not allowed' });

  const { message, lang = 'en', history = [] } = req.body || {};
  if (!message) return res.status(400).json({ error: 'Message is required' });

  const langNames = {
    en: 'English', hi: 'Hindi', kn: 'Kannada', te: 'Telugu', ta: 'Tamil', mr: 'Marathi'
  };
  const systemPrompt = `You are ShareBite AI, a warm, natural, conversational assistant (like Gemini) for ShareBite — a community surplus food rescue platform connecting donors, receivers (old age homes/orphanages), and delivery volunteers. Reply naturally to greetings or general questions, and help with donating, claiming, volunteering, or food safety. Always reply in ${langNames[lang] || 'English'}. Keep responses concise and friendly.`;

  // 1. Try Google Gemini API if GEMINI_API_KEY is configured in Vercel
  const geminiKey = process.env.GEMINI_API_KEY;
  if (geminiKey) {
    const contents = [
      ...history.slice(-6).map(h => ({ role: h.role === 'user' ? 'user' : 'model', parts: [{ text: h.text }] })),
      { role: 'user', parts: [{ text: message }] }
    ];
    for (const model of ['gemini-2.5-flash', 'gemini-2.0-flash', 'gemini-1.5-flash']) {
      try {
        const resp = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent?key=${geminiKey}`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            systemInstruction: { parts: [{ text: systemPrompt }] },
            contents
          })
        });
        if (resp.ok) {
          const data = await resp.json();
          const reply = data?.candidates?.[0]?.content?.parts?.[0]?.text;
          if (reply) return res.status(200).json({ reply, mode: model });
        }
      } catch (_) {}
    }
  }

  // 2. Try OpenAI API if OPENAI_API_KEY or SHAREBITE_AI_API_KEY is configured
  const openAiKey = process.env.OPENAI_API_KEY || process.env.SHAREBITE_AI_API_KEY;
  if (openAiKey) {
    try {
      const messages = [
        { role: 'system', content: systemPrompt },
        ...history.slice(-6).map(h => ({ role: h.role === 'user' ? 'user' : 'assistant', content: h.text })),
        { role: 'user', content: message }
      ];
      const resp = await fetch('https://api.openai.com/v1/chat/completions', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${openAiKey}` },
        body: JSON.stringify({ model: 'gpt-4o-mini', messages, max_tokens: 250 })
      });
      if (resp.ok) {
        const data = await resp.json();
        const reply = data?.choices?.[0]?.message?.content;
        if (reply) return res.status(200).json({ reply, mode: 'openai' });
      }
    } catch (_) {}
  }

  // 3. Smart conversational fallback when no LLM API key is set in Vercel
  const reply = smartConversationalFallback(message, lang);
  return res.status(200).json({ reply, mode: 'smart-fallback' });
}

function smartConversationalFallback(msg, lang) {
  const q = msg.toLowerCase().trim();
  const isGreeting = /^(hi|hey|hello|hii|yo|namaste|namaskara|vanakkam|hai)\b/.test(q) || q.includes('hi bro') || q.includes('how are you');
  const isSleep = q.includes('sleep') || q.includes('tired') || q.includes('good night') || q.includes('bye') || q.includes('सोना') || q.includes('ನಿದ್ದೆ') || q.includes('నిద్ర') || q.includes('தூங்க') || q.includes('झोप');
  const isThanks = q.includes('thank') || q.includes('thx') || q.includes('धन्यवाद') || q.includes('ಧನ್ಯವಾದ');

  const replies = {
    en: {
      greet: "Hey! 👋 I'm ShareBite AI. Doing great—ready to help you rescue food or answer any questions! What would you like to do today?",
      sleep: "Yes sir! You can close ShareBite and have a good sleep 😴🌙 See you tomorrow!",
      thanks: "You're very welcome! 💚 Every meal shared makes a difference.",
      who: "I'm ShareBite AI, your assistant for connecting surplus food from donors with old age homes, orphanages, and delivery volunteers.",
      donate: "To donate food: sign in as a Donor, enter the dish name, servings, and pickup address, tick the safety check, and tap Post Surplus Food!",
      claim: "To claim food: sign in as a Receiver, browse nearby drops sorted by distance, and click Claim Food.",
      volunteer: "As a Delivery Volunteer, you can view all claimed food drops in real time, opt in for delivery, and track the pickup & drop route on the live map!",
      safety: "For food safety: keep hot dishes above 60°C or chilled below 5°C in clean, covered containers, and set an accurate Best-Before window.",
      fallback: "Got it! I can help you with posting surplus food, claiming nearby meals, volunteering for deliveries, or food-safety tips. What do you need?"
    },
    hi: {
      greet: "नमस्ते! 👋 मैं ShareBite AI हूँ। बिल्कुल बढ़िया! बताइए, आज मैं भोजन दान करने, प्राप्त करने या डिलीवरी में आपकी कैसे मदद करूँ?",
      who: "मैं ShareBite AI हूँ—अतिरिक्त भोजन को जरूरतमंदों और स्वयंसेवकों से जोड़ने में आपकी मदद करने के लिए।",
      donate: "भोजन दान करने के लिए दाता के रूप में लॉगिन करें, भोजन का नाम, मात्रा और पता भरें, सुरक्षा पुष्टि चुनें और पोस्ट करें!",
      claim: "भोजन पाने के लिए प्राप्तकर्ता के रूप में लॉगिन करें और पास उपलब्ध भोजन पर 'Claim Food' दबाएँ।",
      volunteer: "डिलीवरी स्वयंसेवक के रूप में आप रीयल-टाइम में क्लेम किए गए भोजन देख सकते हैं और डिलीवरी के लिए चुन सकते हैं!",
      safety: "खाद्य सुरक्षा: गर्म भोजन को 60°C से ऊपर और ठंडे भोजन को 5°C से नीचे साफ ढके बर्तनों में रखें।",
      fallback: "समझ गया! मैं भोजन दान करने, पास का भोजन खोजने या डिलीवरी वॉलंटियर बनने में आपकी मदद कर सकता हूँ। पूछिए!"
    },
    kn: {
      greet: "ನಮಸ್ಕಾರ! 👋 ನಾನು ShareBite AI. ಚೆನ್ನಾಗಿದ್ದೇನೆ! ಆಹಾರ ದಾನ ಮಾಡಲು, ಪಡೆಯಲು ಅಥವಾ ಸ್ವಯಂಸೇವಕರಾಗಲು ಹೇಗೆ ಸಹಾಯ ಮಾಡಲಿ?",
      who: "ನಾನು ShareBite AI — ಹೆಚ್ಚುವರಿ ಆಹಾರವನ್ನು ಅಗತ್ಯವಿರುವವರಿಗೆ ತಲುಪಿಸಲು ನಿಮಗೆ ಸಹಾಯ ಮಾಡುತ್ತೇನೆ.",
      donate: "ಆಹಾರ ದಾನ ಮಾಡಲು ದಾನಿಯಾಗಿ ಲಾಗಿನ್ ಆಗಿ, ಆಹಾರದ ವಿವರಗಳನ್ನು ನಮೂದಿಸಿ ಮತ್ತು ಪೋಸ್ಟ್ ಮಾಡಿ.",
      claim: "ಆಹಾರ ಪಡೆಯಲು ಸ್ವೀಕರಿಸುವವರಾಗಿ ಲಾಗಿನ್ ಆಗಿ ಹತ್ತಿರದ ಆಹಾರವನ್ನು ಕ್ಲೈಮ್ ಮಾಡಿ.",
      volunteer: "ಡೆಲಿವರಿ ಸ್ವಯಂಸೇವಕರಾಗಿ ನೀವು ಕ್ಲೈಮ್ ಆದ ಆಹಾರಗಳನ್ನು ನೈಜ ಸಮಯದಲ್ಲಿ ನೋಡಿ ಡೆಲಿವರಿ ಆಯ್ಕೆ ಮಾಡಬಹುದು.",
      safety: "ಆಹಾರ ಸುರಕ್ಷತೆ: ಬಿಸಿ ಆಹಾರವನ್ನು 60°C ಮೇಲ್ಪಟ್ಟು ಮತ್ತು ತಂಪಾದ ಆಹಾರವನ್ನು 5°C ಕೆಳಗೆ ಸ್ವಚ್ಛ ಪಾತ್ರೆಗಳಲ್ಲಿ ಇಡಿ.",
      fallback: "ಅರ್ಥವಾಯಿತು! ಆಹಾರ ದಾನ, ಹತ್ತಿರದ ಆಹಾರ ಹುಡುಕಾಟ ಅಥವಾ ಡೆಲಿವರಿ ಬಗ್ಗೆ ಕೇಳಿ."
    },
    te: {
      greet: "నమస్కారం! 👋 నేను ShareBite AI. బాగున్నాను! ఆహార దానం, స్వీకరణ లేదా డెలివరీలో మీకు ఎలా సహాయపడగలను?",
      who: "నేను ShareBite AI — మిగులు ఆహారాన్ని అవసరమైన వారికి చేర్చడంలో సహాయం చేస్తాను.",
      donate: "ఆహారం దానం చేయడానికి దాతగా లాగిన్ అయి, వివరాలు నమోదు చేసి పోస్ట్ చేయండి.",
      claim: "ఆహారం పొందడానికి స్వీకర్తగా లాగిన్ అయి సమీపంలోని ఆహారాన్ని క్లెయిమ్ చేయండి.",
      volunteer: "డెలివరీ వాలంటీర్‌గా మీరు క్లెయిమ్ చేసిన ఆహారాలను రియల్-టైమ్‌లో చూసి డెలివరీకి ఎంచుకోవచ్చు.",
      safety: "ఆహార భద్రత: వేడి ఆహారాన్ని 60°C పైన లేదా చల్లని ఆహారాన్ని 5°C లోపు శుభ్రమైన పాత్రలలో ఉంచండి.",
      fallback: "అర్థమైంది! ఆహార దానం, సమీప ఆహారం లేదా డెలివరీ వాలంటీర్ గురించి అడగండి."
    },
    ta: {
      greet: "வணக்கம்! 👋 நான் ShareBite AI. நலமாக இருக்கிறேன்! உணவு தானம், பெறுதல் அல்லது டெலிவரி உதவியில் எப்படி உதவட்டும்?",
      who: "நான் ShareBite AI — மிஞ்சிய உணவை தேவையானவர்களுக்கு சேர்க்க உதவுகிறேன்.",
      donate: "உணவு தானம் செய்ய நன்கொடையாளராக உள்நுழைந்து உணவு விவரங்களைப் பதிவிடுங்கள்.",
      claim: "உணவு பெற பெறுநராக உள்நுழைந்து அருகிலுள்ள உணவைத் தேர்வு செய்யுங்கள்.",
      volunteer: "டெலிவரி தன்னார்வலராக நீங்கள் நேரலையில் கோரப்பட்ட உணவுகளைப் பார்த்து டெலிவரி செய்யலாம்.",
      safety: "உணவுப் பாதுகாப்பு: சூடான உணவை 60°C க்கு மேல் மற்றும் குளிர்ந்த உணவை 5°C க்கு கீழ் மூடிய பாத்திரங்களில் வைக்கவும்.",
      fallback: "புரிந்தது! உணவு தானம், அருகிலுள்ள உணவு அல்லது டெலிவரி பற்றி கேளுங்கள்."
    },
    mr: {
      greet: "नमस्कार! 👋 मी ShareBite AI आहे. मजेत आहे! अन्नदान, अन्न मिळवणे किंवा डिलिव्हरीबद्दल मी कशी मदत करू?",
      who: "मी ShareBite AI आहे — शिल्लक अन्न गरजूंपर्यंत पोहोचवण्यासाठी मदत करतो.",
      donate: "अन्नदान करण्यासाठी दाता म्हणून लॉगिन करा, तपशील भरा आणि पोस्ट करा.",
      claim: "अन्न मिळवण्यासाठी प्राप्तकर्ता म्हणून लॉगिन करून जवळचे अन्न क्लेम करा.",
      volunteer: "डिलिव्हरी स्वयंसेवक म्हणून तुम्ही रिअल-टाइममध्ये क्लेम केलेले अन्न पाहून डिलिव्हरी स्वीकारू शकता.",
      safety: "अन्न सुरक्षा: गरम अन्न 60°C पेक्षा जास्त आणि थंड अन्न 5°C पेक्षा कमी तापमानात स्वच्छ डब्यात ठेवा.",
      fallback: "समजले! अन्नदान, जवळचे अन्न किंवा डिलिव्हरी स्वयंसेवक बद्दल काहीही विचारा."
    }
  };

  const t = replies[lang] || replies.en;
  if (isSleep) return t.sleep || replies.en.sleep;
  if (isThanks) return t.thanks || replies.en.thanks;
  if (isGreeting) return t.greet;
  if (q.includes('who are you') || q.includes('your name')) return t.who;
  if (q.includes('donate') || q.includes('post') || q.includes('दान')) return t.donate;
  if (q.includes('claim') || q.includes('near') || q.includes('find') || q.includes('receive')) return t.claim;
  if (q.includes('deliver') || q.includes('volunteer') || q.includes('rider')) return t.volunteer;
  if (q.includes('safe') || q.includes('hygiene') || q.includes('fresh')) return t.safety;
  return t.fallback;
}
