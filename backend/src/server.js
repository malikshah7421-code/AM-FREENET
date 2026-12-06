const http = require("node:http");
const crypto = require("node:crypto");
const { WebSocketServer } = require("ws");
const { createSocks5RelayServer } = require("./relay-server");

const PORT = parseInt(process.env.PORT || "8080", 10);
const RELAY_PORT = parseInt(process.env.RELAY_PORT || "1080", 10);
const HEARTBEAT_TTL_MS = 45_000;

const senders = new Map();
const sessions = new Map();
const passwordFailures = new Map();

const vpnNodes = [
  { id: "sg-1", name: "Singapore Core", country: "Singapore", host: process.env.VPN_HOST_SG || "sg-vpn.amfreenet.net", port: 51820, protocol: "WireGuard/SOCKS5" },
  { id: "ae-1", name: "Dubai Edge", country: "UAE", host: process.env.VPN_HOST_AE || "ae-vpn.amfreenet.net", port: 51820, protocol: "WireGuard/SOCKS5" },
  { id: "de-1", name: "Frankfurt Gateway", country: "Germany", host: process.env.VPN_HOST_DE || "de-vpn.amfreenet.net", port: 51820, protocol: "WireGuard/SOCKS5" },
  { id: "us-1", name: "New York Relay", country: "USA", host: process.env.VPN_HOST_US || "us-vpn.amfreenet.net", port: 51820, protocol: "WireGuard/SOCKS5" },
];

const relay = createSocks5RelayServer({ port: RELAY_PORT });

function json(res, status, payload) {
  const body = JSON.stringify(payload);
  res.writeHead(status, {
    "Content-Type": "application/json",
    "Content-Length": Buffer.byteLength(body),
  });
  res.end(body);
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    req.on("data", (c) => {
      size += c.length;
      if (size > 65536) {
        reject(new Error("Payload too large"));
        req.destroy();
        return;
      }
      chunks.push(c);
    });
    req.on("end", () => {
      try {
        resolve(chunks.length ? JSON.parse(Buffer.concat(chunks).toString("utf8")) : {});
      } catch (e) {
        reject(e);
      }
    });
  });
}

function broadcastEvent(type, data) {
  const payload = JSON.stringify({ type, data, ts: Date.now() });
  for (const client of wss.clients) {
    if (client.readyState === 1) {
      client.send(payload);
    }
  }
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, `http://${req.headers.host}`);

  // Ultra-lightweight Zero-Balance Bootstrap Probe (< 150 bytes)
  if (req.method === "GET" && url.pathname === "/bootstrap/probe") {
    return json(res, 200, { ok: true, carrierWhitelisted: true, region: "global", timestampMs: Date.now() });
  }

  if (req.method === "GET" && url.pathname === "/health") {
    return json(res, 200, { status: "ok", activeSenders: senders.size, relayPort: RELAY_PORT });
  }

  if (req.method === "GET" && url.pathname === "/api/v1/vpn/servers") {
    return json(res, 200, vpnNodes);
  }

  if (req.method === "GET" && url.pathname === "/api/v1/senders") {
    const now = Date.now();
    const active = Array.from(senders.values()).filter(
      (s) => s.status !== "OFFLINE" && now - s.lastHeartbeatMs <= HEARTBEAT_TTL_MS && s.usedBytes < s.quotaBytes
    );
    return json(res, 200, active);
  }

  if (req.method === "POST" && url.pathname === "/api/v1/senders/heartbeat") {
    try {
      const body = await readBody(req);
      if (!body.senderId || !body.displayName) {
        return json(res, 400, { error: "senderId and displayName required" });
      }
      const existing = senders.get(body.senderId) || {};
      const updated = {
        ...existing,
        ...body,
        lastHeartbeatMs: Date.now(),
      };
      senders.set(body.senderId, updated);
      relay.getOrCreateScheduler(body.senderId, updated.uploadSpeedMbps || 10, updated.quotaBytes || 524288000);
      broadcastEvent("SENDER_UPDATED", updated);
      return json(res, 200, { ok: true });
    } catch (e) {
      return json(res, 400, { error: e.message });
    }
  }

  if (req.method === "POST" && url.pathname === "/api/v1/sessions/connect") {
    try {
      const body = await readBody(req);
      const sender = senders.get(body.senderId);
      if (!sender || sender.status !== "ONLINE") {
        return json(res, 404, { error: "Sender unavailable" });
      }
      if (sender.activeReceivers >= sender.maxReceivers) {
        return json(res, 409, { error: "Full — Maximum users reached." });
      }
      const failKey = `${req.socket.remoteAddress}:${body.senderId}`;
      const failRecord = passwordFailures.get(failKey);
      if (failRecord && failRecord.count >= 5 && Date.now() - failRecord.ts < 60_000) {
        return json(res, 429, { error: "Too many failed attempts" });
      }
      if (sender.passwordHash && sender.passwordSalt) {
        const derived = crypto.pbkdf2Sync(String(body.password || ""), Buffer.from(sender.passwordSalt, "hex"), 10000, 32, "sha256").toString("hex");
        if (!crypto.timingSafeEqual(Buffer.from(derived), Buffer.from(sender.passwordHash))) {
          passwordFailures.set(failKey, { count: (failRecord?.count || 0) + 1, ts: Date.now() });
          return json(res, 401, { error: "Incorrect password" });
        }
      }
      const sessionId = crypto.randomUUID();
      sender.activeReceivers += 1;
      const sched = relay.getOrCreateScheduler(sender.senderId, sender.uploadSpeedMbps, sender.quotaBytes);
      sched.registerReceiver(sessionId);
      const session = {
        sessionId,
        senderId: sender.senderId,
        allocatedBandwidthMbps: sched.getTargetMbpsPerReceiver(),
        startedAtMs: Date.now(),
      };
      sessions.set(sessionId, session);
      broadcastEvent("SENDER_UPDATED", sender);
      return json(res, 201, session);
    } catch (e) {
      return json(res, 400, { error: e.message });
    }
  }

  json(res, 404, { error: "Not found" });
});

const wss = new WebSocketServer({ server, path: "/ws" });
wss.on("connection", (ws) => {
  ws.send(JSON.stringify({ type: "SNAPSHOT", senders: Array.from(senders.values()) }));
});

// Automatic heartbeat expiration sweeper
setInterval(() => {
  const now = Date.now();
  for (const [id, sender] of senders.entries()) {
    if (sender.status !== "OFFLINE" && now - sender.lastHeartbeatMs > HEARTBEAT_TTL_MS) {
      sender.status = "OFFLINE";
      broadcastEvent("SENDER_OFFLINE", { senderId: id });
    }
  }
}, 10_000);

server.listen(PORT, "0.0.0.0", () => {
  console.log(`AM Freenet Gateway listening on :${PORT}, SOCKS5 Relay on :${RELAY_PORT}`);
});
