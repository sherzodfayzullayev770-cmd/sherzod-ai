
import streamlit as st
import streamlit.components.v1 as components
from streamlit_mic_recorder import speech_to_text
from PIL import Image, ImageOps
import pytesseract
import json
import os
import re
from datetime import datetime

# =====================================
# SWER.AI 1.0 SMART EDITION
# Creator: Fayzullayev Sherzodbek
# No OpenAI API
# =====================================

st.set_page_config(
    page_title="SWER.AI",
    page_icon="⚡",
    layout="wide"
)

MEMORY_FILE = "swer_memory.json"
HISTORY_FILE = "swer_history.json"

# =====================================
# DESIGN
# =====================================

st.markdown("""
<style>
.stApp {
    background: #080a0e;
    color: #e5e7eb;
}
h1, h2, h3 {
    color: #c4cbd5 !important;
}
.stChatMessage {
    background: #151a22;
    border: 1px solid #303844;
    border-radius: 15px;
    padding: 12px;
}
.stButton button {
    background: #222a35;
    color: white;
    border: 1px solid #64748b;
    border-radius: 12px;
}
.stButton button:hover {
    background: #384454;
    color: white;
}
</style>
""", unsafe_allow_html=True)

# =====================================
# SESSION
# =====================================

if "messages" not in st.session_state:
    st.session_state.messages = []

if "memory" not in st.session_state:
    try:
        with open(MEMORY_FILE, "r", encoding="utf-8") as f:
            st.session_state.memory = json.load(f)
    except Exception:
        st.session_state.memory = []

if "last_voice" not in st.session_state:
    st.session_state.last_voice = ""

# =====================================
# MEMORY SYSTEM
# =====================================

def save_memory():
    try:
        with open(MEMORY_FILE, "w", encoding="utf-8") as f:
            json.dump(
                st.session_state.memory,
                f,
                ensure_ascii=False,
                indent=2
            )
    except Exception:
        pass


def add_memory(value):
    value = value.strip()
    if value and value not in st.session_state.memory:
        st.session_state.memory.append(value)
        save_memory()
        return True
    return False


def load_history():
    try:
        with open(HISTORY_FILE, "r", encoding="utf-8") as f:
            data = json.load(f)
            if isinstance(data, list):
                return data
    except Exception:
        pass
    return []


def save_history():
    try:
        with open(HISTORY_FILE, "w", encoding="utf-8") as f:
            json.dump(
                st.session_state.messages,
                f,
                ensure_ascii=False,
                indent=2
            )
    except Exception:
        pass


# =====================================
# THINKING ENGINE
# =====================================

def smart_answer(question):
    q = question.lower().strip()

    if not q:
        return "Savolingizni yozing."

    if any(x in q for x in [
        "salom", "assalomu alaykum", "hello", "привет"
    ]):
        return "Va alaykum assalom! Men SWER.AI. Sizga qanday yordam bera olaman?"

    if "sen kimsan" in q or "isming nima" in q:
        return "Men SWER.AI, Fayzullayev Sherzodbek yaratgan sun'iy intellekt yordamchisiman."

    if "creator" in q or "kim yaratgan" in q:
        return "Meni Fayzullayev Sherzodbek yaratgan."

    if "vaqt" in q or "soat" in q:
        return "Hozirgi vaqt: " + datetime.now().strftime("%H:%M:%S")

    if "sana" in q or "bugun qaysi kun" in q:
        return "Bugungi sana: " + datetime.now().strftime("%d.%m.%Y")

    if "xotira" in q or "eslaysanmi" in q:
        if st.session_state.memory:
            return "Xotiramdagi ma'lumotlar:\n" + "\n".join(
                "- " + x for x in st.session_state.memory
            )
        return "Hozircha xotiram bo'sh."

    if "rahmat" in q:
        return "Marhamat! Yana yordam kerak bo'lsa, bemalol so'rang."

    if "nima qila olasan" in q:
        return (
            "Men quyidagilarda yordam bera olaman:\n"
            "- Suhbatlashish\n"
            "- Oddiy matematik hisoblar\n"
            "- Sana va vaqt\n"
            "- Xotiradagi ma'lumotlar\n"
            "- Rasm ichidagi matnni o'qish\n"
            "- Tarjima va matn bilan ishlash"
        )

    # MATHEMATICS
    if re.fullmatch(r"[0-9+\-*/().\s]+", q):
        try:
            if len(q) < 100:
                result = eval(
                    q,
                    {"__builtins__": {}},
                    {}
                )
                return "Hisob natijasi: " + str(result)
        except Exception:
            pass

    # MEMORY MATCH
    for item in st.session_state.memory:
        if item.lower() in q:
            return "Xotiramdagi ma'lumot: " + item

    # SIMPLE CONVERSATION
    if any(x in q for x in ["yaxshimisan", "qalaysan"]):
        return "Yaxshi, rahmat! Sizga qanday yordam beray?"

    if "kim" in q and "sen" in q:
        return "Men SWER.AI yordamchisiman."

    return (
        "Savolingizni tushundim deb o'ylayman, lekin "
        "hozirgi bilimlar bazamda aniq javob yo'q. "
        "Bu savolga javob berish funksiyasini keyinchalik "
        "rivojlantirishimiz mumkin.\n\n"
        "Savolni boshqacha shaklda berib ko'ring."
    )


# =====================================
# VOICE OUTPUT
# =====================================

def speak(text, language):
    safe_text = json.dumps(text, ensure_ascii=False)
    safe_lang = json.dumps(language)

    html = """
    <script>
    const text = """ + safe_text + """;
    const lang = """ + safe_lang + """;

    if ("speechSynthesis" in window) {
        window.speechSynthesis.cancel();
        const utterance = new SpeechSynthesisUtterance(text);
        utterance.lang = lang;
        utterance.rate = 1;
        utterance.pitch = 1;
        window.speechSynthesis.speak(utterance);
    }
    </script>
    """

    components.html(html, height=0)


# =====================================
# HEADER
# =====================================

st.title("⚡ SWER.AI")
st.caption("Your intelligent AI assistant | Smart Edition 1.0")

st.divider()

# =====================================
# SIDEBAR
# =====================================

with st.sidebar:
    st.title("⚡ SWER.AI")
    st.caption("Black & Silver Edition")

    st.subheader("Settings")

    language = st.selectbox(
        "Ovoz tili",
        ["O'zbek", "Русский", "English"]
    )

    language_codes = {
        "O'zbek": ("uz-UZ", "uz-UZ"),
        "Русский": ("ru-RU", "ru-RU"),
        "English": ("en-US", "en-US")
    }

    st.session_state.voice_lang = language_codes[language][0]

    st.divider()

    st.subheader("🧠 Smart Memory")

    memory_input = st.text_input(
        "Xotiraga saqlash",
        placeholder="Masalan: Mening loyiham SWER.AI"
    )

    if st.button("Saqlash"):
        if add_memory(memory_input):
            st.success("Xotiraga saqlandi!")
        elif memory_input.strip():
            st.info("Bu ma'lumot avval saqlangan.")

    st.write("Saqlangan ma'lumotlar:")

    for i, item in enumerate(st.session_state.memory):
        st.write(f"{i+1}. {item}")

    if st.button("Xotirani tozalash"):
        st.session_state.memory = []
        save_memory()
        st.rerun()

    st.divider()

    if st.button("Suhbatni tozalash"):
        st.session_state.messages = []
        save_history()
        st.rerun()

    st.caption("Creator: Fayzullayev Sherzodbek")


# =====================================
# IMAGE VISION / OCR
# =====================================

st.subheader("👁️ Vision AI")

uploaded_image = st.file_uploader(
    "Rasm yuklang",
    type=["png", "jpg", "jpeg"]
)

if uploaded_image:
    try:
        image = Image.open(uploaded_image)
        image = ImageOps.exif_transpose(image)

        st.image(
            image,
            caption="Yuklangan rasm",
            use_container_width=True
        )

        if st.button("Rasmdagi matnni o'qish"):
            with st.spinner("Rasm tekshirilmoqda..."):
                extracted = pytesseract.image_to_string(
                    image,
                    lang="eng+rus"
                )

            if extracted.strip():
                st.success("Matn topildi:")
                st.text_area(
                    "Rasmdan olingan matn",
                    extracted,
                    height=180
                )
            else:
                st.warning(
                    "Rasmda o'qiladigan matn topilmadi."
                )

    except Exception as e:
        st.error("Rasm xatosi: " + str(e))


# =====================================
# VOICE INPUT
# =====================================

st.subheader("🎤 Voice Assistant")

try:
    voice_text = speech_to_text(
        language=st.session_state.voice_lang,
        start_prompt="🎤 Gapirishni boshlash",
        stop_prompt="⏹️ To'xtatish",
        just_once=True,
        key="swer_voice"
    )
except Exception as e:
    voice_text = None
    st.warning("Mikrofon xatosi: " + str(e))


# =====================================
# CHAT HISTORY
# =====================================

st.subheader("💬 Smart Chat")

for message in st.session_state.messages:
    with st.chat_message(message["role"]):
        st.markdown(message["content"])


# =====================================
# USER INPUT
# =====================================

typed_text = st.chat_input(
    "SWER.AI ga savol bering..."
)

user_text = typed_text or voice_text

if user_text:
    if user_text.strip():

        st.session_state.messages.append({
            "role": "user",
            "content": user_text
        })

        with st.chat_message("user"):
            st.markdown(user_text)

        with st.chat_message("assistant"):
            with st.spinner("SWER.AI javob tayyorlamoqda..."):
                answer = smart_answer(user_text)

            st.markdown(answer)

            st.session_state.messages.append({
                "role": "assistant",
                "content": answer
            })

            save_history()

            speak(
                answer,
                st.session_state.voice_lang
            )

# =====================================
# FOOTER
# =====================================

st.divider()

st.caption(
    "SWER.AI 1.0 | Smart Edition | "
    "Created by Fayzullayev Sherzodbek"
)
