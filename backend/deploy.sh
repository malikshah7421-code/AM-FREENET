#!/usr/bin/env bash
set -euo pipefail
echo "Deploying AM Freenet Gateway, SOCKS5 Relay, and PostgreSQL..."
docker compose up -d --build
echo "Health check:"
curl -fsS http://127.0.0.1:8080/health || true
