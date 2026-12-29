# -*- coding: utf-8 -*-
"""SWER-AI interfeysi (Python 3.4+, tkinter). swer_ai.py tomonidan ishga tushiriladi."""
import sys, threading, queue
try:
    import tkinter as tk
    from tkinter import messagebox
except Exception:
    sys.stderr.write("tkinter topilmadi. Python 3.4.4 ni to'liq o'rnating.\n")
    raise
from swer_ai import (APP_NAME, BG, PANEL, CARD, BORDER, TEXT, MUTED, ACCENT, FONT,
                     load_config, save_config, get_reply, ApiError, build_system_prompt, MAX_HISTORY)
from swer_dialogs import center, label, button, ask_name_dialog, open_settings_dialog
from swer_assist import is_wake_phrase, strip_wake, match_app_command, launch_app, speak

WAKE_HINT = "Uyg'onish uchun «SWER men keldim» deb yozing yoki «Uyg'onish» tugmasini bosing (F9 yoki Ctrl+Space ham ishlaydi)."


class SwerApp(object):
    def __init__(self, root):
        self.root = root
        self.cfg = load_config()
        self.name = self.cfg.get("name", "")
        self.history = []
        self.busy = False
        self.awake = False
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
        self.add_message("ai", "Salom, %s! Men SWER-AI — sizning aqlli yordamchingiz. Menga savol bering yoki shunchaki suhbatlashing. %s" % (self.name, WAKE_HINT))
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
        self.awake_label = tk.Label(btns, text="Kutish", bg=PANEL, fg=MUTED, font=(FONT, 9))
        self.awake_label.pack(side="left", padx=(0, 10))
        button(btns, "Uyg'onish", self.wake_from_key, True).pack(side="left", padx=(0, 8))
        button(btns, "Yangi suhbat", self.new_chat).pack(side="left", padx=(0, 8))
        button(btns, "Sozlamalar", self.open_settings).pack(side="left")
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
        self.chat.tag_configure("error_label", foreground="#f87171", justify="left", lmargin1=6, lmargin2=6,
                                font=(FONT, 8, "bold"), spacing1=10, spacing3=2)
        self.chat.tag_configure("error_text", background="#2a1a1d", foreground="#f87171", justify="left", lmargin1=6,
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
        self.status = tk.Label(bottom, text="Holat: tayyor  ·  Kutish rejimi", bg=BG, fg=MUTED, font=(FONT, 8), anchor="w")
        self.status.pack(fill="x", pady=(5, 0))
        self.entry.bind("<Return>", self.on_send)
        # Klaviatura bilan uyg'onish: oyna fokusda bo'lganda F9 yoki Ctrl+Space.
        self.root.bind("<F9>", self.wake_from_key)
        self.root.bind("<Control-space>", self.wake_from_key)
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

    def say(self, text):
        t = threading.Thread(target=speak, args=(text,))
        t.daemon = True
        t.start()

    def new_chat(self):
        if self.busy:
            return
        self.history = []
        self.chat.configure(state="normal")
        self.chat.delete("1.0", "end")
        self.chat.configure(state="disabled")
        self.add_message("ai", "Yangi suhbat boshlandi. Nima haqida gaplashamiz, %s?" % self.name)
        self.status.configure(text=self.status_text())
        self.entry.focus_set()

    def status_text(self):
        return "Holat: tayyor  ·  %s" % ("Uyg'oq" if self.awake else "Kutish rejimi")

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

    def wake_from_key(self, event=None):
        self.wake_up("")
        try:
            self.entry.focus_set()
        except Exception:
            pass
        return "break"

    def wake_up(self, remainder):
        self.awake = True
        self.awake_label.configure(text="Uyg'oq", fg="#7c5cff")
        self.add_message("ai", "Salom, %s! Men sizni eshitdim. Buyruq bering yoki savol bering." % self.name)
        self.say("Salom, %s! Nima buyruq berasiz?" % self.name)
        self.status.configure(text=self.status_text())
        if remainder:
            self.add_message("user", remainder)
            cmd = match_app_command(remainder)
            if cmd:
                self.run_app(cmd[0], cmd[1])
            else:
                self.ask_ai(remainder)

    def run_app(self, action, label_text):
        self.add_message("ai", "%s ochilmoqda..." % label_text)
        self.say("%s ochilmoqda" % label_text)
        ok, err = launch_app(action)
        if not ok:
            self.add_message("error", err)
            self.say(err)
        self.status.configure(text=self.status_text())

    def on_send(self, event=None):
        text = self.entry.get().strip()
        if not text or self.busy:
            return "break"
        self.entry.delete(0, "end")
        self.add_message("user", text)
        if is_wake_phrase(text):
            self.wake_up(strip_wake(text))
            return "break"
        cmd = match_app_command(text)
        if cmd:
            self.run_app(cmd[0], cmd[1])
            return "break"
        self.ask_ai(text)
        return "break"

    def ask_ai(self, text):
        if self.busy:
            return
        if not (self.cfg.get("gemini_key") or "").strip() and not (self.cfg.get("groq_key") or "").strip():
            self.add_message("error", "API kalit kiritilmagan. «Sozlamalar» tugmasini bosing va Gemini yoki Groq kalitini kiriting.")
            self.open_settings()
            return
        self.history.append({"role": "user", "content": text})
        self.history = self.history[-MAX_HISTORY:]
        self.set_busy(True)
        self.status.configure(text="Holat: SWER-AI yozmoqda...")
        w = threading.Thread(target=self.worker, args=(dict(self.cfg), list(self.history), self.name))
        w.daemon = True
        w.start()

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
                    self.status.configure(text="%s  ·  Model: %s" % (self.status_text(), model))
                    if self.awake:
                        self.say(text)
                else:
                    self.add_message("error", text)
                    if self.history and self.history[-1].get("role") == "user":
                        self.history.pop()
                    self.status.configure(text="Holat: xato  ·  %s" % ("Uyg'oq" if self.awake else "Kutish rejimi"))
                    if self.awake:
                        self.say(text)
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
    SwerApp(root)
    try:
        if root.winfo_exists():
            root.mainloop()
    except Exception:
        pass
    return 0
