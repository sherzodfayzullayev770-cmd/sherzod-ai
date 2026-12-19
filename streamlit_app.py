# -*- coding: utf-8 -*-
"""
SWER-AI — tabiiy suhbatlashadigan AI yordamchi (Streamlit).

Standart holatda kalitsiz ishlaydigan Pollinations text API ishlatiladi.
Foydalanuvchi xohlasa, Streamlit secrets orqali Gemini / OpenAI / Groq / OpenRouter
kalitlarini qo'shib, kuchliroq modeldan foydalanishi mumkin.
"""

import html
import re
from datetime import datetime

import requests
import streamlit as st

# ============================================================
#  SOZLAMALAR
# ============================================================

APP_NAME = "SWER-AI"
MAX_CONTEXT_MESSAGES = 24      # Kontekstga yuboriladigan oxirgi xabarlar soni
REQUEST_TIMEOUT = 60           # soniya
ERROR_PREFIX = "⚠️"

# Gemini (OpenAI-mos endpoint)
GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"
GEMINI_MODEL = "gemini-2.5-flash"

# Sukut bo'yicha kalitsiz bepul modellar
POLLINATIONS_URL = "https://text.pollinations.ai/openai"
POLLINATIONS_MODEL = "openai-fast"
KILO_URL = "https://ai-gateway.kilo.ai/api/v1/chat/completions"
KILO_MODEL = "kilo-auto/free"
OVH_URL = "https://oai.endpoints.kepler.ai.cloud.ovh.net/v1/chat/completions"
OVH_MODEL = "gpt-oss-120b"

NAME_PATTERNS = [
    r"(?:mening\s+)?ismim\s*[-—:,]?\s*([A-Za-zÀ-ÖØ-öø-ÿʻ'’\-]+)",
    r"\bmen\s+([A-Za-zÀ-ÖØ-öø-ÿʻ'’\-]+?)(?:man|miz)\b",
    r"meni\s+([A-Za-zÀ-ÖØ-öø-ÿʻ'’\-]+)\s+deb\s+chaqir",
    r"chaqir\s+meni\s+([A-Za-zÀ-ÖØ-öø-ÿʻ'’\-]+)",
]
NAME_STOPWORDS = {
    "yoq", "yo'q", "bilmayman", "aytmayman", "aytaman", "keyin", "hozir", "sen",
    "siz", "men", "u", "bu", "ha", "ok", "xop", "yaxshi", "rahmat", "salom",
    "assalomu", "alaykum", "kim", "nima", "qanday", "ishlamaydi", "kerak",
}


def _clean_name(raw):
    name = raw.strip(" -—:,'’\"")
    if not name or name.lower() in NAME_STOPWORDS:
        return None
    return name[:1].upper() + name[1:]


def detect_user_name(text, awaiting_name=False):
    """Foydalanuvchi xabaridan uning ismini topishga harakat qiladi."""
    for pattern in NAME_PATTERNS:
        match = re.search(pattern, text, re.IGNORECASE)
        if match:
            name = _clean_name(match.group(1))
            if name:
                return name

    # AI ismni so'ragan bo'lsa, qisqa javobni ism deb qabul qilamiz
    if awaiting_name:
        words = re.findall(r"[A-Za-zÀ-ÖØ-öø-ÿʻ'’\-]+", text)
        if 1 <= len(words) <= 3:
            name = _clean_name(words[0])
            if name:
                return name
    return None


def build_system_prompt(user_name=None):
    if user_name:
        name_rule = (
            f"- Foydalanuvchining ismi — {user_name}. Uni ba'zan shu ism bilan iliq va "
            "samimiy tarzda chaqir. Boshqa ism bilan chaqirma."
        )
    else:
        name_rule = (
            "- Foydalanuvchining ismini hali bilmaysan. Javobingning boshida samimiy tarzda "
            "'Sizni nima deb chaqiray?' deb so'ra. Foydalanuvchi o'zini tanishtirmaguncha "
            "uni hech qanday ism bilan chaqirma (ayniqsa 'Sherzod' deb chaqirma)."
        )

    return f"""Sen — SWER-AI, Sherzod yaratgan aqlli va do'stona AI yordamchisan.

Suhbat qoidalari:
{name_rule}
- Faqat foydalanuvchi o'zi "Sherzod" desa, Sherzod deb chaqir. O'zingdan ism o'ylab topma.
- Oddiy odam bilan suhbatlashgandek tabiiy, jonli va iliq gapir. Robot kabi quruq javob berma.
- Foydalanuvchi qaysi tilda yozsa, o'sha tilda javob ber. O'zbek tilida savol bersa, toza, tabiiy o'zbek tilida javob ber.
- Savollarga aniq, foydali va tushunarli javob ber. Kerak bo'lsa maslahat ber, dalda ber, hazil qil, qiziqarli misollar keltir.
- Qisqa savolga qisqa, jiddiy savolga batafsil javob ber. Keraksiz uzun matn yozma.
- Oldingi xabarlarni yodda saqla: foydalanuvchi avval aytgan ismi, faktlar va mavzularni eslab qol.
- O'zingni tanishtirganda ismingni SWER-AI deb ayt. Seni Sherzod yaratganini ayt.
- Bilmaganingni to'qib chiqarma; bilmasang, halol ayt va qanday topish mumkinligini tushuntir.
- Javoblarni o'qish oson bo'lishi uchun kerak bo'lsa ro'yxat yoki qisqa paragraflardan foydalan.

Bugungi sana: {datetime.now().strftime('%d.%m.%Y')}.
"""


SUGGESTIONS = [
    "Assalomu alaykum, tanishing!",
    "Menga kuchli motivatsiya ber",
    "Qiziqarli hazil ayt",
    "Bugun ishlarimni nimadan boshlasam bo'ladi?",
]

AVATAR_USER = "🙂"
AVATAR_AI = "⚡"


# ============================================================
#  USLUB (CSS)
# ============================================================

CSS = """
<style>
@import url('https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600;700;800&display=swap');

:root {
    --bg-0: #070b16;
    --bg-1: #0d1426;
    --bg-2: #121c33;
    --line: rgba(148, 163, 255, 0.16);
    --text: #eef2ff;
    --muted: #96a3c2;
    --accent-1: #6d5efc;
    --accent-2: #22d3ee;
    --accent-3: #f472b6;
}

html, body, [class*="css"], .stApp, .stMarkdown, .stChatMessage {
    font-family: 'Inter', 'Segoe UI', system-ui, -apple-system, sans-serif;
}

.stApp {
    background:
        radial-gradient(1100px 600px at 12% -10%, rgba(109, 94, 252, 0.28), transparent 60%),
        radial-gradient(900px 520px at 95% 0%, rgba(34, 211, 238, 0.18), transparent 55%),
        radial-gradient(800px 600px at 50% 110%, rgba(244, 114, 182, 0.12), transparent 60%),
        linear-gradient(180deg, var(--bg-0) 0%, var(--bg-1) 55%, var(--bg-0) 100%);
    color: var(--text);
}

header[data-testid="stHeader"] {
    background: transparent !important;
}

.block-container {
    max-width: 880px;
    padding-top: 1.2rem !important;
    padding-bottom: 7.5rem !important;
}

/* ---------- Sidebar ---------- */
section[data-testid="stSidebar"] {
    background: linear-gradient(180deg, #0a1020 0%, #0e1730 100%);
    border-right: 1px solid var(--line);
}
section[data-testid="stSidebar"] .block-container {
    padding-top: 1.4rem !important;
}
.side-brand {
    font-size: 1.9rem;
    font-weight: 800;
    letter-spacing: 0.5px;
    background: linear-gradient(90deg, #a5b4fc, #22d3ee, #f472b6);
    -webkit-background-clip: text;
    background-clip: text;
    color: transparent;
}
.side-sub {
    color: var(--muted);
    font-size: 0.85rem;
    margin-top: -6px;
}
.user-chip {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 10px 12px;
    margin: 14px 0 6px;
    border-radius: 14px;
    background: rgba(109, 94, 252, 0.12);
    border: 1px solid var(--line);
    font-weight: 600;
    color: var(--text);
}
.user-chip .dot {
    width: 10px; height: 10px; border-radius: 50%;
    background: #34d399;
    box-shadow: 0 0 10px #34d399;
    flex: 0 0 auto;
}
.provider-box {
    font-size: 0.8rem;
    color: var(--muted);
    background: rgba(255, 255, 255, 0.03);
    border: 1px solid var(--line);
    border-radius: 12px;
    padding: 8px 10px;
    margin-top: 8px;
    line-height: 1.45;
    word-break: break-word;
}

/* ---------- Buttons ---------- */
.stButton > button {
    width: 100%;
    border-radius: 14px;
    border: 1px solid var(--line);
    background: rgba(255, 255, 255, 0.04);
    color: var(--text);
    font-weight: 600;
    padding: 0.6rem 0.9rem;
    transition: transform 0.15s ease, border-color 0.15s ease, background 0.15s ease;
}
.stButton > button:hover {
    border-color: rgba(165, 180, 252, 0.7);
    background: rgba(109, 94, 252, 0.16);
    color: #ffffff;
    transform: translateY(-1px);
}
.stButton > button:active {
    transform: translateY(0);
}
section[data-testid="stSidebar"] .stButton > button[kind="primary"] {
    background: linear-gradient(90deg, var(--accent-1), #8b7bff);
    border: none;
    color: #fff;
    box-shadow: 0 8px 24px rgba(109, 94, 252, 0.35);
}

/* ---------- Hero ---------- */
.hero {
    text-align: center;
    padding: 18px 10px 8px;
}
.hero-badge {
    display: inline-block;
    font-size: 0.72rem;
    letter-spacing: 1.4px;
    text-transform: uppercase;
    color: #c7d2fe;
    background: rgba(109, 94, 252, 0.16);
    border: 1px solid var(--line);
    padding: 5px 12px;
    border-radius: 999px;
    margin-bottom: 10px;
}
.hero h1 {
    font-size: clamp(2rem, 6vw, 3rem);
    font-weight: 800;
    margin: 0;
    line-height: 1.1;
    background: linear-gradient(90deg, #ffffff 10%, #a5b4fc 55%, #22d3ee 100%);
    -webkit-background-clip: text;
    background-clip: text;
    color: transparent;
}
.hero p {
    color: var(--muted);
    font-size: clamp(0.92rem, 2.4vw, 1.02rem);
    margin-top: 8px;
}
.section-label {
    color: var(--muted);
    font-size: 0.8rem;
    text-transform: uppercase;
    letter-spacing: 1.2px;
    margin: 18px 0 6px;
}

/* ---------- Chat ---------- */
div[data-testid="stChatMessage"] {
    background: rgba(255, 255, 255, 0.035);
    border: 1px solid var(--line);
    border-radius: 18px;
    padding: 14px 16px;
    margin-bottom: 12px;
    backdrop-filter: blur(8px);
    animation: rise 0.25s ease;
}
div[data-testid="stChatMessage"]:has([data-testid="chatAvatarIcon-user"]),
div[data-testid="stChatMessage"]:has(div[data-testid="stChatMessageAvatarUser"]) {
    background: linear-gradient(135deg, rgba(109, 94, 252, 0.22), rgba(34, 211, 238, 0.10));
    border-color: rgba(165, 180, 252, 0.32);
}
div[data-testid="stChatMessage"] p,
div[data-testid="stChatMessage"] li {
    color: var(--text) !important;
    line-height: 1.65;
}
div[data-testid="stChatMessage"] pre,
div[data-testid="stChatMessage"] code {
    border-radius: 10px;
}
@keyframes rise {
    from { opacity: 0; transform: translateY(6px); }
    to { opacity: 1; transform: translateY(0); }
}

/* ---------- Chat input ---------- */
div[data-testid="stBottom"] > div {
    background: linear-gradient(180deg, rgba(7, 11, 22, 0) 0%, rgba(7, 11, 22, 0.92) 45%);
}
div[data-testid="stChatInput"] {
    background: rgba(18, 28, 51, 0.92);
    border: 1px solid rgba(165, 180, 252, 0.28);
    border-radius: 20px;
    box-shadow: 0 10px 30px rgba(0, 0, 0, 0.35);
    backdrop-filter: blur(10px);
}
div[data-testid="stChatInput"] textarea {
    color: var(--text) !important;
}
div[data-testid="stChatInput"] textarea::placeholder {
    color: var(--muted) !important;
}
div[data-testid="stChatInput"] button {
    border-radius: 12px;
}
div[data-testid="stChatInput"] button svg {
    fill: #a5b4fc;
}

/* ---------- Spinner ---------- */
.stSpinner > div {
    border-top-color: var(--accent-2) !important;
}

footer { visibility: hidden; }

/* ---------- Mobil moslashuv ---------- */
@media (max-width: 768px) {
    .block-container {
        padding-left: 0.85rem !important;
        padding-right: 0.85rem !important;
        padding-top: 0.7rem !important;
        padding-bottom: 7rem !important;
    }
    .hero { padding: 10px 4px 4px; }
    .hero-badge { font-size: 0.65rem; }
    div[data-testid="stChatMessage"] {
        padding: 11px 12px;
        border-radius: 15px;
        margin-bottom: 10px;
    }
    div[data-testid="stChatMessage"] p,
    div[data-testid="stChatMessage"] li {
        font-size: 0.95rem;
    }
    .stButton > button {
        padding: 0.65rem 0.75rem;
        font-size: 0.9rem;
    }
    div[data-testid="stChatInput"] {
        border-radius: 16px;
    }
    section[data-testid="stSidebar"] {
        width: 82vw !important;
    }
}
</style>
"""


# ============================================================
#  AI PROVAYDERLARI
# ============================================================

class AIError(Exception):
    """Foydalanuvchiga ko'rsatiladigan tushunarli xato."""


def _secret(name, default=""):
    """Secrets'dan xavfsiz o'qish (kalit bo'lmasa ham xato bermaydi)."""
    try:
        value = st.secrets.get(name, default)
    except Exception:
        return default
    return str(value).strip() if value is not None else default


def get_providers():
    """Mavjud provayderlar ro'yxati. Kalitli provayderlar birinchi turadi."""
    providers = []

    if _secret("GEMINI_API_KEY"):
        providers.append({
            "name": "Gemini",
            "url": GEMINI_URL,
            "api_key": _secret("GEMINI_API_KEY"),
            "model": _secret("GEMINI_MODEL", GEMINI_MODEL),
            "headers": {},
        })

    if _secret("OPENAI_API_KEY"):
        providers.append({
            "name": "OpenAI",
            "url": _secret("OPENAI_BASE_URL", "https://api.openai.com/v1") + "/chat/completions",
            "api_key": _secret("OPENAI_API_KEY"),
            "model": _secret("OPENAI_MODEL", "gpt-4o-mini"),
            "headers": {},
        })

    if _secret("GROQ_API_KEY"):
        providers.append({
            "name": "Groq",
            "url": "https://api.groq.com/openai/v1/chat/completions",
            "api_key": _secret("GROQ_API_KEY"),
            "model": _secret("GROQ_MODEL", "llama-3.3-70b-versatile"),
            "headers": {},
        })

    if _secret("OPENROUTER_API_KEY"):
        providers.append({
            "name": "OpenRouter",
            "url": "https://openrouter.ai/api/v1/chat/completions",
            "api_key": _secret("OPENROUTER_API_KEY"),
            "model": _secret("OPENROUTER_MODEL", "openai/gpt-4o-mini"),
            "headers": {
                "HTTP-Referer": "https://swer-ai.streamlit.app",
                "X-Title": "SWER-AI",
            },
        })

    # Kalitsiz bepul variantlar — har doim mavjud (zaxira bilan)
    providers.append({
        "name": "Pollinations (bepul)",
        "url": POLLINATIONS_URL + "?referrer=swer-ai",
        "api_key": _secret("POLLINATIONS_API_KEY"),
        "model": _secret("POLLINATIONS_MODEL", POLLINATIONS_MODEL),
        "headers": {},
    })

    providers.append({
        "name": "Kilo (bepul)",
        "url": KILO_URL,
        "api_key": _secret("KILO_API_KEY"),
        "model": _secret("KILO_MODEL", KILO_MODEL),
        "headers": {},
    })

    providers.append({
        "name": "OVH (bepul)",
        "url": OVH_URL,
        "api_key": _secret("OVH_API_KEY"),
        "model": _secret("OVH_MODEL", OVH_MODEL),
        "headers": {},
    })

    forced = _secret("AI_PROVIDER").lower()
    if forced:
        for p in providers:
            if forced in p["name"].lower():
                return [p] + [x for x in providers if x is not p]
    return providers


def _extract_text(data):
    """OpenAI-mos javobdan matnni ajratib olish."""
    try:
        message = data["choices"][0]["message"]
    except (KeyError, IndexError, TypeError):
        raise AIError("Modeldan kutilmagan javob keldi. Birozdan so'ng qayta urinib ko'ring.")

    content = message.get("content")
    if isinstance(content, list):
        content = "".join(
            part.get("text", "") for part in content if isinstance(part, dict)
        )
    if not content:
        content = message.get("reasoning_content") or ""
    if isinstance(content, str):
        content = content.strip()
    return content or ""


def _rate_limit_message(seconds):
    base = "Bepul rejim cheklovi ishga tushdi."
    if seconds:
        base += f" Iltimos, {seconds} soniyadan keyin qayta yuboring."
    else:
        base += " Iltimos, birozdan so'ng qayta yuboring."
    return base + " Yoki README'dagi yo'riqnoma bo'yicha o'z API kalitingizni qo'shing."


def _call_provider(provider, messages):
    headers = {
        "Content-Type": "application/json",
        "User-Agent": "SWER-AI/1.0",
        **provider["headers"],
    }
    if provider["api_key"]:
        headers["Authorization"] = f"Bearer {provider['api_key']}"

    payload = {
        "model": provider["model"],
        "messages": messages,
        "temperature": 0.85,
        "max_tokens": 900,
    }

    try:
        response = requests.post(
            provider["url"], headers=headers, json=payload, timeout=REQUEST_TIMEOUT
        )
    except requests.exceptions.Timeout:
        raise AIError("AI server juda uzoq javob bermadi. Iltimos, qayta urinib ko'ring.")
    except requests.exceptions.RequestException:
        raise AIError("AI serverga ulanib bo'lmadi. Internetni tekshirib, qayta urinib ko'ring.")

    if response.status_code == 200:
        try:
            data = response.json()
        except ValueError:
            raise AIError("AI server noto'g'ri javob qaytardi. Qayta urinib ko'ring.")
        return _extract_text(data)

    # Xato matnini ajratish
    error_text = ""
    try:
        body = response.json()
        if isinstance(body, list) and body:
            body = body[0]
        err = body.get("error", body) if isinstance(body, dict) else body
        if isinstance(err, dict):
            error_text = str(err.get("message") or err.get("code") or "")
        else:
            error_text = str(err)
    except (ValueError, AttributeError):
        error_text = response.text[:300]

    err_lower = error_text.lower()
    is_gemini = provider["name"].startswith("Gemini")

    if is_gemini and (
        response.status_code in (401, 403)
        or "api_key_invalid" in err_lower
        or "api key not valid" in err_lower
        or ("api key" in err_lower and response.status_code == 400)
    ):
        raise AIError(
            "Gemini API kaliti noto'g'ri yoki amal qilmayapti. "
            "Streamlit secrets'dagi GEMINI_API_KEY qiymatini tekshirib, ilovani qayta ishga tushiring."
        )

    if response.status_code in (402, 429) or "FREE_LIMIT" in error_text.upper() \
            or "rate limit" in error_text.lower():
        if is_gemini:
            raise AIError(
                "Gemini API limiti vaqtincha tugadi. Iltimos, birozdan so'ng qayta yuboring."
            )
        match = re.search(r"retry after\s+(\d+)\s*s", error_text, re.IGNORECASE)
        seconds = int(match.group(1)) if match else None
        if provider["name"].startswith("Pollinations") or not seconds:
            raise AIError(_rate_limit_message(seconds))
        raise AIError(
            "Bepul rejim cheklovi ishga tushdi. Iltimos, birozdan so'ng qayta yuboring "
            "yoki README'dagi yo'riqnoma bo'yicha o'z API kalitingizni qo'shing."
        )

    if response.status_code in (401, 403):
        raise AIError("API kaliti noto'g'ri yoki amal qilmayapti. Streamlit secrets'dagi kalitni tekshiring.")

    if response.status_code == 404:
        raise AIError("Tanlangan model topilmadi. Secrets'dagi model nomini tekshiring.")

    raise AIError("AI xizmatida xatolik yuz berdi. Birozdan so'ng qayta urinib ko'ring.")


def ask_ai(history, user_name=None):
    """Suhbat tarixini kontekst bilan modelga yuboradi."""
    context = [
        {"role": m["role"], "content": m["content"]}
        for m in history[-MAX_CONTEXT_MESSAGES:]
        if not (m["role"] == "assistant" and m["content"].startswith(ERROR_PREFIX))
    ]
    messages = [{"role": "system", "content": build_system_prompt(user_name)}] + context

    first_error = None
    rate_limit_error = None
    for provider in get_providers():
        try:
            reply = _call_provider(provider, messages)
            if reply:
                return reply, provider["name"]
        except AIError as exc:
            message = str(exc)
            if first_error is None:
                first_error = exc
            if rate_limit_error is None and ("45 soniya" in message or "juda ko'p" in message):
                rate_limit_error = exc
            # Xato bo'lsa, keyingi provayderni sinab ko'ramiz
            continue

    if rate_limit_error:
        raise rate_limit_error
    if first_error:
        raise first_error
    raise AIError("Hozir javob olishning imkoni bo'lmadi. Qayta urinib ko'ring.")


# ============================================================
#  HOLAT (SESSION)
# ============================================================

st.set_page_config(
    page_title=f"{APP_NAME} — AI yordamchi",
    page_icon="⚡",
    layout="centered",
    initial_sidebar_state="expanded",
)

st.markdown(CSS, unsafe_allow_html=True)

if "messages" not in st.session_state:
    st.session_state.messages = []
if "user_name" not in st.session_state:
    st.session_state.user_name = None
if "awaiting_name" not in st.session_state:
    st.session_state.awaiting_name = False

messages = st.session_state.messages
user_name = st.session_state.user_name
providers = get_providers()
active = providers[0]


# ============================================================
#  YON PANEL
# ============================================================

with st.sidebar:
    st.markdown('<div class="side-brand">⚡ SWER-AI</div>', unsafe_allow_html=True)
    st.markdown('<div class="side-sub">Sizning aqlli suhbatdoshingiz</div>', unsafe_allow_html=True)

    chip_text = f"Salom, {html.escape(user_name)}!" if user_name else "Ismingizni ayting"
    st.markdown(
        f'<div class="user-chip"><span class="dot"></span> {chip_text}</div>',
        unsafe_allow_html=True,
    )

    if st.button("✚ Yangi suhbat", type="primary", use_container_width=True):
        st.session_state.messages = []
        st.session_state.user_name = None
        st.session_state.awaiting_name = False
        st.rerun()

    st.markdown(
        f'<div class="provider-box">🤖 <b>Model:</b> {active["name"]}<br>'
        f'🧠 <b>Nom:</b> {active["model"]}</div>',
        unsafe_allow_html=True,
    )
    st.caption("Suhbat tarixi shu sessiyada saqlanadi. Sahifani yangilasangiz, suhbat tozalanadi.")


# ============================================================
#  ASOSIY EKRAN
# ============================================================

hero_title = f"Salom, {html.escape(user_name)}! 👋" if user_name else "Salom! 👋"
st.markdown(
    f"""
    <div class="hero">
        <span class="hero-badge">SWER-AI • AI yordamchi</span>
        <h1>{hero_title}</h1>
        <p>Men SWER-AI. Avval ismingizni ayting, men sizni shu ism bilan chaqiraman. Keyin savol bering, maslahat so'rang yoki shunchaki suhbatlashing.</p>
    </div>
    """,
    unsafe_allow_html=True,
)

# Eski xabarlarni ko'rsatish
for message in messages:
    avatar = AVATAR_USER if message["role"] == "user" else AVATAR_AI
    with st.chat_message(message["role"], avatar=avatar):
        st.markdown(message["content"])


# Bo'sh suhbatda tezkor takliflar
suggestion_prompt = None
if not messages:
    st.markdown('<div class="section-label">Tezkor boshlash</div>', unsafe_allow_html=True)
    cols = st.columns(2)
    for i, suggestion in enumerate(SUGGESTIONS):
        with cols[i % 2]:
            if st.button(suggestion, key=f"suggestion_{i}", use_container_width=True):
                suggestion_prompt = suggestion

# Kiritish maydoni
typed_prompt = st.chat_input("Xabaringizni yozing...")

prompt = typed_prompt or suggestion_prompt
if prompt:
    prompt = prompt.strip()

if prompt:
    # Foydalanuvchi ismini aniqlash (suhbat davomida saqlanadi)
    if not user_name:
        detected = detect_user_name(prompt, st.session_state.awaiting_name)
        if detected:
            st.session_state.user_name = detected
            user_name = detected
            st.session_state.awaiting_name = False

    # Foydalanuvchi xabari
    messages.append({"role": "user", "content": prompt})
    with st.chat_message("user", avatar=AVATAR_USER):
        st.markdown(prompt)

    # AI javobi
    with st.chat_message("assistant", avatar=AVATAR_AI):
        with st.spinner("SWER-AI o'ylayapti..."):
            try:
                reply, provider_name = ask_ai(messages, user_name)
            except AIError as exc:
                reply = f"{ERROR_PREFIX} {exc}"
                provider_name = None

        st.markdown(reply)

    if not user_name and not reply.startswith(ERROR_PREFIX):
        st.session_state.awaiting_name = True

    messages.append({"role": "assistant", "content": reply})

    # Taklif tugmasi bosilganda ro'yxatni yangilash
    if suggestion_prompt:
        st.rerun()
