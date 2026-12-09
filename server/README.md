# IRIS proxy

Keeps the Gemini API key on a server instead of on the phone.

The app speaks the normal Live API protocol to `wss://<host>/ws`; this relay opens the real
upstream socket with the key from its environment and pipes frames both ways.

## Run locally

```bash
cd server
npm install
GEMINI_API_KEY=your_key npm start        # listens on :8080
```

Health check: `curl localhost:8080/health`

## Deploy

Any host that supports long-lived WebSockets works — Fly.io, Render, Railway, a small VPS,
or Cloudflare Containers. Railway/Render free tiers sleep; use a paid always-on instance or a
VPS for anything real.

```bash
# example: Fly.io
fly launch --no-deploy
fly secrets set GEMINI_API_KEY=your_key
fly deploy
```

Put it behind TLS. The app accepts `https://host` and converts it to `wss://` automatically.

## Environment

| Variable | Default | Meaning |
|---|---|---|
| `GEMINI_API_KEY` | required | Upstream key. Never sent to the device. |
| `PORT` | 8080 | Listen port. |
| `MAX_SESSIONS_PER_IP` | 3 | Concurrent sockets per client IP. |
| `MAX_SESSION_MINUTES` | 30 | Hard cap per session, so a forgotten session cannot bill forever. |
| `MAX_FRAME_BYTES` | 524288 | Largest accepted frame. |

## Point the app at it

Settings → **Relay URL** → `https://your-proxy.example.com`. Leave the API key field empty.
From then on the device holds no secret.

## Not included yet

- **Per-user accounts and quotas.** Today the limits are per IP. Before a public launch you
  want Play Integrity attestation on `/ws`, a device-bound install token, and per-user minute
  accounting — the plan (§4.9) describes the shape.
- **Ephemeral tokens.** Google's `auth_tokens` endpoint can mint short-lived session tokens
  instead of relaying; that removes the relay hop but needs its own expiry/refresh handling.
  The relay is the simpler, more portable option, so it is what shipped.
- **Transcript-free logging.** This server logs errors only. Do not add request logging that
  captures audio frames.
