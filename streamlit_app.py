
import streamlit as st
import json
import os
from datetime import datetime

st.set_page_config(
    page_title="SWER SOCIAL",
    page_icon="⚡",
    layout="wide"
)

FILE = "posts.json"

def load_posts():
    if os.path.exists(FILE):
        try:
            with open(FILE, "r", encoding="utf-8") as f:
                return json.load(f)
        except:
            return []
    return []

def save_posts(posts):
    with open(FILE, "w", encoding="utf-8") as f:
        json.dump(posts, f, ensure_ascii=False, indent=2)

st.markdown("""
<style>
.stApp {
    background: #080808;
    color: white;
}
h1, h2, h3, p, label {
    color: white !important;
}
.post {
    background: #171717;
    border: 1px solid #383838;
    padding: 18px;
    border-radius: 15px;
    margin: 12px 0;
}
.stButton button {
    background: #292929;
    color: white;
    border-radius: 10px;
}
</style>
""", unsafe_allow_html=True)

st.title("⚡ SWER SOCIAL")
st.caption("Your social world")

if "username" not in st.session_state:
    st.session_state.username = ""

if not st.session_state.username:
    st.subheader("SWER SOCIAL'ga xush kelibsiz")
    name = st.text_input("Ismingizni kiriting")
    if st.button("Kirish"):
        if name.strip():
            st.session_state.username = name.strip()
            st.rerun()
else:
    st.write(f"👤 {st.session_state.username}")
    posts = load_posts()

    st.subheader("📝 Yangi post")
    content = st.text_area("Nima haqida yozmoqchisiz?")

    if st.button("Post joylash"):
        if content.strip():
            posts.insert(0, {
                "user": st.session_state.username,
                "content": content.strip(),
                "date": datetime.now().strftime("%d.%m.%Y %H:%M")
            })
            save_posts(posts)
            st.success("Post joylandi!")
            st.rerun()

    st.divider()
    st.subheader("🌍 Yangiliklar lentasi")

    if not posts:
        st.info("Hali postlar yo'q. Birinchi postni siz joylang!")

    for post in posts:
        st.markdown(
            f"""
            <div class="post">
                <b>👤 {post['user']}</b><br>
                <small>{post['date']}</small>
                <p>{post['content']}</p>
            </div>
            """,
            unsafe_allow_html=True
        )

    if st.button("Chiqish"):
        st.session_state.username = ""
        st.rerun()
    
