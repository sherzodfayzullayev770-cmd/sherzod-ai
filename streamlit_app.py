
import streamlit as st
import sqlite3
from datetime import datetime

st.set_page_config(
    page_title="SWER SOCIAL",
    page_icon="⚡",
    layout="wide"
)

DB = "swer_social.db"

# DATABASE
def connect():
    return sqlite3.connect(DB)

def init_db():
    with connect() as db:
        db.execute("""
        CREATE TABLE IF NOT EXISTS posts (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            username TEXT NOT NULL,
            content TEXT NOT NULL,
            created TEXT NOT NULL
        )
        """)
        db.execute("""
        CREATE TABLE IF NOT EXISTS likes (
            post_id INTEGER,
            username TEXT,
            UNIQUE(post_id, username)
        )
        """)
        db.execute("""
        CREATE TABLE IF NOT EXISTS comments (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            post_id INTEGER,
            username TEXT,
            content TEXT,
            created TEXT
        )
        """)
        db.commit()

init_db()

def get_posts(search=""):
    with connect() as db:
        return db.execute("""
        SELECT p.id, p.username, p.content, p.created,
        (SELECT COUNT(*) FROM likes l WHERE l.post_id=p.id),
        (SELECT COUNT(*) FROM comments c WHERE c.post_id=p.id)
        FROM posts p
        WHERE p.content LIKE ? OR p.username LIKE ?
        ORDER BY p.id DESC
        """, (f"%{search}%", f"%{search}%")).fetchall()

def add_post(username, content):
    with connect() as db:
        db.execute(
            "INSERT INTO posts(username,content,created) VALUES(?,?,?)",
            (username, content, datetime.now().strftime("%d.%m.%Y %H:%M"))
        )
        db.commit()

def delete_post(post_id, username):
    with connect() as db:
        db.execute(
            "DELETE FROM posts WHERE id=? AND username=?",
            (post_id, username)
        )
        db.execute("DELETE FROM likes WHERE post_id=?", (post_id,))
        db.execute("DELETE FROM comments WHERE post_id=?", (post_id,))
        db.commit()

def toggle_like(post_id, username):
    with connect() as db:
        cur = db.execute(
            "SELECT 1 FROM likes WHERE post_id=? AND username=?",
            (post_id, username)
        )
        if cur.fetchone():
            db.execute(
                "DELETE FROM likes WHERE post_id=? AND username=?",
                (post_id, username)
            )
        else:
            db.execute(
                "INSERT OR IGNORE INTO likes VALUES(?,?)",
                (post_id, username)
            )
        db.commit()

def liked(post_id, username):
    with connect() as db:
        return db.execute(
            "SELECT 1 FROM likes WHERE post_id=? AND username=?",
            (post_id, username)
        ).fetchone() is not None

def add_comment(post_id, username, content):
    with connect() as db:
        db.execute("""
        INSERT INTO comments(post_id,username,content,created)
        VALUES(?,?,?,?)
        """, (
            post_id,
            username,
            content,
            datetime.now().strftime("%d.%m.%Y %H:%M")
        ))
        db.commit()

def get_comments(post_id):
    with connect() as db:
        return db.execute("""
        SELECT username, content, created
        FROM comments
        WHERE post_id=?
        ORDER BY id DESC
        """, (post_id,)).fetchall()


# DESIGN
st.markdown("""
<style>
.stApp {
    background: #08090c;
    color: white;
}
section[data-testid="stSidebar"] {
    background: #111318;
}
h1,h2,h3,p,label {
    color: #f5f5f5 !important;
}
.post-card {
    background: #151820;
    border: 1px solid #343943;
    border-radius: 15px;
    padding: 18px;
    margin: 12px 0;
}
.brand {
    font-size: 38px;
    font-weight: 900;
    color: #eeeeee;
    letter-spacing: 2px;
}
.sub {
    color: #9ca3af;
}
.stButton button {
    border-radius: 10px;
    border: 1px solid #555;
    background: #20242c;
    color: white;
}
.stButton button:hover {
    border-color: white;
    color: white;
}
</style>
""", unsafe_allow_html=True)


# SESSION
if "username" not in st.session_state:
    st.session_state.username = ""

if not st.session_state.username:
    st.markdown('<div class="brand">⚡ SWER SOCIAL</div>',
                unsafe_allow_html=True)
    st.caption("Your social world")

    st.subheader("Xush kelibsiz!")
    name = st.text_input("Foydalanuvchi nomi", max_chars=25)

    if st.button("Kirish", use_container_width=True):
        clean_name = name.strip()
        if len(clean_name) >= 2:
            st.session_state.username = clean_name
            st.rerun()
        else:
            st.warning("Kamida 2 ta belgi yozing.")

    st.stop()


# SIDEBAR
with st.sidebar:
    st.markdown("## ⚡ SWER SOCIAL")
    st.write("👤 " + st.session_state.username)
    st.divider()
    st.write("🌍 Ijtimoiy tarmoq")
    st.write("📝 Postlar")
    st.write("❤️ Like")
    st.write("💬 Izohlar")

    if st.button("Chiqish", use_container_width=True):
        st.session_state.username = ""
        st.rerun()


# HEADER
st.markdown('<div class="brand">⚡ SWER SOCIAL</div>',
            unsafe_allow_html=True)
st.markdown('<div class="sub">Connect. Share. Discover.</div>',
            unsafe_allow_html=True)

st.divider()

# CREATE POST
st.subheader("📝 Yangi post")

with st.form("new_post", clear_on_submit=True):
    content = st.text_area(
        "Nima haqida yozmoqchisiz?",
        max_chars=2000,
        placeholder="Fikringizni yozing..."
    )
    submitted = st.form_submit_button(
        "🚀 Post joylash",
        use_container_width=True
    )

    if submitted:
        if content.strip():
            add_post(st.session_state.username, content.strip())
            st.success("Postingiz joylandi!")
            st.rerun()
        else:
            st.warning("Post matnini kiriting.")


st.divider()

# SEARCH
st.subheader("🌍 Yangiliklar lentasi")
search = st.text_input("🔎 Post yoki foydalanuvchini qidirish")

posts = get_posts(search.strip())

st.caption(f"Jami postlar: {len(posts)}")

if not posts:
    st.info("Hozircha post yo'q.")

# POST LIST
for post in posts:
    post_id, username, content, created, likes, comments = post

    with st.container(border=True):
        st.markdown(f"**👤 {username}**")
        st.caption("🕒 " + created)

        st.markdown(content)

        st.caption(f"❤️ {likes}   |   💬 {comments}")

        col1, col2 = st.columns(2)

        with col1:
            like_label = (
                "❤️ Like" if not liked(post_id, st.session_state.username)
                else "💔 Like bekor qilish"
            )
            if st.button(like_label, key=f"like_{post_id}"):
                toggle_like(post_id, st.session_state.username)
                st.rerun()

        with col2:
            if username == st.session_state.username:
                if st.button("🗑 O'chirish", key=f"delete_{post_id}"):
                    delete_post(post_id, st.session_state.username)
                    st.rerun()

        with st.expander(f"💬 Izohlar ({comments})"):
            for comment in get_comments(post_id):
                st.markdown(f"**{comment[0]}:** {comment[1]}")
                st.caption(comment[2])

            with st.form(f"comment_{post_id}", clear_on_submit=True):
                comment_text = st.text_input(
                    "Izoh yozing",
                    max_chars=500
                )
                send = st.form_submit_button("Yuborish")

                if send:
                    if comment_text.strip():
                        add_comment(
                            post_id,
                            st.session_state.username,
                            comment_text.strip()
                        )
                        st.rerun()

st.divider()
st.caption("⚡ SWER SOCIAL | Created by SWER")
    
