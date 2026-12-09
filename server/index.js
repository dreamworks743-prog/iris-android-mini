/**
 * IRIS proxy — keeps the Gemini API key off the phone.
 *
 * The app connects to wss://<this host>/ws and speaks the normal Live API protocol. This
 * server opens the real upstream socket with the key from its environment and pipes frames
 * both ways. Nothing about the protocol changes; the device simply never holds a secret.
 *
 * Deliberately dependency-light: Node's http + the `ws` package. No Express, no auth server.
 *
 * Run:
 *   GEMINI_API_KEY=... node index.js
 */

import http from "node:http";
import { WebSocketServer, WebSocket } from "ws";

const PORT = Number(process.env.PORT || 8080);
const API_KEY = process.env.GEMINI_API_KEY || "";
const UPSTREAM =
  "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent";

const MAX_SESSIONS_PER_IP = Number(process.env.MAX_SESSIONS_PER_IP || 3);
const MAX_SESSION_MINUTES = Number(process.env.MAX_SESSION_MINUTES || 30);
const MAX_FRAME_BYTES = Number(process.env.MAX_FRAME_BYTES || 512 * 1024);

if (!API_KEY) {
  console.error("[iris-proxy] GEMINI_API_KEY is not set — refusing to start.");
  process.exit(1);
}

/** ip -> active session count */
const active = new Map();

function claim(ip) {
  const current = active.get(ip) || 0;
  if (current >= MAX_SESSIONS_PER_IP) return false;
  active.set(ip, current + 1);
  return true;
}

function release(ip) {
  const current = (active.get(ip) || 1) - 1;
  if (current <= 0) active.delete(ip);
  else active.set(ip, current);
}

const server = http.createServer((req, res) => {
  if (req.url === "/health") {
    res.writeHead(200, { "content-type": "application/json" });
    res.end(JSON.stringify({ ok: true, sessions: active.size, upstream: UPSTREAM }));
    return;
  }
  res.writeHead(404, { "content-type": "application/json" });
  res.end(JSON.stringify({ ok: false, error: "not found" }));
});

const wss = new WebSocketServer({ server, path: "/ws", maxPayload: MAX_FRAME_BYTES });

wss.on("connection", (client, req) => {
  const ip =
    (req.headers["x-forwarded-for"] || "").toString().split(",")[0].trim() ||
    req.socket.remoteAddress ||
    "unknown";

  if (!claim(ip)) {
    client.close(1013, "too many sessions");
    return;
  }

  let released = false;
  const releaseOnce = () => {
    if (released) return;
    released = true;
    release(ip);
  };

  const upstream = new WebSocket(`${UPSTREAM}?key=${encodeURIComponent(API_KEY)}`, {
    perMessageDeflate: false,
  });

  const backlog = [];

  client.on("message", (data, isBinary) => {
    if (upstream.readyState === WebSocket.OPEN) {
      upstream.send(data, { binary: isBinary });
    } else if (upstream.readyState === WebSocket.CONNECTING) {
      backlog.push([data, isBinary]);
    }
  });

  upstream.on("open", () => {
    for (const [data, isBinary] of backlog) {
      upstream.send(data, { binary: isBinary });
    }
    backlog.length = 0;
  });

  upstream.on("message", (data, isBinary) => {
    if (client.readyState === WebSocket.OPEN) {
      client.send(data, { binary: isBinary });
    }
  });

  upstream.on("error", (err) => {
    console.error("[iris-proxy] upstream error:", err.message);
    if (client.readyState === WebSocket.OPEN) client.close(1011, "upstream error");
    releaseOnce();
  });

  upstream.on("close", (code, reason) => {
    if (client.readyState === WebSocket.OPEN) {
      client.close(code === 1000 ? 1000 : 1011, reason?.toString().slice(0, 120) || "closed");
    }
    releaseOnce();
  });

  client.on("close", () => {
    if (upstream.readyState === WebSocket.OPEN || upstream.readyState === WebSocket.CONNECTING) {
      upstream.close();
    }
    releaseOnce();
  });

  client.on("error", () => {
    if (upstream.readyState === WebSocket.OPEN) upstream.close();
    releaseOnce();
  });

  // Hard cap so a forgotten session cannot bill forever.
  const timer = setTimeout(() => {
    if (client.readyState === WebSocket.OPEN) client.close(1000, "session limit reached");
    if (upstream.readyState === WebSocket.OPEN) upstream.close();
    releaseOnce();
  }, MAX_SESSION_MINUTES * 60 * 1000);
  timer.unref();

  client.on("close", () => clearTimeout(timer));
});

server.listen(PORT, () => {
  console.log(`[iris-proxy] listening on :${PORT}`);
  console.log(`[iris-proxy] relay path: /ws · health: /health`);
  console.log(
    `[iris-proxy] limits: ${MAX_SESSIONS_PER_IP} sessions/ip · ${MAX_SESSION_MINUTES} min/session`,
  );
});

for (const signal of ["SIGINT", "SIGTERM"]) {
  process.on(signal, () => {
    console.log(`[iris-proxy] ${signal} — shutting down`);
    wss.close();
    server.close(() => process.exit(0));
    setTimeout(() => process.exit(0), 3000).unref();
  });
}
