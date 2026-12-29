# -*- coding: utf-8 -*-
"""SWER-AI: uyg'onish iborasi, dastur buyruqlari, dastur ochish va ovozli javob (Python 3.4+)."""
import os, re, sys, subprocess, tempfile

APPS = [
    ("notepad", "Notepad", ["notepad", "bloknot", "блокнот", "matn muharriri"]),
    ("calc", "Kalkulyator", ["calc", "calculator", "kalkulyator", "калькулятор"]),
    ("paint", "Paint", ["paint", "mspaint", "peynt", "пейнт", "rasm chizish"]),
    ("explorer", "Explorer", ["explorer", "проводник", "papka", "папка", "mening kompyuterim", "my computer"]),
    ("supermium", "Supermium", ["supermium", "супермиум"]),
    ("chrome", "Chrome", ["chrome", "xrom", "хром", "google chrome", "гугл хром"]),
    ("cmd", "Buyruq satri", ["cmd", "buyruq satri", "командная строка", "command prompt"]),
    ("wordpad", "WordPad", ["wordpad", "вордпад", "word pad"]),
    ("taskmgr", "Vazifalar menejeri", ["taskmgr", "task manager", "vazifalar menejeri", "диспетчер задач"]),
    ("control", "Boshqaruv paneli", ["control panel", "boshqaruv paneli", "панель управления"]),
    ("winmine", "Saper", ["winmine", "minesweeper", "saper", "сапер"]),
    ("charmap", "Belgilar jadvali", ["charmap", "character map", "belgilar jadvali", "таблица символов"]),
]
VERBS = set([
    "och", "oching", "ochib", "ochsin", "ochaver", "ochibber", "ochish", "tushir", "tushiring",
    "tushirib", "yurgiz", "yurgizing", "qoy", "qoyib", "qoying", "yukla", "ishga",
    "open", "start", "launch", "run",
    "otkroy", "otkroyte", "otkrit", "otkryt", "zapusti", "zapustit", "zapusk",
    "включи", "включить", "запусти", "запустить", "открой", "откройте", "открыть",
])
QUESTION_WORDS = set([
    "nima", "qanday", "qanaqa", "kim", "qayerda", "qayerga", "nega", "nechta", "qachon",
    "bormi", "what", "how", "who", "where", "why", "when", "which",
    "что", "как", "кто", "где", "почему", "зачем", "сколько",
])
SWER_WORDS = set(["swer", "swear", "sver", "sweer", "suver", "suwer", "swere", "свер", "свэр", "суэр", "свир"])
SWER_PREFIXES = ["swer", "свер", "свэр", "суэр", "свир"]
KEL_WORDS = set(["keldim", "keldem", "keldi", "keldeem", "keldimiz", "келдим", "келдым", "келдiм", "килдим", "кельдим"])
KEL_PREFIXES = ["keld", "келд", "кельд", "килд"]

EXE = {
    "notepad": "notepad.exe", "calc": "calc.exe", "paint": "mspaint.exe", "explorer": "explorer.exe",
    "cmd": "cmd.exe", "wordpad": "write.exe", "taskmgr": "taskmgr.exe", "control": "control.exe",
    "winmine": "winmine.exe", "charmap": "charmap.exe",
}
LABELS = dict([(a[0], a[1]) for a in APPS] + [("startmenu", "Pusk menyusi")])

_SPEAK_PROC = None


def _norm(text):
    s = (text or "").lower()
    for ch in ["\u02bb", "\u02bc", "\u2018", "\u2019", "'", "`", "\u0451"]:
        s = s.replace(ch, "" if ch != "\u0451" else "е")
    s = re.sub(r"[^a-z\u0430-\u044f0-9\s]", " ", s)
    return re.sub(r"\s+", " ", s).strip()


def _has_phrase(tokens, phrase):
    p = phrase.split(" ")
    for i in range(0, len(tokens) - len(p) + 1):
        ok = True
        for j in range(len(p)):
            a, b = tokens[i + j], p[j]
            if a == b:
                continue
            if len(b) >= 4 and a.startswith(b):
                continue
            ok = False
            break
        if ok:
            return True
    return False


def is_wake_phrase(text):
    parts = _norm(text).split()
    if not parts or len(parts) > 9:
        return False
    has_swer = False
    has_kel = False
    has_men = False
    for p in parts:
        if p in SWER_WORDS or any(p.startswith(x) for x in SWER_PREFIXES):
            has_swer = True
        if p in KEL_WORDS or any(p.startswith(x) for x in KEL_PREFIXES):
            has_kel = True
        if p in ("men", "мэн", "мен"):
            has_men = True
    if not has_swer:
        return False
    return has_kel or has_men or len(parts) <= 4


def strip_wake(text):
    out = []
    for tok in (text or "").split():
        low = _norm(tok)
        if not low:
            continue
        if low in SWER_WORDS or any(low.startswith(x) for x in SWER_PREFIXES):
            continue
        if (low in KEL_WORDS or any(low.startswith(x) for x in KEL_PREFIXES)) and len(out) <= 2:
            continue
        if low in ("men", "мэн", "мен") and len(out) <= 1:
            continue
        out.append(tok)
    return " ".join(out).strip()


def match_app_command(text):
    raw = text or ""
    t = _norm(raw)
    if not t:
        return None
    tokens = t.split()
    is_question = ("?" in raw) or any(tok in QUESTION_WORDS for tok in tokens)
    has_verb = any(tok in VERBS for tok in tokens)
    best = None
    best_len = 0
    for act, label, words in APPS:
        for w in words:
            if len(w) > best_len and _has_phrase(tokens, w):
                best = (act, label)
                best_len = len(w)
    if best is not None:
        if has_verb or (not is_question and len(tokens) <= 3):
            return best
        return None
    for phrase in ("pusk", "пуск", "start menu", "bosh menyu", "меню пуск"):
        if _has_phrase(tokens, phrase):
            return ("startmenu", LABELS["startmenu"])
    if tokens[0] in ("start", "пуск"):
        return ("startmenu", LABELS["startmenu"])
    return None


def _browser_path(exe):
    pf = os.environ.get("ProgramFiles", r"C:\Program Files")
    pf86 = os.environ.get("ProgramFiles(x86)", r"C:\Program Files (x86)")
    local = os.environ.get("LOCALAPPDATA", "")
    cands = []
    if exe == "supermium.exe":
        cands += [
            os.path.join(pf, "Supermium", "supermium.exe"),
            os.path.join(pf, "Supermium", "Application", "supermium.exe"),
            os.path.join(pf86, "Supermium", "supermium.exe"),
            os.path.join(pf86, "Supermium", "Application", "supermium.exe"),
            r"C:\Supermium\supermium.exe",
        ]
        if local:
            cands.append(os.path.join(local, "Supermium", "Application", "supermium.exe"))
    else:
        cands += [
            os.path.join(pf, "Google", "Chrome", "Application", "chrome.exe"),
            os.path.join(pf86, "Google", "Chrome", "Application", "chrome.exe"),
            os.path.join(pf, "Google", "Chrome", "Application", "chrome.exe"),
        ]
        if local:
            cands.append(os.path.join(local, "Google", "Chrome", "Application", "chrome.exe"))
    for p in cands:
        if p and os.path.exists(p):
            return p
    try:
        import winreg
        for root in (winreg.HKEY_LOCAL_MACHINE, winreg.HKEY_CURRENT_USER):
            try:
                key = winreg.OpenKey(root, r"SOFTWARE\Microsoft\Windows\CurrentVersion\App Paths" + "\\" + exe)
                val = winreg.QueryValue(key, None)
                winreg.CloseKey(key)
                if val and os.path.exists(val):
                    return val
            except Exception:
                pass
    except Exception:
        pass
    return exe


def launch_app(action):
    """Dasturni ochadi. (muvaffaqiyat, xato_xabari) qaytaradi."""
    label = LABELS.get(action, action)
    if action == "startmenu":
        if os.name != "nt":
            return False, "Pusk menyusi faqat Windows da ochiladi."
        try:
            import ctypes
            u = ctypes.windll.user32
            u.keybd_event(0x11, 0, 0, 0)
            u.keybd_event(0x1B, 0, 0, 0)
            u.keybd_event(0x1B, 0, 2, 0)
            u.keybd_event(0x11, 0, 2, 0)
            return True, ""
        except Exception as e:
            return False, "Pusk menyusini ochib bo'lmadi: %s" % e
    if action not in EXE and action not in ("chrome", "supermium"):
        return False, "Noma'lum buyruq: %s" % label
    if os.name != "nt":
        return False, "%s dasturi topilmadi." % label
    if action in ("chrome", "supermium"):
        path = _browser_path(action + ".exe")
    else:
        path = EXE[action]
    try:
        subprocess.Popen([path])
        return True, ""
    except Exception:
        pass
    try:
        os.startfile(path)
        return True, ""
    except Exception as e:
        return False, "%s topilmadi yoki ochib bo'lmadi. Kompyuterda o'rnatilganini tekshiring. (%s)" % (label, e)


def speak(text):
    """Windows SAPI orqali gapiradi (cscript + SAPI.SpVoice). Imkoni bo'lmasa jim qoladi."""
    global _SPEAK_PROC
    if os.name != "nt" or not text:
        return False
    try:
        clean = re.sub(r"\s+", " ", str(text)).strip()
        if not clean:
            return False
        clean = clean[:400]
        parts = ["ChrW(%d)" % ord(ch) for ch in clean if ord(ch) >= 32]
        if not parts:
            return False
        chunks = []
        for i in range(0, len(parts), 30):
            chunks.append(" & ".join(parts[i:i + 30]))
        vbs = 'CreateObject("SAPI.SpVoice").Speak ' + " & _\r\n    ".join(chunks) + "\r\n"
        path = os.path.join(tempfile.gettempdir(), "swer_speak.vbs")
        f = open(path, "w")
        try:
            f.write(vbs)
        finally:
            f.close()
        try:
            if _SPEAK_PROC is not None and _SPEAK_PROC.poll() is None:
                return True
        except Exception:
            pass
        out = open(os.devnull, "w")
        try:
            flags = 0x08000000 if os.name == "nt" else 0
            _SPEAK_PROC = subprocess.Popen(["cscript", "//nologo", path], stdout=out, stderr=out, creationflags=flags)
        finally:
            out.close()
        return True
    except Exception:
        return False
