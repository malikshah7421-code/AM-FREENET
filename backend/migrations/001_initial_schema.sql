-- AM Freenet PostgreSQL Migration 001: Core Discovery, Sessions, VPN & Zero-Balance Carrier Registry

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

CREATE TABLE IF NOT EXISTS users (
  uid VARCHAR(128) PRIMARY KEY,
  display_name VARCHAR(40) NOT NULL,
  total_bytes_shared BIGINT NOT NULL DEFAULT 0,
  total_bytes_received BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS senders (
  sender_id VARCHAR(128) PRIMARY KEY REFERENCES users(uid) ON DELETE CASCADE,
  display_name VARCHAR(40) NOT NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'ONLINE',
  network_source VARCHAR(24) NOT NULL,
  region VARCHAR(60) NOT NULL DEFAULT 'Global',
  upload_speed_mbps DOUBLE PRECISION NOT NULL DEFAULT 0,
  download_speed_mbps DOUBLE PRECISION NOT NULL DEFAULT 0,
  ping_ms INTEGER NOT NULL DEFAULT -1,
  network_quality VARCHAR(24) NOT NULL DEFAULT 'TESTING',
  quota_bytes BIGINT NOT NULL,
  used_bytes BIGINT NOT NULL DEFAULT 0,
  active_receivers INTEGER NOT NULL DEFAULT 0,
  max_receivers INTEGER NOT NULL DEFAULT 3,
  password_protected BOOLEAN NOT NULL DEFAULT FALSE,
  password_salt VARCHAR(64),
  password_hash VARCHAR(128),
  relay_endpoint VARCHAR(160) NOT NULL,
  last_heartbeat_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_senders_active ON senders (status, last_heartbeat_at);

CREATE TABLE IF NOT EXISTS sessions (
  session_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  sender_id VARCHAR(128) NOT NULL REFERENCES senders(sender_id) ON DELETE CASCADE,
  receiver_uid VARCHAR(128) NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
  status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
  allocated_mbps DOUBLE PRECISION NOT NULL DEFAULT 0,
  bytes_used BIGINT NOT NULL DEFAULT 0,
  ping_ms INTEGER NOT NULL DEFAULT -1,
  started_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  ended_at TIMESTAMPTZ
);

CREATE TABLE IF NOT EXISTS vpn_nodes (
  node_id VARCHAR(32) PRIMARY KEY,
  name VARCHAR(64) NOT NULL,
  country VARCHAR(64) NOT NULL,
  public_host VARCHAR(128) NOT NULL,
  port INTEGER NOT NULL DEFAULT 51820,
  protocol VARCHAR(32) NOT NULL DEFAULT 'WireGuard/SOCKS5',
  wg_public_key VARCHAR(64),
  healthy BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE IF NOT EXISTS carrier_zero_rating_whitelist (
  id SERIAL PRIMARY KEY,
  mcc_mnc VARCHAR(10) NOT NULL UNIQUE,
  operator_name VARCHAR(64) NOT NULL,
  whitelisted_bootstrap_host VARCHAR(128) NOT NULL,
  approved_partner BOOLEAN NOT NULL DEFAULT FALSE,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
