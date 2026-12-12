package com.example.domain

enum class AppLanguage(
    val code: String,
    val englishName: String,
    val nativeName: String,
    val isRtl: Boolean = false
) {
    ENGLISH("en", "English", "English"),
    HINDI("hi", "Hindi", "हिन्दी"),
    MARATHI("mr", "Marathi", "मराठी"),
    GUJARATI("gu", "Gujarati", "ગુજરાતી"),
    TELUGU("te", "Telugu", "తెలుగు"),
    TAMIL("ta", "Tamil", "தமிழ்"),
    KANNADA("kn", "Kannada", "ಕನ್ನಡ"),
    MALAYALAM("ml", "Malayalam", "മലയാളം"),
    BENGALI("bn", "Bengali", "বাংলা"),
    PUNJABI("pa", "Punjabi", "ਪੰਜਾਬੀ"),
    ODIA("or", "Odia", "ଓଡ଼ିଆ"),
    URDU("ur", "Urdu", "اردو", isRtl = true);

    companion object {
        fun fromCode(code: String): AppLanguage =
            entries.firstOrNull { it.code == code } ?: ENGLISH
    }
}

data class AppStrings(
    val navHome: String,
    val navRules: String,
    val navHistory: String,
    val navRefer: String,
    val navSettings: String,
    val onboardingChooseLanguage: String,
    val onboardingChangeLater: String,
    val continueLabel: String,
    val backLabel: String,
    val welcomeByline: String,
    val welcomeDescription: String,
    val sevenRidesFree: String,
    val getStarted: String,
    val disclosureTitle: String,
    val disclosureCheckbox: String,
    val agreeAndContinue: String,
    val permissionsTitle: String,
    val permissionsSubtitle: String,
    val finishLabel: String,
    val authWelcomeBack: String,
    val authContinueWithAzvi: String,
    val signIn: String,
    val createAccount: String,
    val rideFiltersTitle: String,
    val rideFiltersSubtitle: String,
    val monitoringOn: String,
    val monitoringOff: String,
    val runningChip: String,
    val pausedChip: String,
    val viewPlans: String,
    val noActivePlanTitle: String,
    val locationFilterTitle: String,
    val rechargeTitle: String,
    val referEarnTitle: String,
    val historyTitle: String,
    val settingsTitle: String,
    val confirmRidePromptTitle: String,
    val confirmRideButton: String,
    val skipRideButton: String
)

object LocalizedStrings {
    fun get(language: AppLanguage): AppStrings = when (language) {
        AppLanguage.ENGLISH -> english()
        AppLanguage.HINDI -> AppStrings(
            navHome = "होम",
            navRules = "नियम",
            navHistory = "इतिहास",
            navRefer = "रेफ़र",
            navSettings = "सेटिंग्स",
            onboardingChooseLanguage = "अपनी भाषा चुनें",
            onboardingChangeLater = "आप बाद में सेटिंग्स से भाषा बदल सकते हैं।",
            continueLabel = "आगे बढ़ें",
            backLabel = "वापस",
            welcomeByline = "कन्फर्मेशन-आधारित स्मार्ट राइड असिस्टेंट",
            welcomeDescription = "Azvi आने वाले राइड ऑफ़र को आपके तय नियमों से जांचता है और सड़क पर ध्यान बनाए रखते हुए अलर्ट दिखाता है।",
            sevenRidesFree = "7 राइड्स मुफ्त",
            getStarted = "शुरू करें",
            disclosureTitle = "एक्सेसिबिलिटी और गोपनीयता जानकारी",
            disclosureCheckbox = "मैंने पढ़ लिया है और समझ लिया है",
            agreeAndContinue = "सहमत हों और आगे बढ़ें",
            permissionsTitle = "अनुमतियाँ सेटअप",
            permissionsSubtitle = "हर अनुमति को सिस्टम सेटिंग्स में स्वयं चालू करें।",
            finishLabel = "समाप्त करें",
            authWelcomeBack = "वापसी पर स्वागत है",
            authContinueWithAzvi = "Azvi के साथ जारी रखें",
            signIn = "साइन इन करें",
            createAccount = "खाता बनाएं",
            rideFiltersTitle = "राइड फ़िल्टर",
            rideFiltersSubtitle = "आपके नियम। स्मार्ट राइड्स।",
            monitoringOn = "मॉनिटरिंग चालू",
            monitoringOff = "मॉनिटरिंग बंद",
            runningChip = "चालू",
            pausedChip = "रुका हुआ",
            viewPlans = "प्लान देखें",
            noActivePlanTitle = "कोई सक्रिय प्लान नहीं",
            locationFilterTitle = "लोकेशन फ़िल्टर",
            rechargeTitle = "रीचार्ज और प्लान",
            referEarnTitle = "रेफ़र करें और कमाएं",
            historyTitle = "राइड इतिहास",
            settingsTitle = "सेटिंग्स",
            confirmRidePromptTitle = "राइड कन्फर्म करें",
            confirmRideButton = "1-टैप कन्फर्म",
            skipRideButton = "छोड़ें"
        )
        AppLanguage.MARATHI -> AppStrings(
            navHome = "होम",
            navRules = "नियम",
            navHistory = "इतिहास",
            navRefer = "रेफर",
            navSettings = "सेटिंग्ज",
            onboardingChooseLanguage = "तुमची भाषा निवडा",
            onboardingChangeLater = "तुम्ही नंतर सेटिंग्जमधून भाषा बदलू शकता.",
            continueLabel = "पुढे जा",
            backLabel = "मागे",
            welcomeByline = "कन्फर्मेशन-आधारित ड्रायव्हर असिस्टंट",
            welcomeDescription = "Azvi येणाऱ्या राइड ऑफर्सची तुमच्या नियमांशी तुलना करते आणि रस्त्यावर लक्ष केंद्रित ठेवण्यासाठी अलर्ट दाखवते.",
            sevenRidesFree = "7 राइड्स मोफत",
            getStarted = "सुरू करा",
            disclosureTitle = "अ‍ॅक्सेसिबिलिटी आणि गोपनीयता माहिती",
            disclosureCheckbox = "मी वाचले आहे आणि मला समजले आहे",
            agreeAndContinue = "मान्य करा आणि पुढे जा",
            permissionsTitle = "परवानग्या सेटअप",
            permissionsSubtitle = "प्रत्येक परवानगी सिस्टम सेटिंग्जमध्ये स्वतः द्या.",
            finishLabel = "पूर्ण करा",
            authWelcomeBack = "पुन्हा स्वागत आहे",
            authContinueWithAzvi = "Azvi सोबत सुरू ठेवा",
            signIn = "साइन इन करा",
            createAccount = "खाते तयार करा",
            rideFiltersTitle = "राइड फिल्टर्स",
            rideFiltersSubtitle = "तुमचे नियम. स्मार्ट राइड्स.",
            monitoringOn = "मॉनिटरिंग चालू",
            monitoringOff = "मॉनिटरिंग बंद",
            runningChip = "सुरू",
            pausedChip = "थांबलेले",
            viewPlans = "प्लॅन्स पहा",
            noActivePlanTitle = "सक्रिय प्लॅन नाही",
            locationFilterTitle = "लोकेशन फिल्टर",
            rechargeTitle = "रिचार्ज आणि प्लॅन्स",
            referEarnTitle = "रेफर करा आणि मिळवा",
            historyTitle = "राइड इतिहास",
            settingsTitle = "सेटिंग्ज",
            confirmRidePromptTitle = "राइड कन्फर्म करा",
            confirmRideButton = "1-टॅप कन्फर्म",
            skipRideButton = "वगळा"
        )
        AppLanguage.GUJARATI -> english().copy(
            navHome = "હોમ", navRules = "નિયમો", navHistory = "ઇતિહાસ", navRefer = "રેફર", navSettings = "સેટિંગ્સ",
            onboardingChooseLanguage = "તમારી ભાષા પસંદ કરો", continueLabel = "આગળ વધો", backLabel = "પાછળ",
            sevenRidesFree = "7 રાઇડ્સ મફત", getStarted = "શરૂ કરો",
            disclosureCheckbox = "મેં વાંચ્યું છે અને સમજ્યું છે", agreeAndContinue = "સંમત થાઓ અને આગળ વધો",
            finishLabel = "પૂર્ણ કરો", signIn = "સાઇન ઇન", createAccount = "એકાઉન્ટ બનાવો",
            rideFiltersTitle = "રાઇડ ફિલ્ટર્સ", monitoringOn = "મોનિટરિંગ ચાલુ", monitoringOff = "મોનિટરિંગ બંધ",
            viewPlans = "પ્લાન જુઓ", locationFilterTitle = "લોકેશન ફિલ્ટર", rechargeTitle = "રિચાર્જ અને પ્લાન",
            referEarnTitle = "રેફર અને અર્ન", historyTitle = "ઇતિહાસ", settingsTitle = "સેટિંગ્સ",
            confirmRideButton = "1-ટેપ કન્ફર્મ", skipRideButton = "છોડો"
        )
        AppLanguage.TELUGU -> english().copy(
            navHome = "హోమ్", navRules = "నియమాలు", navHistory = "చరిత్ర", navRefer = "రిఫర్", navSettings = "సెట్టింగ్స్",
            onboardingChooseLanguage = "మీ భాషను ఎంచుకోండి", continueLabel = "కొనసాగించు", backLabel = "వెనుకకు",
            sevenRidesFree = "7 రైడ్స్ ఉచితం", getStarted = "ప్రారంభించండి",
            disclosureCheckbox = "నేను చదివి అర్థం చేసుకున్నాను", agreeAndContinue = "అంగీకరించి కొనసాగించు",
            finishLabel = "పూర్తి", signIn = "సైన్ ఇన్", createAccount = "ఖాతా సృష్టించండి",
            rideFiltersTitle = "రైడ్ ఫిల్టర్లు", monitoringOn = "మానిటరింగ్ ఆన్", monitoringOff = "మానిటరింగ్ ఆఫ్",
            viewPlans = "ప్లాన్లు చూడండి", locationFilterTitle = "లొకేషన్ ఫిల్టర్", rechargeTitle = "రీఛార్జ్ & ప్లాన్లు",
            referEarnTitle = "రిఫర్ & సంపాదించండి", historyTitle = "చరిత్ర", settingsTitle = "సెట్టింగ్స్",
            confirmRideButton = "1-ట్యాప్ నిర్ధారణ", skipRideButton = "దాటవేయి"
        )
        AppLanguage.TAMIL -> english().copy(
            navHome = "முகப்பு", navRules = "விதிகள்", navHistory = "வரலாறு", navRefer = "பரிந்துரை", navSettings = "அமைப்புகள்",
            onboardingChooseLanguage = "உங்கள் மொழியைத் தேர்ந்தெடுக்கவும்", continueLabel = "தொடரவும்", backLabel = "பின்செல்",
            sevenRidesFree = "7 சவாரிகள் இலவசம்", getStarted = "தொடங்கு",
            disclosureCheckbox = "நான் படித்து புரிந்துகொண்டேன்", agreeAndContinue = "ஏற்று தொடரவும்",
            finishLabel = "முடி", signIn = "உள்நுழை", createAccount = "கணக்கு உருவாக்கு",
            rideFiltersTitle = "சவாரி வடிகட்டிகள்", monitoringOn = "கண்காணிப்பு இயக்கத்தில்", monitoringOff = "கண்காணிப்பு நிறுத்தப்பட்டது",
            viewPlans = "திட்டங்களைப் பார்", locationFilterTitle = "இட வடிகட்டி", rechargeTitle = "ரீசார்ஜ் & திட்டங்கள்",
            referEarnTitle = "பரிந்துரை & பெறுக", historyTitle = "வரலாறு", settingsTitle = "அமைப்புகள்",
            confirmRideButton = "1-தட்டு உறுதி", skipRideButton = "தவிர்"
        )
        AppLanguage.KANNADA -> english().copy(
            navHome = "ಹೋಮ್", navRules = "ನಿಯಮಗಳು", navHistory = "ಇತಿಹಾಸ", navRefer = "ರೆಫರ್", navSettings = "ಸೆಟ್ಟಿಂಗ್‌ಗಳು",
            onboardingChooseLanguage = "ನಿಮ್ಮ ಭಾಷೆಯನ್ನು ಆಯ್ಕೆಮಾಡಿ", continueLabel = "ಮುಂದುವರಿಸಿ", backLabel = "ಹಿಂದೆ",
            sevenRidesFree = "7 ರೈಡ್‌ಗಳು ಉಚಿತ", getStarted = "ಪ್ರಾರಂಭಿಸಿ",
            disclosureCheckbox = "ನಾನು ಓದಿ ಅರ್ಥಮಾಡಿಕೊಂಡಿದ್ದೇನೆ", agreeAndContinue = "ಒಪ್ಪಿ ಮುಂದುವರಿಸಿ",
            finishLabel = "ಮುಗಿಸಿ", signIn = "ಸೈನ್ ಇನ್", createAccount = "ಖಾತೆ ರಚಿಸಿ",
            rideFiltersTitle = "ರೈಡ್ ಫಿಲ್ಟರ್‌ಗಳು", monitoringOn = "ಮಾನಿಟರಿಂಗ್ ಆನ್", monitoringOff = "ಮಾನಿಟರಿಂಗ್ ಆಫ್",
            viewPlans = "ಪ್ಲಾನ್‌ಗಳನ್ನು ನೋಡಿ", locationFilterTitle = "ಲೊಕೇಶನ್ ಫಿಲ್ಟರ್", rechargeTitle = "ರಿಚಾರ್ಜ್ & ಪ್ಲಾನ್‌ಗಳು",
            referEarnTitle = "ರೆಫರ್ & ಗಳಿಸಿ", historyTitle = "ಇತಿಹಾಸ", settingsTitle = "ಸೆಟ್ಟಿಂಗ್‌ಗಳು",
            confirmRideButton = "1-ಟ್ಯಾಪ್ ದೃಢೀಕರಿಸಿ", skipRideButton = "ಬಿಟ್ಟುಬಿಡಿ"
        )
        AppLanguage.MALAYALAM -> english().copy(
            navHome = "ഹോം", navRules = "നിയമങ്ങൾ", navHistory = "ചരിത്രം", navRefer = "റഫർ", navSettings = "സെറ്റിംഗ്സ്",
            onboardingChooseLanguage = "നിങ്ങളുടെ ഭാഷ തിരഞ്ഞെടുക്കുക", continueLabel = "തുടരുക", backLabel = "തിരികെ",
            sevenRidesFree = "7 റൈഡുകൾ സൗജന്യം", getStarted = "ആരംഭിക്കുക",
            disclosureCheckbox = "ഞാൻ വായിച്ച് മനസ്സിലാക്കി", agreeAndContinue = "സമ്മതിച്ച് തുടരുക",
            finishLabel = "പൂർത്തിയാക്കുക", signIn = "സൈൻ ഇൻ", createAccount = "അക്കൗണ്ട് സൃഷ്ടിക്കുക",
            rideFiltersTitle = "റൈഡ് ഫിൽട്ടറുകൾ", monitoringOn = "മോണിറ്ററിംഗ് ഓൺ", monitoringOff = "മോണിറ്ററിംഗ് ഓഫ്",
            viewPlans = "പ്ലാനുകൾ കാണുക", locationFilterTitle = "ലൊക്കേഷൻ ഫിൽട്ടർ", rechargeTitle = "റീചാർജ് & പ്ലാനുകൾ",
            referEarnTitle = "റഫർ & നേടുക", historyTitle = "ചരിത്രം", settingsTitle = "സെറ്റിംഗ്സ്",
            confirmRideButton = "1-ടാപ്പ് സ്ഥിരീകരിക്കുക", skipRideButton = "ഒഴിവാക്കുക"
        )
        AppLanguage.BENGALI -> english().copy(
            navHome = "হোম", navRules = "নিয়ম", navHistory = "ইতিহাস", navRefer = "রেফার", navSettings = "সেটিংস",
            onboardingChooseLanguage = "আপনার ভাষা বেছে নিন", continueLabel = "এগিয়ে যান", backLabel = "পেছনে",
            sevenRidesFree = "7টি রাইড ফ্রি", getStarted = "শুরু করুন",
            disclosureCheckbox = "আমি পড়েছি এবং বুঝেছি", agreeAndContinue = "সম্মত হয়ে এগিয়ে যান",
            finishLabel = "শেষ করুন", signIn = "সাইন ইন", createAccount = "অ্যাকাউন্ট তৈরি করুন",
            rideFiltersTitle = "রাইড ফিল্টার", monitoringOn = "মনিটরিং চালু", monitoringOff = "মনিটরিং বন্ধ",
            viewPlans = "প্ল্যান দেখুন", locationFilterTitle = "লোকেশন ফিল্টার", rechargeTitle = "রিচার্জ ও প্ল্যান",
            referEarnTitle = "রেফার ও আয়", historyTitle = "ইতিহাস", settingsTitle = "সেটিংস",
            confirmRideButton = "১-ট্যাপ নিশ্চিত", skipRideButton = "এড়িয়ে যান"
        )
        AppLanguage.PUNJABI -> english().copy(
            navHome = "ਹੋਮ", navRules = "ਨਿਯਮ", navHistory = "ਇਤਿਹਾਸ", navRefer = "ਰੈਫਰ", navSettings = "ਸੈਟਿੰਗਾਂ",
            onboardingChooseLanguage = "ਆਪਣੀ ਭਾਸ਼ਾ ਚੁਣੋ", continueLabel = "ਅੱਗੇ ਵਧੋ", backLabel = "ਪਿੱਛੇ",
            sevenRidesFree = "7 ਰਾਈਡਾਂ ਮੁਫ਼ਤ", getStarted = "ਸ਼ੁਰੂ ਕਰੋ",
            disclosureCheckbox = "ਮੈਂ ਪੜ੍ਹ ਲਿਆ ਅਤੇ ਸਮਝ ਲਿਆ ਹੈ", agreeAndContinue = "ਸਹਿਮਤ ਹੋਵੋ ਅਤੇ ਅੱਗੇ ਵਧੋ",
            finishLabel = "ਮੁਕੰਮਲ", signIn = "ਸਾਈਨ ਇਨ", createAccount = "ਖਾਤਾ ਬਣਾਓ",
            rideFiltersTitle = "ਰਾਈਡ ਫਿਲਟਰ", monitoringOn = "ਮਾਨੀਟਰਿੰਗ ਚਾਲੂ", monitoringOff = "ਮਾਨੀਟਰਿੰਗ ਬੰਦ",
            viewPlans = "ਪਲਾਨ ਦੇਖੋ", locationFilterTitle = "ਲੋਕੇਸ਼ਨ ਫਿਲਟਰ", rechargeTitle = "ਰੀਚਾਰਜ ਅਤੇ ਪਲਾਨ",
            referEarnTitle = "ਰੈਫਰ ਅਤੇ ਕਮਾਓ", historyTitle = "ਇਤਿਹਾਸ", settingsTitle = "ਸੈਟਿੰਗਾਂ",
            confirmRideButton = "1-ਟੈਪ ਪੁਸ਼ਟੀ", skipRideButton = "ਛੱਡੋ"
        )
        AppLanguage.ODIA -> english().copy(
            navHome = "ହୋମ୍", navRules = "ନିୟମ", navHistory = "ଇତିହାସ", navRefer = "ରେଫର୍", navSettings = "ସେଟିଂସ୍",
            onboardingChooseLanguage = "ଆପଣଙ୍କ ଭାଷା ବାଛନ୍ତୁ", continueLabel = "ଆଗକୁ ବଢ଼ନ୍ତୁ", backLabel = "ପଛକୁ",
            sevenRidesFree = "7ଟି ରାଇଡ୍ ମାଗଣା", getStarted = "ଆରମ୍ଭ କରନ୍ତୁ",
            disclosureCheckbox = "ମୁଁ ପଢ଼ିଛି ଏବଂ ବୁଝିଛି", agreeAndContinue = "ସହମତ ହୁଅନ୍ତୁ ଏବଂ ଆଗକୁ ବଢ଼ନ୍ତୁ",
            finishLabel = "ସମାପ୍ତ", signIn = "ସାଇନ୍ ଇନ୍", createAccount = "ଆକାଉଣ୍ଟ୍ ତିଆରି କରନ୍ତୁ",
            rideFiltersTitle = "ରାଇଡ୍ ଫିଲ୍ଟର୍", monitoringOn = "ମନିଟରିଂ ଚାଲୁ", monitoringOff = "ମନିଟରିଂ ବନ୍ଦ",
            viewPlans = "ପ୍ଲାନ୍ ଦେଖନ୍ତୁ", locationFilterTitle = "ଲୋକେସନ୍ ଫିଲ୍ଟର୍", rechargeTitle = "ରିଚାର୍ଜ ଓ ପ୍ଲାନ୍",
            referEarnTitle = "ରେଫର୍ ଓ ଆୟ", historyTitle = "ଇତିହାସ", settingsTitle = "ସେଟିଂସ୍",
            confirmRideButton = "1-ଟ୍ୟାପ୍ ନିଶ୍ଚିତ", skipRideButton = "ଛାଡ଼ନ୍ତୁ"
        )
        AppLanguage.URDU -> english().copy(
            navHome = "ہوم", navRules = "قوانین", navHistory = "تاریخ", navRefer = "ریفر", navSettings = "سیٹنگز",
            onboardingChooseLanguage = "اپنی زبان منتخب کریں", continueLabel = "جاری رکھیں", backLabel = "واپس",
            sevenRidesFree = "7 رائیڈز مفت", getStarted = "شروع کریں",
            disclosureCheckbox = "میں نے پڑھ لیا اور سمجھ لیا ہے", agreeAndContinue = "متفق ہوں اور جاری رکھیں",
            finishLabel = "مکمل کریں", signIn = "سائن ان", createAccount = "اکاؤنٹ بنائیں",
            rideFiltersTitle = "رائیڈ فلٹرز", monitoringOn = "مانیٹرنگ آن", monitoringOff = "مانیٹرنگ آف",
            viewPlans = "پلان دیکھیں", locationFilterTitle = "لوکیشن فلٹر", rechargeTitle = "ریچارج اور پلانز",
            referEarnTitle = "ریفر کریں", historyTitle = "رائیڈ ہسٹری", settingsTitle = "سیٹنگز",
            confirmRideButton = "1-ٹیپ تصدیق", skipRideButton = "چھوڑیں"
        )
    }

    private fun english() = AppStrings(
        navHome = "Home",
        navRules = "Rules",
        navHistory = "History",
        navRefer = "Refer",
        navSettings = "Settings",
        onboardingChooseLanguage = "Choose your language",
        onboardingChangeLater = "Tap a language to switch the whole app immediately. You can return here anytime.",
        continueLabel = "Continue",
        backLabel = "Back",
        welcomeByline = "Confirmation-only ride assistant",
        welcomeDescription = "Watches incoming ride requests and alerts you about matching offers using your saved preferences, so you stay focused on the road.",
        sevenRidesFree = "7 rides FREE",
        getStarted = "Get Started",
        disclosureTitle = "Accessibility & Privacy Disclosure",
        disclosureCheckbox = "I have read and understood",
        agreeAndContinue = "AGREE & CONTINUE",
        permissionsTitle = "Permissions Setup",
        permissionsSubtitle = "Grant each permission in Android settings. Azvi never turns Accessibility on by itself.",
        finishLabel = "Finish",
        authWelcomeBack = "Welcome back",
        authContinueWithAzvi = "Continue with Azvi",
        signIn = "Sign in",
        createAccount = "Create account",
        rideFiltersTitle = "Ride Filters",
        rideFiltersSubtitle = "Your rules. Smarter rides.",
        monitoringOn = "Monitoring on",
        monitoringOff = "Monitoring off",
        runningChip = "Running",
        pausedChip = "Paused",
        viewPlans = "View plans",
        noActivePlanTitle = "No active plan",
        locationFilterTitle = "Location Filter",
        rechargeTitle = "Recharge & Plans",
        referEarnTitle = "Refer & Earn",
        historyTitle = "History",
        settingsTitle = "Settings",
        confirmRidePromptTitle = "Matching Ride Offer",
        confirmRideButton = "1-Tap Confirm",
        skipRideButton = "Skip"
    )
}
