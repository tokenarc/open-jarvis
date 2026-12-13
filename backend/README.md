# Open Jarvis Secure Backend Proxy

This Node.js/Express backend keeps your **Fish Audio API key** and **LLM API key** off the Android APK.

## Features
- `GET /health` — Readiness and configuration check (never exposes keys).
- `POST /api/tts` — Streams PCM (`24kHz`) or MP3 (`44.1kHz`) from `https://api.fish.audio/v1/tts` with configurable `reference_id` and `prosody` (`speed`, `volume`).
- `GET /api/tts/voices?language=ar` — Lists Arabic Fish Audio voice models.
- `POST /api/llm/complete` — Routes conversational turns to Groq, OpenAI, OpenRouter, or Gemini.
- Security: Helmet headers, CORS, 64KB JSON body cap, per-IP rate limiting (60 req/min), timing-safe `CLIENT_AUTH_TOKEN` authentication, sanitized error messages.

## Quick Setup
```bash
cd backend
cp .env.example .env
# Edit .env and set CLIENT_AUTH_TOKEN, FISH_AUDIO_API_KEY, LLM_PROVIDER, LLM_API_KEY
npm install
npm start
```

## Connecting the Android App
1. Deploy over HTTPS (or use `http://<LAN-IP>:8787` / `http://10.0.2.2:8787` during local development — note Android release builds enforce HTTPS via `network_security_config.xml`).
2. Open **Settings → Secure Backend Proxy** in Open Jarvis on your tablet.
3. Enter your **Backend Base URL** and **Client Access Token** (`CLIENT_AUTH_TOKEN`).
4. Tap **Load Arabic Voices** and **Test Egyptian Arabic Voice**.
