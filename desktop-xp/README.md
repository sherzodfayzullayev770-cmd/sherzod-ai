# SWER-AI — Windows XP uchun ish stoli versiyasi

Bu papkada SWER-AI ning Windows XP da ishlaydigan ikki varianti bor:

| Fayl | Nima qiladi | XP da qanchalik oson |
|---|---|---|
| `SWER-AI.html` | Bitta HTML fayl. Supermium brauzerida ochiladi. Ovoz bilan uyg'onadi va buyruq bajaradi. | **Eng oson (tavsiya etiladi)** |
| `swer_ai.py` + `swer_ui.py` + `swer_dialogs.py` + `swer_assist.py` + `SWER-AI.bat` | Python 3.4.4 da ishlaydigan oyna (tkinter). | Python o'rnatish kerak |

Ikkalasi ham: o'zbek tilida qorong'i interfeys, chat, ism bilan murojaat, Gemini va Groq
API kalitlari, biri ishlamasa ikkinchisiga o'tish, «SWER men keldim» bilan uyg'onish,
dasturlarni ochish buyruqlari («Notepad och», «Kalkulyator och», «Pusk» va boshqalar).

**Ovoz bilan uyg'onish (mikrofon orqali) faqat brauzer variantida ishlaydi.**
Sababi: XP dagi Python 3.4.4 da nutqni tanish vositasi yo'q. Python variantida uyg'onish
matn orqali («SWER men keldim» deb yozish) ishlaydi, javob esa SAPI ovozi bilan aytiladi.
Shuning uchun ovozli rejim uchun **Supermium + `SWER-AI.html`** ni ishlating.

## Qaysi birini tanlash kerak?

**Supermium brauzerida `SWER-AI.html` ni ochish XP da eng ishonchli usul.**
Supermium o'zining zamonaviy shifrlash (TLS) kutubxonasi bilan keladi. XP dagi Python 3.4.4
esa eski OpenSSL bilan keladi; ba'zi serverlar eski TLS ni qabul qilmaydi va HTTPS xato beradi.
Shuning uchun avval HTML variantini sinab ko'ring.

---

## 1-usul: HTML variant (tavsiya etiladi, Python shart emas)

### Qadam 1. Fayllarni qo'yish

Yangi papka yarating, masalan `C:\SWER-AI\`, va shu papkaga HTML, `.vbs` va `.bat` fayllarni ko'chiring:

```
C:\SWER-AI\
├── SWER-AI.html            <- asosiy ilova (chat + ovoz + buyruqlar)
├── SWER-AI-Ornatish.bat    <- dastur ochish buyrug'ini o'rnatadi (bir marta)
├── install_protocol.vbs    <- Ornatish.bat uchun
├── open_app.vbs            <- dasturlarni ochadi (Notepad, Kalkulyator...)
├── SWER-AI-Avtostart.bat   <- kompyuter yonganda SWER-AI ni ochadi
├── swer_ai.py, swer_ui.py, swer_dialogs.py, swer_assist.py, SWER-AI.bat  <- Python varianti
└── README.md
```

### Qadam 2. Dastur ochish buyrug'ini o'rnatish (bir marta)

Brauzer o'zi Windows dasturlarini ocha olmaydi. Shuning uchun kichik yordamchi o'rnatiladi:

1. `SWER-AI-Ornatish.bat` faylini ikki marta bosing.
2. «SWER-AI tayyor!» degan xabar chiqadi. «OK» ni bosing.
3. Bu qadam Windows reyestriga `swerai://` havolasini yozadi (faqat shu foydalanuvchi uchun, admin kerak emas).

Keyin Supermium birinchi marta «Open SWER-AI?» deb so'rasa, **«Always open...»** ni belgilab, **OK** ni bosing.

### Qadam 3. Ilovani ochish va sozlash

1. `SWER-AI.html` faylini Supermium brauzerida oching (ustiga sudrab tashlang yoki Supermium → **File → Open File**).
2. Ilova ismingizni so'raydi. Ismingizni yozib, **Davom etish** ni bosing.
3. **Sozlamalar** tugmasini bosing. Kamida bitta API kalit kiriting va **Saqlash** ni bosing:
   - **Gemini API kaliti** — https://aistudio.google.com/app/apikey (Google hisobi bilan bepul)
   - **Groq API kaliti** — https://console.groq.com/keys (bepul paket bor, juda tez)
4. «Ovozli javob (SWER-AI gapirsin)» ni belgilab qo'ying (kompyuter javobni ovoz bilan aytadi).
5. **Ovoz tanish tili** — `ru-RU` (tavsiya etiladi). `uz-UZ`, `en-US`, `tr-TR` ham tanlash mumkin.
6. Brauzer mikrofon uchun ruxsat so'rasa, **Allow / Ruxsat berish** ni bosing.

### Qadam 4. Ovoz bilan uyg'onish va buyruqlar

1. Yuqoridagi **Ovozni yoqish** tugmasini bosing. Pastda «Ovoz: tinglayapman» yozuvi chiqadi.
   (Sahifa ochilganda ilova o'zi ham tinglashga urinadi; brauzer ruxsat bermasa, tugmani bosing.)
2. **«SWER men keldim»** deng. Ilova «Salom, <ismingiz>! Men sizni eshitdim...» deb javob beradi
   va uyg'oq rejimga o'tadi (yuqorida «Uyg'oq» belgisi chiqadi).
3. Endi buyruq bering yoki savol bering:
   - «Notepad och», «Kalkulyator och», «Paint och», «Chrome och», «Supermium och»
   - «Explorer och», «Papkani och», «Pusk», «Saper och», «WordPad och», «cmd och»
   - «Boshqaruv paneli och», «Vazifalar menejeri och», «Belgilar jadvali och»
   - Savol: «Bugun havo qanday?», «Menga maslahat ber» — javob matn va ovoz bilan keladi.
4. Uyg'onish iborasini buyruq bilan birga ham aytish mumkin: «SWER men keldim Notepad och».
5. Xohlasangiz, xuddi shu buyruqlarni chat oynasiga **yozib** yuborish ham mumkin
   (yozilgan buyruqlar uyg'onishni talab qilmaydi).

Xorijiy nutq tanish xizmati ba'zan iborani boshqacha yozishi mumkin: «свер мен келдим»,
«swear men keldim» kabi variantlar ham taniladi. Agar rus/ingliz tilidagi tanish
yaxshi eshitmasa, iborani tinchroq va aniq ayting yoki matn orqali yozing.

### Mikrofon yo'q bo'lsa

Mikrofon ulanmagan bo'lsa, ilova tushunarli xabar chiqaradi:
«Mikrofon topilmadi. Kompyuterga mikrofon ulang yoki matn orqali yozing.»
Ovozli rejim o'chadi, lekin chat va matnli buyruqlar avvalgidek ishlaydi.

Brauzer «Ovoz tanish ishlamaydi» desa yoki internetga ulanmasa, xabar chiqadi:
«Ovozni tanish xizmatiga ulanib bo'lmadi...». Bu holda matn orqali yozing.
Eski brauzerlar Web Speech API ni qo'llab-quvvatlamaydi — Supermium ishlating.

### Kompyuter yonganda o'zi ishga tushishi (HTML variant)

1. `SWER-AI-Avtostart.bat` faylini o'ng tugma bilan bosing → **Copy**.
2. **Start → Run** ni oching, `shell:startup` yozib Enter bosing
   (yoki papkani qo'lda oching: `C:\Documents and Settings\<Foydalanuvchi>\Start Menu\Programs\Startup\`).
3. Ochilgan **Startup** papkasiga **Paste** qiling (yoki faylni o'sha yerga ko'chiring).
4. Kompyuterni qayta yoqing. Supermium ochilib, `SWER-AI.html` ni ko'rsatadi.
5. Agar Supermium boshqa papkaga o'rnatilgan bo'lsa, `SWER-AI-Avtostart.bat` ni Notepad da ochib,
   `C:\Program Files\Supermium\supermium.exe` qatoridagi yo'lni o'zgartiring.

Birinchi yuklashda brauzer mikrofon ruxsatini va «Open SWER-AI?» ni so'rashi mumkin —
ruxsat bering. Keyingi yuklashlarda eslab qoladi.

---

## 2-usul: Python oynasi (Python 3.4.4)

### Qadam 1. Python 3.4.4 ni yuklab olish va o'rnatish

Python 3.4.4 — Windows XP ni qo'llab-quvvatlaydigan oxirgi Python versiyasi.
XP da **Service Pack 3** o'rnatilgan bo'lishi kerak.

1. Brauzerda oching: https://www.python.org/downloads/release/python-344/
2. Sahifaning pastidan **Windows x86 MSI installer** (`python-3.4.4.msi`) faylini yuklab oling.
3. Faylni ikki marta bosib o'rnating. O'rnatish joyini o'zgartirmasangiz, Python `C:\Python34\` ga o'rnatiladi.
4. Tekshirish: **Start → Run** → `cmd` → Enter → `C:\Python34\python.exe --version` → `Python 3.4.4` chiqishi kerak.

### Qadam 2. Fayllarni qo'yish

`C:\SWER-AI\` papkasiga barcha fayllarni qo'ying (yuqoridagi ro'yxatga qarang).
`swer_ai.py`, `swer_ui.py`, `swer_dialogs.py`, `swer_assist.py` bitta papkada turishi shart.

### Qadam 3. Ishga tushirish

1. `SWER-AI.bat` faylini ikki marta bosing (yoki `cd C:\SWER-AI` → `C:\Python34\python.exe swer_ai.py`).
2. Ismingizni kiriting, **Sozlamalar**da API kalitni kiriting va **Saqlash** ni bosing.
3. Uyg'onish uchun chatga **`SWER men keldim`** deb yozing. Ilova «Men sizni eshitdim...» deb javob beradi
   va ovoz bilan ham aytadi (Windows SAPI ovozi). Keyin buyruq yozing: `Notepad och`, `Kalkulyator och`, `Pusk`.
4. Savollar ham avvalgidek ishlaydi: yozasiz, Gemini yoki Groq javob beradi.

Python variantida mikrofon orqali tanish yo'q: ovozli uyg'onish uchun brauzer variantidan foydalaning.
Dasturlar `swer_assist.py` orqali to'g'ridan-to'g'ri ochiladi (Chrome/Supermium o'rnatilgan joyi qidiriladi).

Sozlamalar `swer_ai_config.json` faylida, `swer_ai.py` yonida saqlanadi. Bu faylni boshqa odamga yubormang.

### Kompyuter yonganda o'zi ishga tushishi (Python variant)

1. `SWER-AI.bat` ustida o'ng tugma → **Create Shortcut**.
2. Yaratilgan yorliqni **Start → Run** → `shell:startup` orqali ochilgan **Startup** papkasiga ko'chiring.
3. Kompyuterni qayta yoqing — SWER-AI oynasi o'zi ochiladi.

---

## XP da qanday sinash

Bizda XP kompyuter yo'q, shuning uchun kod sintaksisi va mantiq boshqa kompyuterda tekshirildi.
XP da quyidagilarni ketma-ket sinab ko'ring:

1. **Fayllar:** `SWER-AI-Ornatish.bat` ni bosing → «SWER-AI tayyor!» xabari chiqishi kerak.
2. **Chat va kalit:** `SWER-AI.html` ni Supermium da oching → ism → Sozlamalar → Gemini yoki Groq kalitini kiriting.
   Chatga «Salom» deb yozing → javob kelishi kerak. Kalitni ataylab xato kiritsangiz, tushunarli xato chiqadi.
3. **Zaxira model:** faqat Gemini kalitini kiriting va ishlamaydigan model nomi yozib ko'ring («abc»).
   Ilova avval boshqa Gemini modellarini, keyin Groq ni (kaliti bo'lsa) sinaydi.
4. **Dastur ochish (matn):** chatga `Notepad och` deb yozing. Brauzer «Open SWER-AI?» so'rasa ruxsat bering.
   Notepad ochilishi kerak. `Kalkulyator och`, `Pusk` ni ham sinang.
   Ochib bo'lmasa, `open_app.vbs` yonida xato xabari chiqadi.
5. **Ovoz:** «Ovozni yoqish» ni bosing, mikrofon ruxsatini bering, «SWER men keldim» deng.
   «Men sizni eshitdim» javobi chiqishi va ovoz bilan aytilishi kerak. Keyin «Kalkulyator och» deng.
6. **Mikrofon yo'q:** mikrofonni uzing yoki o'chirib qo'yib «Ovozni yoqish» ni bosing →
   «Mikrofon topilmadi...» xabari chiqishi kerak. Chat va yozma buyruqlar ishlashda davom etadi.
7. **Avtostart:** `SWER-AI-Avtostart.bat` ni Startup papkasiga qo'ying va kompyuterni qayta yoqing.
8. **Python varianti (ixtiyoriy):** `SWER-AI.bat` ni bosing → `SWER men keldim` deb yozing → `Notepad och` deb yozing.

Muammo bo'lsa, quyidagi jadvalga qarang.

## API kalitlarini olish

- **Gemini:** https://aistudio.google.com/app/apikey → **Create API key** → kalitni nusxalang (`AIza...`).
- **Groq:** https://console.groq.com/keys → **Create API Key** → kalitni nusxalang (`gsk_...`).

Kalitlar maxfiy. Ularni hech kimga bermang va GitHub ga yuklamang.
Model nomlari maydonlarini bo'sh qoldiring — ilova mos modelni o'zi tanlaydi.
Masalan: Gemini uchun `gemini-2.5-flash`, Groq uchun `llama-3.3-70b-versatile`.

## Muammolar va yechimlar

| Muammo | Yechim |
|---|---|
| `python` topilmadi | Python 3.4.4 ni o'rnating yoki `C:\Python34\python.exe swer_ai.py` buyrug'ini ishlating. |
| XP da HTTPS/SSL xatosi | Supermium brauzerida `SWER-AI.html` ni oching. |
| «API kalit noto'g'ri» | Kalitni qaytadan nusxalang, ortiqcha bo'sh joy yo'qligini tekshiring. |
| «API limiti tugadi» | Birozdan so'ng qayta yuboring yoki ikkinchi provayder kalitini kiriting. |
| Javob uzoq kelmoqda | Internetni tekshiring, qayta yuboring. |
| «Mikrofon topilmadi» | Mikrofonni ulang yoki matn orqali yozing. Kompyuterda mikrofon bo'lmasa, ovozli rejim ishlamaydi. |
| Mikrofonga ruxsat berilmadi | Supermium manzil qatoridagi mikrofon belgisidan ruxsat bering yoki «Ovozni yoqish» ni qayta bosing. |
| Ovoz tanish internetga ulanmadi | Internetni tekshiring; Web Speech API internet xizmatidan foydalanadi. Matndan yozish ishlaydi. |
| Buyruq bilan dastur ochilmadi | `SWER-AI-Ornatish.bat` ni bir marta ishga tushirganingizni tekshiring. Brauzer «Open SWER-AI?» so'rasa, ruxsat bering. |
| Chrome/Supermium topilmadi | Dastur boshqa papkada bo'lsa, `open_app.vbs` dagi `FindBrowser` yo'llariga qo'shing yoki Python variantini ishlating. |
| `tkinter topilmadi` | Python 3.4.4 ni to'liq o'rnating (Tcl/Tk bilan). |
| Python variantida ovoz tanilmaydi | Bu normal: Python 3.4 da nutqni tanish yo'q. Ovoz uchun `SWER-AI.html` ishlating. |
