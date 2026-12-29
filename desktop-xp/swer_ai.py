# -*- coding: utf-8 -*-
"""SWER-AI desktop (Windows XP, Python 3.4+, stdlib only). Run: python swer_ai.py"""
import os, json, ssl
import urllib.request, urllib.error, urllib.parse
APP_NAME = "SWER-AI"
CONFIG_NAME = "swer_ai_config.json"
GEMINI_MODELS = ["gemini-2.5-flash", "gemini-flash-latest", "gemini-2.5-flash-lite", "gemini-2.0-flash", "gemini-flash-lite-latest"]
GROQ_MODELS = ["llama-3.3-70b-versatile", "llama-3.1-8b-instant"]
GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent?key=%s"
GROQ_URL = "https://api.groq.com/openai/v1/chat/completions"
TIMEOUT = 60
MAX_HISTORY = 12
BG, PANEL, CARD, BORDER = "#0f1117", "#151925", "#1a2030", "#2a3145"
TEXT, MUTED, ACCENT, ACCENT2, ERR = "#e6e9f2", "#8b93a8", "#7c5cff", "#6a48f0", "#f87171"
FONT = "Tahoma"


class ApiError(Exception):
    def __init__(self, kind, message):
        Exception.__init__(self, message)
        self.kind = kind
        self.message = message


def config_path():
    local = os.path.join(os.path.dirname(os.path.abspath(__file__)), CONFIG_NAME)
    try:
        probe = local + ".test"
        f = open(probe, "w")
        f.close()
        os.remove(probe)
        return local
    except Exception:
        return os.path.join(os.path.expanduser("~"), CONFIG_NAME)


def load_config():
    cfg = {"name": "", "gemini_key": "", "groq_key": "", "gemini_model": "", "groq_model": ""}
    try:
        f = open(config_path(), "r", encoding="utf-8")
        try:
            data = json.load(f)
        finally:
            f.close()
        if isinstance(data, dict):
            for k in cfg:
                v = data.get(k, "")
                cfg[k] = "" if v is None else str(v).strip()
    except Exception:
        pass
    return cfg


def save_config(cfg):
    try:
        f = open(config_path(), "w", encoding="utf-8")
        try:
            json.dump(cfg, f, ensure_ascii=False, indent=2)
        finally:
            f.close()
        return True, config_path()
    except Exception as e:
        return False, str(e)


# --- HTTPS: XP da sertifikat tekshiruvi o'chiriladi. TLS ishlamasa SWER-AI.html ni ishlating. ---
def make_opener():
    handlers = []
    try:
        if hasattr(ssl, "_create_unverified_context"):
            handlers.append(urllib.request.HTTPSHandler(context=ssl._create_unverified_context()))
    except Exception:
        pass
    return urllib.request.build_opener(*handlers)


OPENER = make_opener()


class HttpError(Exception):
    def __init__(self, status, body):
        Exception.__init__(self, "HTTP %s" % status)
        self.status = status
        self.body = body


def http_json(url, payload, headers, timeout=TIMEOUT):
    req = urllib.request.Request(url, data=json.dumps(payload, ensure_ascii=False).encode("utf-8"), headers=headers)
    try:
        resp = OPENER.open(req, timeout=timeout)
        try:
            raw = resp.read()
        finally:
            resp.close()
    except urllib.error.HTTPError as e:
        raw = b""
        try:
            raw = e.read()
        except Exception:
            pass
        raise HttpError(e.code, raw.decode("utf-8", "replace"))
    except Exception as e:
        t = str(e).lower()
        if "timeout" in e.__class__.__name__.lower() or "timed out" in t:
            raise ApiError("timeout", "AI server juda uzoq javob bermadi. Iltimos, qayta urinib ko'ring.")
        raise ApiError("network", "AI serverga ulanib bo'lmadi. Internetni tekshirib, qayta urinib ko'ring. Agar xato takrorlansa, Supermium brauzerida SWER-AI.html faylini oching.")
    try:
        return json.loads(raw.decode("utf-8", "replace"))
    except Exception:
        raise ApiError("bad", "AI server tushunarsiz javob qaytardi. Qayta urinib ko'ring.")


def classify_http(status, body):
    low = (body or "").lower()
    if status in (401, 403) or "api_key_invalid" in low or "api key not valid" in low or "invalid api key" in low or "invalid_api_key" in low or "incorrect api key" in low:
        return ApiError("auth", "API kalit noto'g'ri yoki amal qilmayapti.")
    if status == 429 or "rate limit" in low or "rate_limit" in low or "quota" in low or "resource_exhausted" in low or "too many requests" in low:
        return ApiError("rate", "API limiti vaqtincha tugadi.")
    if status == 404 or "not found" in low or "is not supported" in low or "does not exist" in low or "unknown model" in low or "model_not_found" in low or "no such model" in low:
        return ApiError("model", "Model topilmadi yoki qo'llab-quvvatlanmaydi.")
    if status == 400 and "model" in low:
        return ApiError("model", "Model topilmadi yoki qo'llab-quvvatlanmaydi.")
    if status >= 500:
        return ApiError("server", "AI serverda vaqtincha xato yuz berdi.")
    return ApiError("bad", "AI server so'rovni rad etdi.")


def model_list(custom, defaults):
    out = []
    custom = (custom or "").strip().replace("models/", "")
    if custom:
        out.append(custom)
    for m in defaults:
        if m not in out:
            out.append(m)
    return out


def parse_gemini(obj):
    for cand in obj.get("candidates") or []:
        chunks = [p.get("text") for p in ((cand.get("content") or {}).get("parts") or []) if p.get("text")]
        if chunks:
            return "".join(chunks).strip()
    return ""


def parse_groq(obj):
    choices = obj.get("choices") or []
    msg = (choices[0].get("message") or {}) if choices else {}
    return str(msg.get("content") or "").strip()


def gemini_body(system_prompt, history, use_system):
    contents = []
    first_user = True
    for m in history:
        role = "model" if m.get("role") == "assistant" else "user"
        text = m.get("content", "")
        if not use_system and role == "user" and first_user:
            text = "Ko'rsatmalar: " + system_prompt + "\n\n" + text
        if role == "user":
            first_user = False
        contents.append({"role": role, "parts": [{"text": text}]})
    body = {"contents": contents, "generationConfig": {"temperature": 0.7, "maxOutputTokens": 900}}
    if use_system:
        body["system_instruction"] = {"parts": [{"text": system_prompt}]}
    return body


def ask_gemini(key, system_prompt, history, custom_model=""):
    headers = {"Content-Type": "application/json; charset=utf-8"}
    last = None
    for model in model_list(custom_model, GEMINI_MODELS):
        url = GEMINI_URL % (urllib.parse.quote(model, safe=""), urllib.parse.quote(key, safe=""))
        for use_system in (True, False):
            try:
                obj = http_json(url, gemini_body(system_prompt, history, use_system), headers)
            except HttpError as e:
                last = classify_http(e.status, e.body)
                if e.status == 400 and last.kind == "bad" and use_system:
                    continue
                if last.kind == "auth":
                    raise last
                break
            text = parse_gemini(obj)
            if not text:
                last = ApiError("empty", "Gemini bo'sh javob qaytardi. Iltimos, qayta yuboring.")
                break
            return text, model
    if last is None:
        last = ApiError("model", "Gemini modeli ishlamadi.")
    if last.kind == "model":
        last = ApiError("model", "Gemini kalitiga mos model topilmadi. «Sozlamalar»da model nomini bo'sh qoldirib, qayta urinib ko'ring.")
    raise last


def ask_groq(key, system_prompt, history, custom_model=""):
    headers = {"Content-Type": "application/json; charset=utf-8", "Authorization": "Bearer " + key}
    last = None
    for model in model_list(custom_model, GROQ_MODELS):
        msgs = [{"role": "system", "content": system_prompt}]
        for m in history:
            msgs.append({"role": "assistant" if m.get("role") == "assistant" else "user", "content": m.get("content", "")})
        payload = {"model": model, "messages": msgs, "temperature": 0.7, "max_tokens": 900}
        try:
            obj = http_json(GROQ_URL, payload, headers)
        except HttpError as e:
            last = classify_http(e.status, e.body)
            if last.kind == "auth":
                raise last
            continue
        text = parse_groq(obj)
        if not text:
            last = ApiError("empty", "Groq bo'sh javob qaytardi. Iltimos, qayta yuboring.")
            continue
        return text, model
    if last is None:
        last = ApiError("model", "Groq modeli ishlamadi.")
    if last.kind == "model":
        last = ApiError("model", "Groq kalitiga mos model ishlamadi. «Sozlamalar»da model nomini bo'sh qoldirib, qayta urinib ko'ring.")
    elif last.kind == "rate":
        last = ApiError("rate", "Groq API limiti vaqtincha tugadi. Birozdan so'ng qayta yuboring.")
    raise last


def pick_error(errors):
    def names(kind):
        return [n for n, e in errors if e.kind == kind]
    auth, rate, net, slow, model, empty = names("auth"), names("rate"), names("network"), names("timeout"), names("model"), names("empty")
    if auth:
        if len(auth) == 1:
            return ApiError("auth", "%s API kaliti noto'g'ri yoki amal qilmayapti. «Sozlamalar»da kalitni tekshirib, qayta urinib ko'ring." % auth[0])
        return ApiError("auth", "API kalitlar noto'g'ri yoki amal qilmayapti. «Sozlamalar»da kalitlarni tekshirib, qayta urinib ko'ring.")
    if rate:
        return ApiError("rate", "API limiti vaqtincha tugadi. Iltimos, birozdan so'ng qayta yuboring.")
    if net:
        return ApiError("network", "AI serverga ulanib bo'lmadi. Internetni tekshirib, qayta urinib ko'ring. Agar xato takrorlansa, Supermium brauzerida SWER-AI.html faylini oching.")
    if slow:
        return ApiError("timeout", "AI server juda uzoq javob bermadi. Iltimos, qayta urinib ko'ring.")
    if model:
        return ApiError("model", "Kalitga mos model ishlamadi. «Sozlamalar»da model nomini bo'sh qoldirib, qayta urinib ko'ring.")
    if empty:
        return ApiError("empty", "AI bo'sh javob qaytardi. Iltimos, qayta yuboring.")
    return ApiError("server", "AI server xato qaytardi. Birozdan so'ng qayta urinib ko'ring.")


def get_reply(cfg, system_prompt, history):
    gk = (cfg.get("gemini_key") or "").strip()
    qk = (cfg.get("groq_key") or "").strip()
    if not gk and not qk:
        raise ApiError("nokey", "API kalit kiritilmagan. «Sozlamalar» tugmasini bosing va Gemini yoki Groq kalitini kiriting.")
    errors = []
    if gk:
        try:
            return ask_gemini(gk, system_prompt, history, cfg.get("gemini_model", ""))
        except ApiError as e:
            errors.append(("Gemini", e))
    if qk:
        try:
            return ask_groq(qk, system_prompt, history, cfg.get("groq_model", ""))
        except ApiError as e:
            errors.append(("Groq", e))
    raise pick_error(errors)


def build_system_prompt(name):
    return ("Sen SWER-AI nomli aqlli va samimiy yordamchisan. Foydalanuvchi bilan o'zbek tilida, tabiiy va oddiy suhbatlashasan. "
            "Foydalanuvchining ismi: %s. Unga doim shu ism bilan murojaat qil, masalan: «%s, ...». "
            "Agar foydalanuvchi boshqa ism aytmasa, uni boshqa ism bilan chaqirma. "
            "Savollarga aniq, foydali va tushunarli javob ber. Kerak bo'lsa maslahat ber va ozgina hazil qil. Javobni oddiy matnda yoz." % (name, name))


def main():
    try:
        import swer_ui
    except Exception as e:
        sys.stderr.write("Interfeys moduli yuklanmadi: %s\n" % e)
        return 1
    return swer_ui.run()


if __name__ == "__main__":
    import sys
    sys.exit(main())
