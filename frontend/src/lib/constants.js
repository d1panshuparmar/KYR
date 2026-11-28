export const STATES = [
  'Andaman and Nicobar Islands', 'Andhra Pradesh', 'Arunachal Pradesh', 'Assam', 'Bihar', 'Chandigarh',
  'Chhattisgarh', 'Dadra and Nagar Haveli and Daman and Diu', 'Delhi', 'Goa', 'Gujarat', 'Haryana',
  'Himachal Pradesh', 'Jammu and Kashmir', 'Jharkhand', 'Karnataka', 'Kerala', 'Ladakh', 'Lakshadweep',
  'Madhya Pradesh', 'Maharashtra', 'Manipur', 'Meghalaya', 'Mizoram', 'Nagaland', 'Odisha', 'Puducherry',
  'Punjab', 'Rajasthan', 'Sikkim', 'Tamil Nadu', 'Telangana', 'Tripura', 'Uttar Pradesh', 'Uttarakhand',
  'West Bengal',
];

export const PLACE_TYPES = {
  court: { label: 'Courts', labelHi: 'न्यायालय', color: '#7c3aed' },
  police: { label: 'Police stations', labelHi: 'पुलिस थाना', color: '#2563eb' },
  legal_aid: { label: 'Legal aid (DLSA)', labelHi: 'विधिक सहायता', color: '#059669' },
  lawyer: { label: 'Lawyers', labelHi: 'वकील', color: '#d97706' },
  consumer_commission: { label: 'Consumer commissions', labelHi: 'उपभोक्ता आयोग', color: '#db2777' },
  labour_office: { label: 'Labour offices', labelHi: 'श्रम कार्यालय', color: '#0891b2' },
  government_office: { label: 'Government offices', labelHi: 'सरकारी कार्यालय', color: '#4b5563' },
  notary: { label: 'Notaries', labelHi: 'नोटरी', color: '#92400e' },
};

export const EXAMPLES = {
  en: [
    'My employer has not paid my salary for 3 months and fired me without notice.',
    'Police are refusing to register my FIR for a stolen bike.',
    'I lost ₹25,000 in a UPI fraud call pretending to be my bank.',
    'My landlord is not returning my security deposit.',
    'The cheque my friend gave me bounced.',
    'My husband and in-laws harass me for dowry.',
  ],
  hi: [
    'मेरे मालिक ने 3 महीने से वेतन नहीं दिया और बिना नोटिस के निकाल दिया।',
    'पुलिस मेरी चोरी हुई बाइक की FIR दर्ज नहीं कर रही है।',
    'UPI धोखाधड़ी कॉल में मेरे ₹25,000 कट गए।',
    'मकान मालिक मेरी सिक्योरिटी डिपॉज़िट वापस नहीं कर रहा।',
  ],
};

export const T = {
  en: {
    placeholder: 'Describe your legal problem in your own words…',
    send: 'Ask', listening: 'Listening…', speak: 'Listen', stop: 'Stop',
    understanding: 'What I understood', laws: 'Applicable laws & sections', steps: 'Step-by-step plan',
    documents: 'Documents & evidence to gather', info: 'Information still needed', warnings: 'Urgent / deadlines',
    helplines: 'Helplines', nearby: 'Find nearby', followups: 'You could ask next', annotation: 'Annotation',
    applies: 'How it applies to you', verified: 'From knowledge base', unverified: 'Not in knowledge base – verify',
    lawyer: 'This matter is serious enough that you should consult a lawyer or free legal aid (15100).',
    offline: 'Offline mode: answer assembled from the knowledge base (no AI).',
  },
  hi: {
    placeholder: 'अपनी कानूनी समस्या अपने शब्दों में लिखें या बोलें…',
    send: 'पूछें', listening: 'सुन रहा है…', speak: 'सुनें', stop: 'रोकें',
    understanding: 'मैंने क्या समझा', laws: 'लागू कानून और धाराएँ', steps: 'चरण-दर-चरण योजना',
    documents: 'ज़रूरी दस्तावेज़ और सबूत', info: 'और जानकारी चाहिए', warnings: 'ज़रूरी / समय-सीमा',
    helplines: 'हेल्पलाइन', nearby: 'नज़दीकी स्थान खोजें', followups: 'आप आगे पूछ सकते हैं', annotation: 'टिप्पणी',
    applies: 'आप पर कैसे लागू होता है', verified: 'ज्ञान-कोष से', unverified: 'ज्ञान-कोष में नहीं – जाँच करें',
    lawyer: 'यह मामला गंभीर है, वकील या मुफ़्त विधिक सहायता (15100) से सलाह लें।',
    offline: 'ऑफ़लाइन मोड: उत्तर ज्ञान-कोष से बनाया गया है (AI नहीं)।',
  },
};
