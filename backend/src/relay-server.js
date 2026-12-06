const net = require("node:net");
const { EqualBandwidthRelayScheduler } = require("./scheduler");

/**
 * Production SOCKS5 TCP Relay Server enforcing equal bandwidth allocation
 * across Receivers connected to the same Sender and hard quota cutoffs.
 */
function createSocks5RelayServer({ port = 1080, onTrafficTick } = {}) {
  const schedulers = new Map(); // senderId -> EqualBandwidthRelayScheduler

  function getOrCreateScheduler(senderId, totalUploadMbps = 15, quotaBytes = 500 * 1024 * 1024) {
    if (!schedulers.has(senderId)) {
      schedulers.set(senderId, new EqualBandwidthRelayScheduler(senderId, totalUploadMbps, quotaBytes));
    }
    return schedulers.get(senderId);
  }

  const server = net.createServer((clientSocket) => {
    let stage = "GREETING";
    let upstream = null;
    const sessionId = `sock_${Date.now()}_${Math.random().toString(16).slice(2, 8)}`;
    const defaultSender = "global-relay";
    const scheduler = getOrCreateScheduler(defaultSender);
    scheduler.registerReceiver(sessionId);

    const cleanup = () => {
      scheduler.unregisterReceiver(sessionId);
      if (upstream && !upstream.destroyed) upstream.destroy();
      if (!clientSocket.destroyed) clientSocket.destroy();
    };

    clientSocket.on("error", cleanup);
    clientSocket.on("close", cleanup);

    clientSocket.on("data", (chunk) => {
      if (stage === "GREETING") {
        if (chunk[0] !== 0x05) {
          cleanup();
          return;
        }
        clientSocket.write(Buffer.from([0x05, 0x00]));
        stage = "REQUEST";
        return;
      }

      if (stage === "REQUEST") {
        if (chunk.length < 7 || chunk[0] !== 0x05 || chunk[1] !== 0x01) {
          cleanup();
          return;
        }
        const atyp = chunk[3];
        let host = "";
        let portOffset = 0;
        if (atyp === 0x01 && chunk.length >= 10) {
          host = `${chunk[4]}.${chunk[5]}.${chunk[6]}.${chunk[7]}`;
          portOffset = 8;
        } else if (atyp === 0x03) {
          const domainLen = chunk[4];
          host = chunk.subarray(5, 5 + domainLen).toString("utf8");
          portOffset = 5 + domainLen;
        } else {
          cleanup();
          return;
        }
        const targetPort = chunk.readUInt16BE(portOffset);

        upstream = net.connect({ host, port: targetPort }, () => {
          clientSocket.write(Buffer.from([0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0]));
          stage = "RELAY";
        });

        upstream.on("data", (uChunk) => {
          const check = scheduler.tryConsumeBytes(sessionId, uChunk.length);
          if (!check.allowed) {
            if (check.reason === "QUOTA_EXHAUSTED") {
              cleanup();
              return;
            }
            upstream.pause();
            setTimeout(() => {
              if (!upstream.destroyed && !clientSocket.destroyed) {
                clientSocket.write(uChunk);
                upstream.resume();
              }
            }, check.retryAfterMs || 10);
            return;
          }
          if (!clientSocket.destroyed) clientSocket.write(uChunk);
          if (onTrafficTick) onTrafficTick(defaultSender, uChunk.length);
        });

        upstream.on("error", cleanup);
        upstream.on("close", cleanup);
        return;
      }

      if (stage === "RELAY" && upstream && !upstream.destroyed) {
        const check = scheduler.tryConsumeBytes(sessionId, chunk.length);
        if (!check.allowed && check.reason === "QUOTA_EXHAUSTED") {
          cleanup();
          return;
        }
        upstream.write(chunk);
        if (onTrafficTick) onTrafficTick(defaultSender, chunk.length);
      }
    });
  });

  server.listen(port, "0.0.0.0");
  return { server, schedulers, getOrCreateScheduler };
}

module.exports = { createSocks5RelayServer };
