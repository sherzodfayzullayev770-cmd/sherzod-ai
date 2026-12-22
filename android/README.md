# SWER-AI Android

SWER-AI Android ilovasi (Kotlin + AndroidX).

## Versiyalar

- **1.13** (versionCode 14) — Foydalanuvchi ismini aniqlash va saqlash tuzatildi; system promptga qat'iy ism qoidasi qo'shildi; sozlamalarda ismni ko'rish/tahrirlash imkoniyati; default TTS ovozi Charon. [APK (android-v1.13)](https://github.com/sherzodfayzullayev770-cmd/sherzod-ai/releases/tag/android-v1.13)
- **1.12** (versionCode 13) — Groq va OpenRouter modellari tuzatildi: eski model nomlari o‘rniga hozir ishlaydiganlari qo‘yildi (Groq: openai/gpt-oss-120b va gpt-oss-20b, OpenRouter: openrouter/free va boshqa bepul modellar). Model topilmasa, ilova o‘zi keyingi modelga o‘tadi. [APK (android-v1.12)](https://github.com/sherzodfayzullayev770-cmd/sherzod-ai/releases/tag/android-v1.12)
- **1.11** (versionCode 12) — OpenRouter va Groq provayderlari qo'shildi; model ro'yxati dinamik; provider holati saqlanadi.
- **1.10** (versionCode 11) — O'zbekcha ovoz (TTS) yaxshilandi; model tanlash dinamik.
- **1.9** (versionCode 10) — Rasm yuborish va kalitlar saqlash.

## Build

```bash
cd android
JAVA_HOME=/path/to/jdk17 ANDROID_HOME=/path/to/sdk ./gradlew assembleDebug
```
