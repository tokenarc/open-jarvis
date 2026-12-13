require('dotenv').config();

const crypto = require('crypto');
const { Readable } = require('stream');
const express = require('express');
const cors = require('cors');
const helmet = require('helmet');
const rateLimit = require('express-rate-limit');

const app = express();
const PORT = Number(process.env.PORT || 8787);
const IS_PROD = process.env.NODE_ENV === 'production';

app.disable('x-powered-by');
app.use(helmet());
app.use(express.json({ limit: '64kb' }));

const allowedOrigins = (process.env.CORS_ORIGINS || '*')
  .split(',')
  .map((s) => s.trim())
  .filter(Boolean);

app.use(
  cors({
    origin: allowedOrigins.includes('*') ? true : allowedOrigins,
    methods: ['GET', 'POST'],
    allowedHeaders: ['Content-Type', 'Authorization', 'X-Client-Token', 'X-TTS-Model']
  })
);

const apiLimiter = rateLimit({
  windowMs: 60 * 1000,
  max: 60,
  standardHeaders: true,
  legacyHeaders: false,
  message: { error: 'Too many requests, please slow down.', code: 'RATE_LIMITED' }
});

app.use('/api', apiLimiter);

function safeTokenEquals(a, b) {
  if (!a || !b) return false;
  const bufA = Buffer.from(String(a));
  const bufB = Buffer.from(String(b));
  if (bufA.length !== bufB.length) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

function requireClientAuth(req, res, next) {
  const configuredToken = (process.env.CLIENT_AUTH_TOKEN || '').trim();
  if (!configuredToken) {
    if (IS_PROD) {
      return res.status(503).json({
        error: 'Server client auth token is not configured.',
        code: 'SERVER_MISCONFIGURED'
      });
    }
    return next();
  }

  const authHeader = req.get('authorization') || '';
  const bearerToken = authHeader.toLowerCase().startsWith('bearer ')
    ? authHeader.slice(7).trim()
    : '';
  const headerToken = (req.get('x-client-token') || '').trim();
  const supplied = bearerToken || headerToken;

  if (!safeTokenEquals(supplied, configuredToken)) {
    return res.status(401).json({
      error: 'Unauthorized client request.',
      code: 'UNAUTHORIZED'
    });
  }
  return next();
}

app.get('/health', (_req, res) => {
  res.json({
    ok: true,
    service: 'open-jarvis-backend',
    fishAudioConfigured: Boolean((process.env.FISH_AUDIO_API_KEY || '').trim()),
    llmConfigured: Boolean((process.env.LLM_API_KEY || '').trim()),
    llmProvider: process.env.LLM_PROVIDER || 'groq'
  });
});

app.get('/api/tts/voices', requireClientAuth, async (req, res) => {
  const fishKey = (process.env.FISH_AUDIO_API_KEY || '').trim();
  if (!fishKey) {
    return res.status(503).json({
      error: 'Fish Audio API key is not configured on backend.',
      code: 'TTS_NOT_CONFIGURED'
    });
  }

  const language = String(req.query.language || 'ar').slice(0, 12);
  const pageSize = Math.min(Math.max(Number(req.query.page_size || 20), 1), 50);

  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 15000);

  try {
    const url = `https://api.fish.audio/model?language=${encodeURIComponent(language)}&page_size=${pageSize}`;
    const upstream = await fetch(url, {
      method: 'GET',
      headers: {
        Authorization: `Bearer ${fishKey}`,
        Accept: 'application/json'
      },
      signal: controller.signal
    });

    if (!upstream.ok) {
      return res.status(upstream.status >= 500 ? 502 : upstream.status).json({
        error: `Fish Audio voices endpoint returned HTTP ${upstream.status}`,
        code: 'UPSTREAM_TTS_ERROR'
      });
    }

    const data = await upstream.json();
    const rawItems = Array.isArray(data.items) ? data.items : [];
    const items = rawItems.map((item) => ({
      id: item._id || item.id,
      title: item.title || item.name || item._id,
      description: item.description || '',
      languages: Array.isArray(item.languages) ? item.languages : [language]
    }));

    return res.json({ total: data.total || items.length, items });
  } catch (err) {
    const isTimeout = err && err.name === 'AbortError';
    return res.status(isTimeout ? 504 : 502).json({
      error: isTimeout ? 'Timed out fetching Fish Audio voices.' : 'Failed to fetch Fish Audio voices.',
      code: isTimeout ? 'UPSTREAM_TIMEOUT' : 'UPSTREAM_ERROR'
    });
  } finally {
    clearTimeout(timeout);
  }
});

app.post('/api/tts', requireClientAuth, async (req, res) => {
  const fishKey = (process.env.FISH_AUDIO_API_KEY || '').trim();
  if (!fishKey) {
    return res.status(503).json({
      error: 'Fish Audio API key is not configured on backend.',
      code: 'TTS_NOT_CONFIGURED'
    });
  }

  const body = req.body || {};
  const text = typeof body.text === 'string' ? body.text.trim() : '';
  if (!text) {
    return res.status(400).json({ error: 'Field "text" is required.', code: 'INVALID_REQUEST' });
  }
  if (text.length > 3000) {
    return res.status(400).json({ error: 'Field "text" exceeds 3000 characters.', code: 'TEXT_TOO_LONG' });
  }

  const format = body.format === 'mp3' ? 'mp3' : 'pcm';
  const sampleRate = format === 'pcm' ? 24000 : 44100;
  const referenceId =
    (typeof body.reference_id === 'string' && body.reference_id.trim()) ||
    (process.env.FISH_AUDIO_DEFAULT_VOICE_ID || '').trim();

  const rawSpeed = Number(body.prosody?.speed ?? 1.0);
  const rawVolume = Number(body.prosody?.volume ?? 0.0);
  const speed = Number.isFinite(rawSpeed) ? Math.min(2.0, Math.max(0.5, rawSpeed)) : 1.0;
  const volume = Number.isFinite(rawVolume) ? Math.min(20.0, Math.max(-20.0, rawVolume)) : 0.0;
  const modelHeader = (req.get('x-tts-model') || process.env.FISH_AUDIO_MODEL || 's2-pro').trim();

  const payload = {
    text,
    format,
    sample_rate: sampleRate,
    prosody: { speed, volume }
  };
  if (referenceId) {
    payload.reference_id = referenceId;
  }

  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 45000);

  try {
    const upstream = await fetch('https://api.fish.audio/v1/tts', {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${fishKey}`,
        'Content-Type': 'application/json',
        model: modelHeader
      },
      body: JSON.stringify(payload),
      signal: controller.signal
    });

    if (!upstream.ok || !upstream.body) {
      return res.status(upstream.status >= 500 ? 502 : upstream.status).json({
        error: `Fish Audio synthesis failed (HTTP ${upstream.status})`,
        code: 'UPSTREAM_TTS_ERROR'
      });
    }

    res.setHeader(
      'Content-Type',
      format === 'pcm' ? 'application/octet-stream' : 'audio/mpeg'
    );
    res.setHeader('Cache-Control', 'no-store');

    const nodeStream = Readable.fromWeb(upstream.body);
    nodeStream.on('error', () => {
      if (!res.headersSent) {
        res.status(502).json({ error: 'Audio stream interrupted.', code: 'STREAM_ERROR' });
      } else {
        res.end();
      }
    });
    nodeStream.pipe(res);
  } catch (err) {
    const isTimeout = err && err.name === 'AbortError';
    if (!res.headersSent) {
      return res.status(isTimeout ? 504 : 502).json({
        error: isTimeout ? 'Fish Audio synthesis timed out.' : 'Failed to reach Fish Audio.',
        code: isTimeout ? 'UPSTREAM_TIMEOUT' : 'UPSTREAM_ERROR'
      });
    }
  } finally {
    clearTimeout(timeout);
  }
});

app.post('/api/llm/complete', requireClientAuth, async (req, res) => {
  const llmKey = (process.env.LLM_API_KEY || '').trim();
  if (!llmKey) {
    return res.status(503).json({
      error: 'LLM API key is not configured on backend.',
      code: 'LLM_NOT_CONFIGURED'
    });
  }

  const { system, user, model: reqModel } = req.body || {};
  if (typeof user !== 'string' || !user.trim()) {
    return res.status(400).json({ error: 'Field "user" is required.', code: 'INVALID_REQUEST' });
  }

  const provider = (process.env.LLM_PROVIDER || 'groq').toLowerCase();
  const model =
    (typeof reqModel === 'string' && reqModel.trim() && reqModel !== 'default'
      ? reqModel.trim()
      : process.env.LLM_MODEL || defaultModelFor(provider));

  const systemText = typeof system === 'string' ? system : '';

  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 35000);

  try {
    let content = '';
    if (provider === 'gemini') {
      const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(
        model
      )}:generateContent?key=${encodeURIComponent(llmKey)}`;
      const upstream = await fetch(endpoint, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          systemInstruction: { parts: [{ text: systemText }] },
          contents: [{ role: 'user', parts: [{ text: user }] }],
          generationConfig: { temperature: 0.3, maxOutputTokens: 2048 }
        }),
        signal: controller.signal
      });
      if (!upstream.ok) {
        return res.status(upstream.status >= 500 ? 502 : upstream.status).json({
          error: `Upstream LLM returned HTTP ${upstream.status}`,
          code: 'UPSTREAM_LLM_ERROR'
        });
      }
      const data = await upstream.json();
      content = data?.candidates?.[0]?.content?.parts?.[0]?.text || '';
    } else {
      const endpoint =
        provider === 'openai'
          ? 'https://api.openai.com/v1/chat/completions'
          : provider === 'openrouter'
            ? 'https://openrouter.ai/api/v1/chat/completions'
            : 'https://api.groq.com/openai/v1/chat/completions';

      const upstream = await fetch(endpoint, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${llmKey}`,
          'Content-Type': 'application/json'
        },
        body: JSON.stringify({
          model,
          temperature: 0.3,
          max_tokens: 2048,
          messages: [
            { role: 'system', content: systemText },
            { role: 'user', content: user }
          ]
        }),
        signal: controller.signal
      });
      if (!upstream.ok) {
        return res.status(upstream.status >= 500 ? 502 : upstream.status).json({
          error: `Upstream LLM returned HTTP ${upstream.status}`,
          code: 'UPSTREAM_LLM_ERROR'
        });
      }
      const data = await upstream.json();
      content = data?.choices?.[0]?.message?.content || '';
    }

    if (!content) {
      return res.status(502).json({
        error: 'LLM returned an empty response.',
        code: 'EMPTY_LLM_RESPONSE'
      });
    }

    return res.json({ content, model, provider });
  } catch (err) {
    const isTimeout = err && err.name === 'AbortError';
    return res.status(isTimeout ? 504 : 502).json({
      error: isTimeout ? 'LLM request timed out.' : 'Failed to contact LLM provider.',
      code: isTimeout ? 'UPSTREAM_TIMEOUT' : 'UPSTREAM_ERROR'
    });
  } finally {
    clearTimeout(timeout);
  }
});

function defaultModelFor(provider) {
  switch (provider) {
    case 'gemini':
      return 'gemini-2.0-flash';
    case 'openai':
      return 'gpt-4o-mini';
    case 'openrouter':
      return 'meta-llama/llama-3.3-70b-instruct:free';
    default:
      return 'llama-3.3-70b-versatile';
  }
}

app.use((err, _req, res, _next) => {
  res.status(500).json({
    error: 'Internal server error.',
    code: 'INTERNAL_ERROR'
  });
});

app.listen(PORT, () => {
  console.log(`Open Jarvis backend listening on port ${PORT}`);
});
