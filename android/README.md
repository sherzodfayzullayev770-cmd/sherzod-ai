# SWER-AI Android

SWER-AI — Sherzod tomonidan yaratilgan Android ilova. Gemini AI asosida ishlaydi.

## Versiya 1.8

- Har bir model so'roviga qat'iy vaqt chegarasi: ulanish 8s, javob 15s, jami 45s.
- 503/429/500/502/504, timeout yoki uzilgan oqim bo'lsa darhol keyingi modelga o'tish.
- Zaxira ro'yxatidagi hamma model navbatma-navbat tez sinaladi, jami kutish 45s dan oshmaydi.
- Model so'rov yuborishdan oldin kalit tekshiriladi; kalit bo'lmasa "API kalit kiritilmagan".
- Tarmoq yo'q bo'lsa "Internet yo'q".
- Javob 3 soniyadan ko'p kelsa "javob kutilmoqda... (model: ...)" holat yozuvi.
- Xato bo'lsa HTTP kodi va model nomi ko'rsatiladi.
- 1.7 dagi model tanlash tartibi, TTS 429 fallback, ovoz tanlash, ilova ochish, ob-havo, kod bloklari saqlangan.

## Build

```bash
cd android
./gradlew assembleDebug
```
