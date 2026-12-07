
import streamlit as st
import os
from openai import OpenAI

st.set_page_config(
    page_title="SWER.AI",
    page_icon="⚡",
    layout="wide"
)

st.markdown("""
<style>
.stApp {
    background: #080a0e;
    color: #e5e7eb;
}
h1, h2, h3 {
    color: #c0c7d1;
}
.stChatMessage {
    background: #151a22;
    border: 1px solid #303844;
    border-radius: 15px;
}
button {
    border-radius: 12px !important;
}
</style>
""", unsafe_allow_html=True)

st.title("⚡ SWER.AI")
st.caption("Your intelligent AI assistant")

api_key = st.secrets.get(
    "OPENAI_API_KEY",
    os.getenv("OPENAI_API_KEY", "")
)

if not api_key:
    st.error("OPENAI_API_KEY sozlanmagan.")
    st.stop()

client = OpenAI(api_key=api_key)

if "messages" not in st.session_state:
    st.session_state.messages = []

if "system_prompt" not in st.session_state:
    st.session_state.system_prompt = (
        "You are SWER.AI, a helpful, intelligent assistant. "
        "Think carefully, reason logically, answer accurately. "
        "Speak naturally and respond in the user's language."
    )

for message in st.session_state.messages:
    with st.chat_message(message["role"]):
        st.markdown(message["content"])

prompt = st.chat_input("SWER.AI ga savol bering...")

if prompt:
    st.session_state.messages.append({
        "role": "user",
        "content": prompt
    })

    with st.chat_message("user"):
        st.markdown(prompt)

    with st.chat_message("assistant"):
        try:
            with st.spinner("SWER.AI o'ylayapti..."):
                response = client.chat.completions.create(
                    model="gpt-4o-mini",
                    messages=[
                        {
                            "role": "system",
                            "content": st.session_state.system_prompt
                        }
                    ] + st.session_state.messages,
                    temperature=0.7
                )

                answer = response.choices[0].message.content
                st.markdown(answer)

                st.session_state.messages.append({
                    "role": "assistant",
                    "content": answer
                })

        except Exception as e:
            st.error("Xatolik: " + str(e))

if st.sidebar.button("Suhbatni tozalash"):
    st.session_state.messages = []
    st.rerun()

st.sidebar.title("SWER.AI")
st.sidebar.caption("Version 1.0")
st.sidebar.write("Black & Silver Edition")
