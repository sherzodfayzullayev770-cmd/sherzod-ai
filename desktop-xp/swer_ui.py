# -*- coding: utf-8 -*-
"""SWER-AI interfeysi (Python 3.4+, tkinter). swer_ai.py tomonidan ishga tushiriladi."""
import sys, threading, queue
try:
    import tkinter as tk
    from tkinter import messagebox
except Exception:
    sys.stderr.write("tkinter topilmadi. Python 3.4.4 ni to'liq o'rnating.\n")
    raise
from swer_ai import (APP_NAME, BG, PANEL, CARD, BORDER, TEXT, MUTED, ACCENT, ACCENT2, ERR,
                     load_config, save_config, get_reply, ApiError, build_system_prompt, MAX_HISTORY)

# --- Interfeys ---
def center(win, parent, w, h):
    try:
        parent.update_idletasks()
        if parent.winfo_width() > 1:
            x = parent.winfo_rootx() + max(0, (parent.winfo_width() - w) // 2)
            y = parent.winfo_rooty() + max(0, (parent.winfo_height() - h) // 2)
        else:
            x = max(0, (win.winfo_screenwidth() - w) // 2)
            y = max(0, (win.winfo_screenheight() - h) // 2)
        win.geometry("%dx%d+%d+%d" % (w, h, x, y))
    except Exception:
        win.geometry("%dx%d" % (w, h))


def make_modal(parent, title, w, h):
    top = tk.Toplevel(parent)
    top.title(title)
    top.configure(bg=BG)
    top.resizable(False, False)
    center(top, parent, w, h)
    body = tk.Frame(top, bg=PANEL, highlightthickness=1, highlightbackground=BORDER)
    body.pack(fill="both", expand=True, padx=14, pady=14)
    top.transient(parent)
    return top, body


def modal_finish(top, parent, focus):
    try:
        top.grab_set()
    except Exception:
        pass
    focus.focus_set()
    parent.wait_window(top)


def label(parent, text, **kw):
    kw.setdefault("bg", PANEL)
    kw.setdefault("fg", TEXT)
    kw.setdefault("font", (FONT, 9))
    return tk.Label(parent, text=text, **kw)


def button(parent, text, cmd, primary=False, **kw):
    opts = {"text": text, "command": cmd, "relief": "flat", "bd": 0, "cursor": "hand2",
            "font": (FONT, 9, "bold" if primary else "normal"), "padx": 12, "pady": 6}
    if primary:
        opts.update(bg=ACCENT, fg="#ffffff", activebackground=ACCENT2, activeforeground="#ffffff")
    else:
        opts.update(bg=CARD, fg=TEXT, activebackground=BORDER, activeforeground=TEXT)
    opts.update(kw)
    return tk.Button(parent, **opts)


def entry(parent, value="", show=""):
    e = tk.Entry(parent, bg=CARD, fg=TEXT, insertbackground=TEXT, relief="flat", highlightthickness=1,
                 highlightbackground=BORDER, highlightcolor=ACCENT, font=(FONT, 10), show=show)
    if value:
        e.insert(0, value)
    return e


def ask_name_dialog(parent):
    top, body = make_modal(parent, APP_NAME, 420, 230)
    res = {"v": None}
    label(body, "Sizni nima deb chaqiray?", font=(FONT, 12, "bold")).pack(pady=(20, 6), padx=20, anchor="w")
    label(body, "Ismingizni kiriting. SWER-AI sizga shu ism bilan murojaat qiladi.", fg=MUTED, font=(FONT, 9),
          wraplength=350, justify="left").pack(padx=20, anchor="w")
    e = entry(body)
    e.configure(font=(FONT, 11))
    e.pack(fill="x", padx=20, pady=(12, 4), ipady=6)
    hint = label(body, "", fg=ERR, font=(FONT, 9))
    hint.pack(padx=20, anchor="w")

    def submit(event=None):
        v = e.get().strip()
        if not v:
            hint.configure(text="Iltimos, ismingizni kiriting.")
            return
        res["v"] = v
        top.destroy()

    def cancel():
        top.destroy()

    button(body, "Davom etish", submit, True, font=(FONT, 10, "bold"), padx=18, pady=8).pack(pady=(10, 14), padx=20, anchor="e")
    e.bind("<Return>", submit)
    top.protocol("WM_DELETE_WINDOW", cancel)
    modal_finish(top, parent, e)
    return res["v"]


def open_settings_dialog(parent, cfg):
    top, body = make_modal(parent, "SWER-AI — Sozlamalar", 520, 470)
    res = {"cfg": None}
    label(body, "SWER-AI sozlamalari", font=(FONT, 12, "bold")).pack(padx=20, pady=(16, 2), anchor="w")
    label(body, "Kamida bitta kalit kiriting. Ikkalasi bo'lsa, biri ishlamasa ikkinchisiga o'tadi.", fg=MUTED,
          font=(FONT, 8), wraplength=460, justify="left").pack(padx=20, anchor="w")

    def add_field(title, value, show=""):
        label(body, title, font=(FONT, 9, "bold")).pack(padx=20, pady=(8, 3), anchor="w")
        e = tk.Entry(body, bg=CARD, fg=TEXT, insertbackground=TEXT, relief="flat", highlightthickness=1,
                     highlightbackground=BORDER, highlightcolor=ACCENT, font=(FONT, 10), show=show)
        if value:
            e.insert(0, value)
        e.pack(fill="x", padx=20, ipady=5)
        return e

    name_e = add_field("Ismingiz", cfg.get("name", ""))
    g_e = add_field("Gemini API kaliti", cfg.get("gemini_key", ""), "*")
    q_e = add_field("Groq API kaliti", cfg.get("groq_key", ""), "*")
    gm_e = add_field("Gemini modeli (bo'sh qoldirsangiz, o'zi tanlaydi)", cfg.get("gemini_model", ""))
    qm_e = add_field("Groq modeli (bo'sh qoldirsangiz, o'zi tanlaydi)", cfg.get("groq_model", ""))
    show_var = tk.IntVar()

    def toggle():
        ch = "*" if show_var.get() == 0 else ""
        g_e.configure(show=ch)
        q_e.configure(show=ch)

    tk.Checkbutton(body, text="Kalitlarni ko'rsatish", variable=show_var, command=toggle, bg=PANEL, fg=MUTED,
                   activebackground=PANEL, activeforeground=TEXT, selectcolor=CARD, highlightthickness=0, bd=0,
                   font=(FONT, 9)).pack(padx=18, pady=(8, 0), anchor="w")
    hint = label(body, "", fg=ERR, font=(FONT, 9))
    hint.pack(padx=20, pady=(4, 0), anchor="w")

    def save(event=None):
        new = {"name": name_e.get().strip(), "gemini_key": g_e.get().strip(), "groq_key": q_e.get().strip(),
               "gemini_model": gm_e.get().strip(), "groq_model": qm_e.get().strip()}
        if not new["name"]:
            hint.configure(text="Ism bo'sh bo'lmasligi kerak.")
            return
        if not new["gemini_key"] and not new["groq_key"]:
            hint.configure(text="Kamida bitta API kalit kiriting (Gemini yoki Groq).")
            return
        res["cfg"] = new
        top.destroy()

    def cancel():
        top.destroy()

    btns = tk.Frame(body, bg=PANEL)
    btns.pack(fill="x", padx=20, pady=(8, 12))
    button(btns, "Bekor qilish", cancel, font=(FONT, 10), padx=14, pady=7).pack(side="right", padx=(8, 0))
    button(btns, "Saqlash", save, True, font=(FONT, 10, "bold"), padx=18, pady=7).pack(side="right")
    top.bind("<Return>", save)
    top.protocol("WM_DELETE_WINDOW", cancel)
    modal_finish(top, parent, name_e)
    return res["cfg"]


class SwerApp(object):
    def __init__(self, root):
        self.root = root
        self.cfg = load_config()
        self.name = self.cfg.get("name", "")
        self.history = []
        self.busy = False
        self.q = queue.Queue()
        root.title(APP_NAME)
        root.configure(bg=BG)
        root.minsize(560, 420)
        center(root, root, 820, 620)
        self.build_ui()
        if not self.name:
            name = ask_name_dialog(root)
            if not name:
                root.destroy()
                return
            self.name = name
            self.cfg["name"] = name
            save_config(self.cfg)
        self.add_message("ai", "Salom, %s! Men SWER-AI — sizning aqlli yordamchingiz. Menga savol bering yoki shunchaki suhbatlashing." % self.name)
        self.root.after(120, self.poll_queue)

    def build_ui(self):
        header = tk.Frame(self.root, bg=PANEL)
        header.pack(fill="x")
        tbox = tk.Frame(header, bg=PANEL)
        tbox.pack(side="left", padx=16, pady=10)
        tk.Label(tbox, text="SWER-AI", bg=PANEL, fg=TEXT, font=(FONT, 14, "bold")).pack(side="left")
        tk.Label(tbox, text="  aqlli yordamchingiz", bg=PANEL, fg=MUTED, font=(FONT, 9)).pack(side="left", pady=(3, 0))
        btns = tk.Frame(header, bg=PANEL)
        btns.pack(side="right", padx=14, pady=8)
        button(btns, "Yangi suhbat", self.new_chat).pack(side="left", padx=(0, 8))
        button(btns, "Sozlamalar", self.open_settings, True).pack(side="left")
        tk.Frame(self.root, bg=BORDER, height=1).pack(fill="x")
        wrap = tk.Frame(self.root, bg=BG)
        wrap.pack(fill="both", expand=True, padx=12, pady=(10, 6))
        self.chat = tk.Text(wrap, bg=BG, fg=TEXT, insertbackground=TEXT, relief="flat", bd=0, highlightthickness=0,
                            wrap="word", font=(FONT, 10), padx=6, pady=6, state="disabled", cursor="arrow")
        scroll = tk.Scrollbar(wrap, command=self.chat.yview, bg=PANEL, troughcolor=BG, activebackground=BORDER,
                              highlightthickness=0, bd=0, relief="flat")
        self.chat.configure(yscrollcommand=scroll.set)
        scroll.pack(side="right", fill="y")
        self.chat.pack(side="left", fill="both", expand=True)
        self.chat.tag_configure("user_label", foreground=MUTED, justify="right", rmargin=6, font=(FONT, 8), spacing1=10, spacing3=2)
        self.chat.tag_configure("user_text", background="#2c3f7a", foreground="#ffffff", justify="right", rmargin=6,
                                lmargin1=90, lmargin2=90, font=(FONT, 10), spacing1=2, spacing3=10)
        self.chat.tag_configure("ai_label", foreground=ACCENT, justify="left", lmargin1=6, lmargin2=6,
                                font=(FONT, 8, "bold"), spacing1=10, spacing3=2)
        self.chat.tag_configure("ai_text", background=CARD, foreground=TEXT, justify="left", lmargin1=6, lmargin2=6,
                                rmargin=60, font=(FONT, 10), spacing1=2, spacing3=10)
        self.chat.tag_configure("error_label", foreground=ERR, justify="left", lmargin1=6, lmargin2=6,
                                font=(FONT, 8, "bold"), spacing1=10, spacing3=2)
        self.chat.tag_configure("error_text", background="#2a1a1d", foreground=ERR, justify="left", lmargin1=6,
                                lmargin2=6, rmargin=60, font=(FONT, 10), spacing1=2, spacing3=10)
        bottom = tk.Frame(self.root, bg=BG)
        bottom.pack(fill="x", padx=12, pady=(0, 10))
        row = tk.Frame(bottom, bg=BG)
        row.pack(fill="x")
        self.entry = tk.Entry(row, bg=CARD, fg=TEXT, insertbackground=TEXT, relief="flat", highlightthickness=1,
                              highlightbackground=BORDER, highlightcolor=ACCENT, font=(FONT, 10))
        self.entry.pack(side="left", fill="x", expand=True, ipady=8, padx=(0, 8))
        self.send_btn = button(row, "Yuborish", self.on_send, True, font=(FONT, 10, "bold"), padx=18, pady=8,
                               disabledforeground="#c7c9d6")
        self.send_btn.pack(side="right")
        self.status = tk.Label(bottom, text="Holat: tayyor", bg=BG, fg=MUTED, font=(FONT, 8), anchor="w")
        self.status.pack(fill="x", pady=(5, 0))
        self.entry.bind("<Return>", self.on_send)
        self.entry.focus_set()

    def add_message(self, kind, text):
        self.chat.configure(state="normal")
        try:
            if kind == "user":
                self.chat.insert("end", "\nSiz\n", "user_label")
                self.chat.insert("end", text, "user_text")
            elif kind == "ai":
                self.chat.insert("end", "\nSWER-AI\n", "ai_label")
                self.chat.insert("end", text, "ai_text")
            else:
                self.chat.insert("end", "\nXato\n", "error_label")
                self.chat.insert("end", text, "error_text")
            self.chat.insert("end", "\n")
            self.chat.see("end")
        finally:
            self.chat.configure(state="disabled")

    def set_busy(self, busy):
        self.busy = busy
        try:
            self.send_btn.configure(state="disabled" if busy else "normal")
        except Exception:
            pass

    def new_chat(self):
        if self.busy:
            return
        self.history = []
        self.chat.configure(state="normal")
        self.chat.delete("1.0", "end")
        self.chat.configure(state="disabled")
        self.add_message("ai", "Yangi suhbat boshlandi. Nima haqida gaplashamiz, %s?" % self.name)
        self.status.configure(text="Holat: tayyor")
        self.entry.focus_set()

    def open_settings(self):
        new_cfg = open_settings_dialog(self.root, self.cfg)
        if new_cfg:
            self.cfg = new_cfg
            self.name = new_cfg["name"]
            ok, info = save_config(self.cfg)
            if ok:
                self.status.configure(text="Sozlamalar saqlandi: %s" % info)
            else:
                messagebox.showerror(APP_NAME, "Sozlamalarni saqlab bo'lmadi:\n%s" % info)
        self.entry.focus_set()

    def on_send(self, event=None):
        text = self.entry.get().strip()
        if not text or self.busy:
            return "break"
        if not (self.cfg.get("gemini_key") or "").strip() and not (self.cfg.get("groq_key") or "").strip():
            self.add_message("error", "API kalit kiritilmagan. «Sozlamalar» tugmasini bosing va Gemini yoki Groq kalitini kiriting.")
            self.open_settings()
            return "break"
        self.entry.delete(0, "end")
        self.add_message("user", text)
        self.history.append({"role": "user", "content": text})
        self.history = self.history[-MAX_HISTORY:]
        self.set_busy(True)
        self.status.configure(text="Holat: SWER-AI yozmoqda...")
        w = threading.Thread(target=self.worker, args=(dict(self.cfg), list(self.history), self.name))
        w.daemon = True
        w.start()
        return "break"

    def worker(self, cfg, history, name):
        try:
            reply, model = get_reply(cfg, build_system_prompt(name), history)
            self.q.put(("ok", reply, model))
        except ApiError as e:
            self.q.put(("err", e.message, ""))
        except Exception as e:
            self.q.put(("err", "Kutilmagan xato yuz berdi: %s" % e, ""))

    def poll_queue(self):
        try:
            while True:
                kind, text, model = self.q.get_nowait()
                if kind == "ok":
                    self.add_message("ai", text)
                    self.history.append({"role": "assistant", "content": text})
                    self.history = self.history[-MAX_HISTORY:]
                    self.status.configure(text="Holat: tayyor  ·  Model: %s" % model)
                else:
                    self.add_message("error", text)
                    if self.history and self.history[-1].get("role") == "user":
                        self.history.pop()
                    self.status.configure(text="Holat: xato")
                self.set_busy(False)
                self.entry.focus_set()
        except queue.Empty:
            pass
        try:
            self.root.after(120, self.poll_queue)
        except Exception:
            pass


def run():
    try:
        root = tk.Tk()
    except Exception as e:
        sys.stderr.write("Oyna ochilmadi: %s\n" % e)
        return 1
    app = SwerApp(root)
    try:
        if root.winfo_exists():
            root.mainloop()
    except Exception:
        pass
    return 0
