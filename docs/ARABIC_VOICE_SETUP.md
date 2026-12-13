# Open Jarvis — Arabic AI Voice Agent Setup Guide

Target hardware: **Samsung Galaxy Tab A (SM-T585)**, **Android 8.1 (API 27)**, `minSdk 26`.

## 1. Build the Android APK
1. Ensure JDK 17 or JDK 21 and Android SDK (Platform 36 / Build-Tools) are installed.
2. Build the debug APK:
   ```bash
   ./gradlew assembleDebug
   ```
3. Output APK:
   `app/build/outputs/apk/debug/app-debug.apk`
4. Run local JVM & Robolectric unit tests:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```

## 2. Backend Deployment (`backend/`)
1. Install Node.js 18+.
2. Copy `backend/.env.example` to `backend/.env` and set:
   - `CLIENT_AUTH_TOKEN` (strong random secret shared with the Android app)
   - `FISH_AUDIO_API_KEY` (from https://fish.audio/)
   - `FISH_AUDIO_DEFAULT_VOICE_ID` (optional Egyptian Arabic voice ID)
   - `LLM_PROVIDER` (`groq`, `openai`, `openrouter`, or `gemini`)
   - `LLM_API_KEY` and `LLM_MODEL`
3. Start the server:
   ```bash
   cd backend
   npm install
   npm start
   ```
4. Place behind an HTTPS reverse proxy (Caddy, Nginx, Cloudflare Tunnel, Railway, or Render) before connecting from the tablet on external networks.

## 3. Fish Audio Configuration in the App
1. Open **Settings → Secure Backend Proxy** and enter your **Backend Base URL** + **Client Access Token**.
2. Under **AI Brain**, keep **Open Jarvis Backend** selected (or choose another provider) and tap **Save & Test AI Connection**.
3. Under **Fish Audio TTS**, tap **Load Arabic Voices**, pick a voice or paste a custom `reference_id`, adjust speed/volume, and tap **Test Egyptian Arabic Voice**.
4. If Fish Audio or the backend is offline, Open Jarvis automatically falls back to **Android TTS** (`ar-EG` / `ar` / `en-US`).

## 4. Android 8.1 (SM-T585) Permissions & Notes
- **Microphone (`RECORD_AUDIO`)**: Prompted at runtime when tapping the mic button. Speech recognition defaults to `ar-EG` independently of the tablet's system language, with automatic fallback to `ar-SA` if unavailable.
- **Accessibility Service & Overlay**: Optional for pure voice/text conversation, required only when asking Jarvis to inspect the screen or tap/type inside other Android apps.
- **Google App / Speech Services**: Ensure Google Speech Recognition is installed and enabled on the SM-T585 for `SpeechRecognizer` Arabic (`ar-EG`) support.
