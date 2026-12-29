# SWER-AI — Windows XP uchun ish stoli versiyasi

Bu papkada SWER-AI ning Windows XP da ishlaydigan ikki varianti bor:

| Fayl | Nima qiladi | XP da qanchalik oson |
|---|---|---|
| `SWER-AI.html` | Bitta HTML fayl. Supermium brauzerida ochiladi. | **Eng oson (tavsiya etiladi)** |
| `swer_ai.py` + `swer_ui.py` + `SWER-AI.bat` | Python 3.4.4 da ishlaydigan oyna (tkinter). | Python o'rnatish kerak |

Ikkalasi ham bir xil ishlaydi: o'zbek tilida qorong'i interfeys, chat, ism so'rash,
Gemini va Groq API kalitlarini sozlamalarda saqlash, biri ishlamasa ikkinchisiga o'tish.

## Qaysi birini tanlash kerak?

**Supermium brauzerida `SWER-AI.html` ni ochish XP da eng ishonchli usul.**
Sababi: Supermium o'zining zamonaviy shifrlash (TLS) kutubxonasi bilan keladi.
XP dagi Python 3.4.4 esa eski OpenSSL bilan keladi. Ba'zi serverlar eski TLS ni
qabul qilmaydi va HTTPS ulanish xato beradi. Shuning uchun avval HTML variantini sinab ko'ring.
Agar Python oynasi kerak bo'lsa, `swer_ai.py` ni ishlating: unda sertifikat tekshiruvi
o'chirilgan va Gemini ishlamasa Groq ga avtomatik o'tadi. HTTPS baribir ishlamasa,
HTML variantiga qayting.

---

## 1-usul: HTML variant (tavsiya etiladi, Python shart emas)

1. `SWER-AI.html` faylini XP kompyuteriga ko'chiring, masalan: `C:\SWER-AI\SWER-AI.html`.
2. Supermium brauzerini oching.
3. `SWER-AI.html` faylini brauzer oynasiga sudrab tashlang yoki ustiga ikki marta bosing
   (agar boshqa brauzer ochilsa: Supermium → **File → Open File** → faylni tanlang).
4. Ilova birinchi marta ismingizni so'raydi. Ismingizni yozib, **Davom etish** ni bosing.
5. **Sozlamalar** tugmasini bosing. Kamida bitta API kalit kiriting va **Saqlash** ni bosing:
   - **Gemini API kaliti** — https://aistudio.google.com/app/apikey (Google hisobi bilan bepul olinadi)
   - **Groq API kaliti** — https://console.groq.com/keys (bepul paket bor, juda tez)
6. Endi chat oynasiga savol yozib, **Enter** yoki **Yuborish** ni bosing.

Kalitlar brauzer ichida (localStorage) saqlanadi. Faylni boshqa joyga ko'chirsangiz ham qoladi.
Brauzer keshi tozalansa, kalitlarni qayta kiritasiz.

---

## 2-usul: Python oynasi (Python 3.4.4)

### Qadam 1. Python 3.4.4 ni yuklab olish va o'rnatish

Python 3.4.4 — Windows XP ni qo'llab-quvvatlaydigan oxirgi Python versiyasi.
XP da **Service Pack 3** o'rnatilgan bo'lishi kerak.

1. Brauzerda oching: https://www.python.org/downloads/release/python-344/
2. Sahifaning pastidan **Windows x86 MSI installer** (`python-3.4.4.msi`) faylini yuklab oling.
   (XP 32-bit bo'lgani uchun x86 kerak.)
3. Yuklab olingan faylni ikki marta bosib o'rnating. O'rnatish joyini o'zgartirmasangiz,
   Python `C:\Python34\` papkasiga o'rnatiladi.
4. O'rnatish tugagach, **Start → Run** oynasida `cmd` yozib, Enter bosing va tekshiring:

   ```
   C:\Python34\python.exe --version
   ```

   `Python 3.4.4` degan javob chiqishi kerak.

> Agar kompyuterda boshqa Python o'rnatilgan bo'lsa, `python` buyrug'i boshqa versiyani
> ochishi mumkin. Shunda `SWER-AI.bat` fayli avval `python swer_ai.py` ni sinaydi,
> keyin `C:\Python34\python.exe` ni ishga tushiradi. Python boshqa papkaga o'rnatilgan
> bo'lsa, `.bat` fayldagi yo'lni o'zgartiring.

### Qadam 2. Fayllarni qo'yish

Yangi papka yarating, masalan `C:\SWER-AI\`, va shu papkaga quyidagi fayllarni ko'chiring:

```
C:\SWER-AI\
├── swer_ai.py      <- asosiy dastur (API va sozlamalar)
├── swer_ui.py      <- oyna (tkinter interfeysi)
├── SWER-AI.bat     <- ishga tushirish fayli
├── SWER-AI.html    <- brauzer varianti (zaxira)
└── README.md       <- shu yo'riqnoma
```

`swer_ai.py` va `swer_ui.py` ikkalasi bitta papkada turishi shart.

### Qadam 3. Ishga tushirish

1. `SWER-AI.bat` faylini ikki marta bosing.
   Yoki `cmd` oynasida:

   ```
   cd C:\SWER-AI
   C:\Python34\python.exe swer_ai.py
   ```

2. Ilova ismingizni so'raydi. Ismingizni yozib, **Davom etish** ni bosing.
3. **Sozlamalar** tugmasini bosing. Gemini yoki Groq kalitini kiriting va **Saqlash** ni bosing.
   Ikkala kalitni kiritsangiz yaxshi: biri ishlamasa yoki limit tugasa, ilova ikkinchisiga o'tadi.
4. Chat oynasiga savol yozib, **Enter** ni bosing.

Sozlamalar `swer_ai_config.json` faylida, `swer_ai.py` yonida saqlanadi
(papka yozishga yopiq bo'lsa — foydalanuvchi papkasida). Bu faylni boshqa odamga
yubormang: unda API kalitlaringiz bor.

---

## API kalitlarini olish

- **Gemini:** https://aistudio.google.com/app/apikey → **Create API key** → kalitni nusxalang.
  Kalit `AIza...` bilan boshlanadi.
- **Groq:** https://console.groq.com/keys → **Create API Key** → kalitni nusxalang.
  Kalit `gsk_...` bilan boshlanadi.

Kalitlar maxfiy. Ularni hech kimga bermang va GitHub ga yuklamang.

Model nomlari maydonlarini bo'sh qoldiring — ilova mos modelni o'zi tanlaydi.
Agar ma'lum model kerak bo'lsa, masalan Gemini uchun `gemini-2.5-flash`,
Groq uchun `llama-3.3-70b-versatile` yozish mumkin.

## Muammolar va yechimlar

| Muammo | Yechim |
|---|---|
| `python` topilmadi | Python 3.4.4 ni o'rnating yoki `C:\Python34\python.exe swer_ai.py` buyrug'ini ishlating. |
| XP da HTTPS/SSL xatosi | Supermium brauzerida `SWER-AI.html` ni oching. |
| «API kalit noto'g'ri» | Kalitni qaytadan nusxalang, ortiqcha bo'sh joy yo'qligini tekshiring. |
| «API limiti tugadi» | Birozdan so'ng qayta yuboring yoki ikkinchi provayder kalitini kiriting. |
| Javob uzoq kelmoqda | Internetni tekshiring, qayta yuboring. |
| `tkinter topilmadi` | Python 3.4.4 ni to'liq o'rnating (Tcl/Tk bilan). |
| HTML variantda xato | `SWER-AI.html` ni Supermium da ochganingizni tekshiring. Boshqa eski brauzer mos kelmasligi mumkin. |
