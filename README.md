# ⚡ SWER-AI

**SWER-AI** — Streamlit asosida yaratilgan, o'zbek tilidagi zamonaviy AI chat ilovasi. U oddiy odam bilan suhbatlashgandek tabiiy gaplashadi: savollarga javob beradi, maslahat beradi, hazil qiladi va oldingi xabarlarni eslab qoladi. Foydalanuvchini ilova avval ismini so'raydi ("Sizni nima deb chaqiray?") va keyin suhbat davomida o'sha ism bilan chaqiradi. Faqat foydalanuvchi o'zi "Sherzod" desa, Sherzod deb chaqiradi.

## ✨ Imkoniyatlar

- 💬 Tabiiy va erkin suhbat, savol-javob, maslahat, hazil
- 🧠 Xotira: oldingi xabarlar kontekstda saqlanadi
- 🆕 «Yangi suhbat» tugmasi bilan tarixni tozalash
- 📱 Telefon, planshet va kompyuterga mos zamonaviy dizayn
- 🔑 Kalitsiz ishlaydigan bepul AI (Pollinations + zaxira bepul provayderlar) — hech qanday sozlash shart emas
- 🚀 Xohlasangiz, o'z kalitingizni qo'shib kuchliroq modeldan foydalanish: **Gemini**, **OpenAI**, **Groq**, **OpenRouter**

## 🚀 Ishga tushirish

### 1. Kutubxonalarni o'rnatish

```bash
pip install -r requirements.txt
```

### 2. Ilovani ishga tushirish

```bash
streamlit run streamlit_app.py
```

Brauzerda `http://localhost:8501` manzili ochiladi. Ilova darhol ishlaydi — API kalit shart emas.

## 🔑 O'z API kalitingizni qo'shish (ixtiyoriy)

Sukut bo'yicha ilova **Pollinations** bepul API'sidan foydalanadi (kalit shart emas). Agar Pollinations band bo'lsa yoki bepul cheklov ishga tushsa, ilova avtomatik ravishda boshqa bepul provayderlarni (**Kilo Gateway**, **OVHcloud**) sinab ko'radi. Bepul rejimlarda cheklovlar bor (masalan, Pollinations'da har 45 soniyada 1 ta javob). Agar cheklovsiz va yanada kuchli javoblar kerak bo'lsa, quyidagi xizmatlardan birining kalitini qo'shing.

Mavjud provayderlar tartibi:

1. **Gemini** — `GEMINI_API_KEY` (agar qo'shilsa)
2. **OpenAI** — `OPENAI_API_KEY` (agar qo'shilsa)
3. **Groq** — `GROQ_API_KEY` (agar qo'shilsa)
4. **OpenRouter** — `OPENROUTER_API_KEY` (agar qo'shilsa)
5. **Pollinations** — kalitsiz bepul (asosiy)
6. **Kilo Gateway** — kalitsiz bepul (zaxira)
7. **OVHcloud AI Endpoints** — kalitsiz bepul (zaxira)

### Streamlit Cloud uchun

1. Repozitoriy bilan bog'langan ilovangizni oching: **Manage app → Settings → Secrets**.
2. Quyidagi qatordan **bittasini** qo'shing va saqlang:

```toml
# Gemini (Google AI Studio'dan olinadi)
GEMINI_API_KEY = "AIza..."

# yoki OpenAI
OPENAI_API_KEY = "sk-..."

# yoki Groq (bepul paket bor, juda tez)
GROQ_API_KEY = "gsk_..."

# yoki OpenRouter
OPENROUTER_API_KEY = "sk-or-..."

# yoki Pollinations'ning shaxsiy kaliti (cheklovni olib tashlaydi)
POLLINATIONS_API_KEY = "..."
```

3. Ilovani qayta ishga tushiring (reboot). Yon panelda qaysi model ishlayotgani ko'rinadi.

Ilova kalitli xizmatlardan birortasi topilsa, avtomatik o'shandan foydalanadi: **Gemini → OpenAI → Groq → OpenRouter → Pollinations**.

### Lokal kompyuterda

Loyiha ildizida `.streamlit/secrets.toml` faylini yarating va yuqoridagi qatorlarni yozing:

```toml
GROQ_API_KEY = "gsk_..."
```

> ⚠️ `.streamlit/secrets.toml` faylini hech qachon GitHub'ga yuklamang. Kalitlarni maxfiy saqlang.

### Qo'shimcha sozlamalar (ixtiyoriy)

Secrets'ga quyidagilarni ham yozish mumkin:

```toml
# Qaysi provayderni majburan tanlash: "gemini", "openai", "groq", "openrouter" yoki "pollinations"
AI_PROVIDER = "groq"

# Model nomini almashtirish
GEMINI_MODEL = "gemini-2.5-flash"
OPENAI_MODEL = "gpt-4o-mini"
GROQ_MODEL = "llama-3.3-70b-versatile"
OPENROUTER_MODEL = "openai/gpt-4o-mini"
POLLINATIONS_MODEL = "openai-fast"
KILO_MODEL = "kilo-auto/free"
OVH_MODEL = "gpt-oss-120b"
```

> Bepul provayderlarning model nomlari va cheklovlari vaqt o'tishi bilan o'zgarishi mumkin. Agar bittasi ishlamasa, ilova keyingisini avtomatik sinab ko'radi.

## 📁 Loyiha tuzilishi

```
sherzod-ai/
├── streamlit_app.py   # SWER-AI ilovasining asosiy kodi
├── requirements.txt   # Kerakli kutubxonalar
├── README.md          # Ushbu yo'riqnoma
└── .devcontainer/     # Dev Container sozlamalari (ixtiyoriy)
```

## 🧯 Muammolar va yechimlar

- **«Bepul rejim cheklovi ishga tushdi» xabari chiqsa** — birozdan so'ng qayta yuboring yoki yuqoridagi kabi o'z API kalitingizni qo'shing.
- **API kaliti noto'g'ri deyilsa** — Secrets'dagi kalit nomi va qiymatini tekshiring (Gemini uchun `GEMINI_API_KEY`), so'ng ilovani reboot qiling. Gemini kaliti noto'g'ri bo'lsa, ilova tushunarli xabar ko'rsatadi.
- **Javob uzoq kelsa** — internet aloqasini tekshiring va qayta urinib ko'ring.

## 👤 Muallif

**Sherzod** tomonidan yaratilgan — SWER-AI ⚡
