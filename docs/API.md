# AM Freenet Gateway & Relay API Documentation

## 1. Zero-Balance Bootstrap Probe
`GET /bootstrap/probe`
Lightweight (< 150 byte) probe to verify carrier/network reachability to AM Freenet discovery servers.
Response:
```json
{ "ok": true, "carrierWhitelisted": true, "region": "global", "timestampMs": 1733500000000 }
```

## 2. Global Sender Discovery
- `GET /api/v1/senders` — Returns online Senders with fresh heartbeats (< 45s) and remaining quota.
- `POST /api/v1/senders/heartbeat` — Registers or updates a Sender's live speed, ping, active receivers, and remaining quota.
- `WS /ws` — Real-time WebSocket stream pushing `SNAPSHOT`, `SENDER_UPDATED`, and `SENDER_OFFLINE` events.

## 3. Session Negotiation & Password Rate-Limiting
`POST /api/v1/sessions/connect`
Validates Sender capacity (`activeReceivers < maxReceivers`), verifies PBKDF2 password hash (max 5 failed attempts per 60s), and allocates equal bandwidth share via `EqualBandwidthRelayScheduler`.

## 4. VPN Server Registry
`GET /api/v1/vpn/servers` — Returns available regional VPN gateway endpoints.

## 5. SOCKS5 Relay Server (`:1080`)
Routes TCP traffic through `EqualBandwidthRelayScheduler` (Deficit Round-Robin + Token Bucket) ensuring equal bandwidth distribution across active Receivers and immediate disconnect on quota exhaustion.
