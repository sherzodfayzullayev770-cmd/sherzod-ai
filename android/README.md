# SWER-AI Android ilovasi (1.11-versiya)

SWER-AI — Android uchun mahalliy ilova. Kotlin va Gradle bilan yozilgan. Android 7.0 (API 24) va undan yuqori qurilmalarda ishlaydi.

## Imkoniyatlar

- O'zbek tilidagi interfeys va SWER-AI brend dizayni (`#070b16`, `#0d1426`, urg'u ranglari `#6d5efc`, `#22d3ee`, `#f472b6`).
- Gemini API orqali javoblar. Asosiy yo'l — OpenAI-mos endpoint (`/v1beta/openai/chat/completions`, `Authorization: Bearer`). Zaxira yo'l — `generateContent` (`x-goog-api-key`).
- Model nomi qattiq yozilmagan: ilova kalitga ochiq modellar ro'yxatini olib, afzal tartibda tanlaydi. Eng yangi flash modellari avval: `gemini-3.8-flash`, `gemini-3.7-flash`, `gemini-3.6-flash`, `gemini-3.5-flash`, `gemini-3.5-flash-lite`, `gemini-flash-latest`, keyin lite va eski flash modellar. Pro modellar faqat kerak bo'lganda ishlatiladi. Kalitda 3.8 bo'lmasa, ro'yxatdan pastrog'i olinadi. Model topilmasa (HTTP 404 yoki "no longer available"), ilova ro'yxatdagi keyingi modelni sinaydi va ishlaganini eslab qoladi. Sozlamalarda modelni qo'lda yozish ham mumkin: u holda faqat o'sha model ishlatiladi.
- Tezlik: suhbat uchun eng yangi va tez flash model tanlanadi (`gemini-3.8-flash`, `gemini-3.7-flash`, `gemini-3.6-flash`, ...). Tizim prompti qisqa (taxminan 300 token), javob limiti 900 token, temperature 0.7, suhbat tarixidan oxirgi 10 xabar yuboriladi. Javob matni kelishi bilan ekranga chiqadi (jonli streaming), ovoz keyin ijro etiladi. Kutish vaqtida "yozmoqda" ko'rsatkichi turadi. Tarmoq xatosida bir marta tez qayta uriniladi. Tezlik `logcat` da `SWER-AI` tegi bilan yoziladi: model, so'rov vaqti (ms), taxminiy tokenlar.
- Javob olishda avtomatik zaxira modelga o'tish: HTTP 503, 429, 500, 502, 504 yoki tarmoq timeout bo'lsa, ilova xatoni ko'rsatmasdan keyingi modelni sinaydi. Streaming ochiq bo'lsa ham ishlaydi: javob boshlanmasdan xato bersa, oddiy (non-streaming) so'rov bilan keyingi model sinanadi. Javobning bir qismi kelib bo'lgan bo'lsa, u tashlab yuborilmaydi. Muvaffaqiyatli ishlagan model keyingi xabarlarda birinchi navbatda sinanadi (taxminan 3 daqiqa); agar u yana 503 bersa, keyingisiga o'tadi. Sozlamada model qo'lda yozilgan bo'lsa, avval o'sha sinanadi, keyin zaxira ro'yxatga o'tiladi. Hamma modellar band bo'lsa, qisqa xabar chiqadi: "Gemini hozir band. Birozdan keyin qayta urinib ko'ring."
- Ikkala yo'l ham ishlamasa, xabarda status kodi va API xabarining qisqasi ko'rsatiladi.
- Mikrofon tugmasi Android `SpeechRecognizer` (`RecognizerIntent.ACTION_RECOGNIZE_SPEECH`) orqali ovozni yozadi. Til `uz-UZ`; qurilma uni qo'llamasa, mavjud til ishlatiladi. Mikrofon bosilganda pulsatsiya animatsiyasi va "Tinglayapman..." holati ko'rinadi.
- Javob tabiiy ovoz bilan o'qiladi: asosiy yo'l — Gemini TTS. Model nomi qattiq yozilmagan: ilova kalitga ochiq modellar ro'yxatini `ListModels` orqali olib, TTS (speech) modellarini tanlaydi (nomi `tts` bo'lganlar avval, so'ng yangi versiya). Agar model 404 yoki 400 qaytarsa, keyingi TTS modeli sinanadi va ishlagani eslab qolinadi. HTTP 429 (kvota) bo'lsa ham darhol keyingi TTS modeli sinanadi; kvota olgan model bir necha daqiqa o'tkazib yuboriladi, vaqti o'tgach yana sinanadi. Hamma TTS modeli ishlamasa, ilova telefon ovoziga o'tadi va qisqa xabar ko'rsatadi: "Gemini TTS kvotasi tugadi, telefon ovozi ishlatilmoqda". So'rov `generateContent` + `responseModalities: ["AUDIO"]` + `speechConfig` (Kore, Puck, Charon, Aoede) bilan yuboriladi. Qaytgan audio WAV (RIFF) yoki xom PCM bo'lsa ham 16-bit mono PCM ga o'girilib, `AudioTrack` orqali ijro etiladi. Gemini TTS haqiqatan ishlamasa (xato sababi bilan), ilova telefonning `TextToSpeech` ovoziga o'tadi (imkon bo'lsa `uz-UZ` ovozi, sokinroq tezlik) va xabarda qisqa sabab ko'rsatiladi. Sozlamalarda "Ovoz: Gemini / Telefon", Gemini ovozi (Kore, Puck, Charon, Aoede) tanlanadi, "Ovozni sinab ko'r" tugmasi ishlayotgan modelni yoki xato sababini (status kodi bilan) ko'rsatadi. Yangi xabar yuborilsa, eski ovoz to'xtatiladi. Yuqoridagi dinamik tugmasi ovozli o'qishni yoqadi/o'chiradi.
- Suhbat tarixi sessiya davomida xotirada saqlanadi. `＋` tugmasi yangi suhbat boshlaydi.
- Gemini API kaliti faqat telefonda, ilovaning shaxsiy `SharedPreferences` xotirasida saqlanadi. Kalit kodga yozilmagan va boshqa serverga yuborilmaydi.
- Ovozli buyruqlar (Gemini suhbatiga yuborilmasdan, darhol bajariladi):
  - Ilova ochish: "Instagram och", "Telegramni och", "Kamerani och", "Galereyani och", "Rasmlarni och", "Sozlamalarni och", "Kalkulyatorni och", "VS Code ni och". O'rnatilgan ilovalar o'zbekcha, ruscha va inglizcha nomlar, sinonimlar (galereya/rasmlar/suratlar/фото → Gallery, Photos va mashhur galereya paketlari; kamera, brauzer, kalendar, kontaktlar, telefon, xabarlar/sms, musiqa, video/pleyer, fayllar, xarita va boshqalar) bo'yicha qidiriladi. Avval aniq nom, keyin boshlanishi, keyin ichida qidirish, keyin sinonim/paket, oxirida Gemini yordami ishlatiladi. "Och" buyrug'i faqat qisqa gap ichida ilova nomi yoki sinonimi bo'lsa bajariladi; "Eshikni och" kabi gaplar Gemini suhbatiga ketadi. Ilova topilmasa, "Bunday ilova topilmadi" va qisqa maslahat chiqadi.
  - Ob-havo: "Ob-havoni ayt", "bugun havo qanday", "Toshkentda havo qanday". Kalitsiz `wttr.in` manbasidan olinadi. Javob qisqa: harorat, holat va shamol. Shahar aytilmasa — Toshkent.
- Aqlli va insoniy suhbat: SWER-AI qisqa, aniq va tabiiy javob beradi, ismini bir marta so'raydi va keyin ism bilan murojaat qiladi, sana va vaqtni biladi. Dasturlash savolida to'liq kod yozadi (```til blokida) va qisqa izoh beradi.
- Dizayn: yumaloq xabar pufakchalari, foydalanuvchi va AI uchun alohida rang, xabar vaqti (HH:mm), kod bloklari monospace va "Nusxalash" tugmasi bilan, uzun javoblar "Batafsil ko'rsatish" orqali ochiladi. Mikrofon bosilganda pulsatsiya animatsiyasi va "Tinglayapman..." holati ko'rinadi.
- Xatolar o'zbekcha tushunarli xabar bilan ko'rsatiladi: noto'g'ri kalit, internet yo'q, limit tugadi va hokazo.

## APK qayerdan olinadi

Eng oson yo'l — GitHub Releases:

1. Repo sahifasini oching: <https://github.com/sherzodfayzullayev770-cmd/sherzod-ai>
2. O'ng tomondagi **Releases** bo'limiga o'ting.
3. **SWER-AI Android 1.11 (debug APK)** nomli relizni oching (eski 1.0–1.7 relizlari ham saqlanadi).
4. **Assets** bo'limidan `SWER-AI-android-debug.apk` faylini yuklab oling.

Zaxira yo'l — Actions artefakti:

1. Repo sahifasida **Actions** bo'limini oching.
2. **Android Debug APK** ishini tanlang.
3. Oxirgi muvaffaqiyatli ishning pastidagi **Artifacts** bo'limidan `swer-ai-android-debug-apk` faylini yuklab oling (ichida `app-debug.apk` bo'ladi).

Actions workflow `.github/workflows/android.yml` faylida:

- `android/**` papkasiga o'zgartirish push qilinsa (yoki workflow qo'lda ishga tushirilsa), debug APK yasaydi.
- APK ni artifact sifatida saqlaydi (90 kun).
- APK ni GitHub Release ga qo'yadi. `android/**` o'zgarganda `android-v1.11` relizi yaratiladi yoki yangilanadi. Eski `android-v1.0` – `android-v1.5` relizlari saqlanadi.

APK debug kalit bilan imzolangan. Shu sababli telefonda "Noma'lum manbalardan o'rnatish" ruxsatini yoqish kerak bo'ladi.

## Sherzod nima qilishi kerak

1. **APK ni telefonga yuklab oling** (Releases bo'limidan).
2. Faylni oching. Brauzer yoki fayl menejeri uchun "Noma'lum ilovalarni o'rnatish" ruxsatini bering. So'ng **O'rnatish** tugmasini bosing. Play Protect ogohlantirsa, "Baribir o'rnatish" ni tanlang.
3. Ilovani oching. Birinchi ishga tushirishda **Sozlamalar** ekrani avtomatik ochiladi.
4. **Gemini API kalitini oling:**
   - Sozlamalardagi "Kalit olish sahifasini ochish" havolasini bosing yoki brauzerda <https://aistudio.google.com/app/apikey> sahifasini oching.
   - Google hisobingiz bilan kiring.
   - **Create API key** tugmasini bosing va kalitni nusxalang.
5. Ilovaga qaytib, kalitni maydonga qo'ying va **Kalitni saqlash** tugmasini bosing. Kalit to'g'ri bo'lsa, asosiy ekranga qaytasiz.
6. Endi savol yozib **yuborish** tugmasini bosing yoki **mikrofon** tugmasini bosib gapiring. Mikrofon uchun ruxsat so'ralsa, **Ruxsat berish** ni tanlang.
7. SWER-AI javob beradi va uni ovoz bilan o'qiydi. Yuqoridagi dinamik tugmasi ovozni o'chiradi/yoqadi. Tishli tugma sozlamalarni ochadi. `＋` tugmasi yangi suhbat boshlaydi.

Kalitni keyinroq ham kiritish mumkin: birinchi ekranda **Orqaga** tugmasini bossangiz, ilova ochiladi va "Gemini API kaliti kerak" degan eslatma ko'rinib turadi. Kalitsiz ilova javob bera olmaydi.

## Muammolar va yechimlar

- **"Gemini API kaliti noto'g'ri yoki amal qilmayapti..."** — sozlamalarga o'tib, kalitni qayta tekshiring. Kalitda bo'sh joy yoki ortiqcha belgi bo'lmasin. AI Studio'da yangi kalit yarating.
- **"Gemini API limiti vaqtincha tugadi..."** — bepul limit tugagan. Birozdan so'ng qayta urinib ko'ring.
- **"AI serverga ulanib bo'lmadi..."** — internetni tekshiring. Gemini ba'zi hududlarda ishlamasligi mumkin; boshqa tarmoq yoki VPN kerak bo'lishi mumkin.
- **"Gemini javob bera olmadi. Sabab: ..."** — xabarda haqiqiy sabab (status kodi va API matni) yozilgan. Sozlamalarda model maydonini bo'sh qoldirib qayta urinib ko'ring (ilova keyingi modelni o'zi sinaydi) yoki kalitni tekshiring. Qo'lda model yozilgan bo'lsa, u model kalitga ochiq emas bo'lishi mumkin.
- **Gemini ovozi ishlamasa** — sozlamalarni ochib, "Ovozni sinab ko'r" tugmasini bosing. Natijada ishlagan model va ovoz yoziladi yoki xato status kodi va sababi chiqadi. "Ovoz: Telefon" ni tanlasangiz, ilova doim telefon ovozi bilan o'qiydi. "Ovoz chiqarib bo'lmadi" degan xato chiqsa, telefonning media ovozi yoqilganini tekshiring.
- **Ilova buyrug'i noto'g'ri ilovani ochsa yoki topilmasa** — ilova nomini aniq ayting yoki yozing (masalan, "Galereyani och", "Kamerani och"). Galereya topilmasa, sozlamalar → Ilovalar bo'limida galereya ilovasi o'chirilmaganini tekshiring.
- **Ob-havo olinmasa** — internet kerak. "Internetni tekshirib, qayta urinib ko'ring" xabari chiqadi.
- **"Bu qurilmada nutqni aniqlash xizmati mavjud emas..."** — telefonda nutqni aniqlash xizmati (odatda Google ilovasi) yo'q yoki o'chirilgan. Matn yozib yuborish mumkin.
- **Ovoz noto'g'ri aniqlansa** — mikrofon tugmasini qayta bosing yoki matn yozing. Ba'zi telefonlarda o'zbek tili uchun nutq xizmati alohida o'rnatiladi (Google ilovasi → Sozlamalar → Ovoz → Nutq → Offline nutqni aniqlash).
- **Ovoz chiqmasa** — telefonning media ovozi yoqilganini tekshiring. O'zbek ovozi o'rnatilmagan bo'lsa, ilova qurilmaning mavjud tili bilan o'qiydi. Android sozlamalarida (Til va kiritish → Matnni ovozga aylantirish) qo'shimcha ovoz paketlarini o'rnatish mumkin.

## Maxfiylik

- Gemini API kaliti faqat qurilmada saqlanadi. U ilova kodida yo'q.
- Xabarlar to'g'ridan-to'g'ri Google Gemini API ga yuboriladi. Boshqa oraliq server yo'q.
- Suhbat tarixi faqat xotirada saqlanadi; ilova to'liq yopilganda u tozalanadi.
- Ilova zaxira nusxalashda kalitni bulutga yubormaslik uchun `android:allowBackup="false"` bilan sozlangan.

## Loyiha tuzilishi

```
android/
├── settings.gradle.kts, build.gradle.kts, gradle.properties
└── app/
    ├── build.gradle.kts
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── java/com/swerai/app/
        │   │   ├── MainActivity.kt       # chat, mikrofon, streaming, TTS
        │   │   ├── SettingsActivity.kt   # API kalit va ovoz sozlamalari
        │   │   ├── GeminiClient.kt       # Gemini so'rovlari, streaming, model tanlash
        │   │   ├── GeminiTts.kt          # Gemini TTS model tanlovi, audio o'girish va AudioTrack
        │   │   ├── CommandRouter.kt      # ilova ochish va ob-havo buyruqlari
        │   │   ├── AppFinder.kt          # o'rnatilgan ilovalarni topish va ochish
        │   │   ├── WeatherClient.kt      # wttr.in ob-havosi
        │   │   ├── ChatAdapter.kt        # suhbat ro'yxati, kod bloklari
        │   │   ├── ChatStore.kt          # sessiya tarixi
        │   │   ├── NameDetector.kt       # ismni aniqlash (ixtiyoriy)
        │   │   └── Prefs.kt              # SharedPreferences
        │   └── res/                      # layout, ranglar, ikonkalar
        └── test/                         # JVM testlari
```

## Lokal build

Talablar: JDK 17, Gradle 8.9, Android SDK Platform 35, Build-Tools 35.0.0.

```bash
cd android
gradle assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk

gradle testDebugUnitTest
```

`local.properties` faylida `sdk.dir=/path/to/Android/Sdk` bo'lishi kerak (bu fayl git'ga qo'shilmaydi).
