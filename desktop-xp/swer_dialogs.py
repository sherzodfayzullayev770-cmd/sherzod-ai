# -*- coding: utf-8 -*-
"""SWER-AI: ism va sozlamalar oynalari (Python 3.4+, tkinter)."""
import tkinter as tk
from swer_ai import APP_NAME, BG, PANEL, CARD, BORDER, TEXT, MUTED, ACCENT, ACCENT2, ERR, FONT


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
