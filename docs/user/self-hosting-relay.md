# Self-Hosting the Relay (`apps/relay`)

`apps/relay` is a lightweight Node.js ≥ 24 service that lets your Sora Android devices and Desktop workstations discover each other, route bot sessions, `super-worker` tasks, and `mesh-v2` Orch host handovers, transfer workspace files, and synchronize shared **Memory v3** state. It never runs models, executes tools, or stores provider API keys.

## 1. Run with Docker (Recommended)

Container images are published to GitHub Container Registry on every `relay-v*` tag:

```bash
docker run -d \
  --name sora-relay \
  --restart unless-stopped \
  -p 8443:8443 \
  -v sora-relay-data:/data \
  ghcr.io/sadami3066/sora-relay:latest
```

Inspect container logs on first startup to copy the one-time **account login secret**:

```bash
docker logs sora-relay
```

For internet-facing deployments, terminate TLS behind a reverse proxy (Caddy/Nginx) or supply cert/CA files via `SORA_CERT`, `SORA_KEY`, and `SORA_CA`.

## 2. Run from Source (Node.js ≥ 24)

```bash
git clone https://github.com/Sadami3066/Sora.git
cd Sora
pnpm install

# Quick LAN setup: generates self-signed TLS certs, starts relay, prints pairing URL + login secret
./apps/relay/scripts/dev-relay.sh
```

Or invoke directly with environment variables (`SORA_*` preferred, automatic fallback to `SUPERPI_*` for existing deployments):

```bash
SORA_HOST=0.0.0.0 \
SORA_PORT=8443 \
SORA_DATA_DIR=/opt/sora-relay/data \
SORA_CERT=/opt/sora-relay/certs/server.crt \
SORA_KEY=/opt/sora-relay/certs/server.key \
SORA_CA=/opt/sora-relay/certs/ca.crt \
pnpm --filter @sora/relay start
```

### Generate LAN / Custom TLS Certificates

```bash
SORA_CERT_IPS="192.168.1.50" ./apps/relay/scripts/gen-cert.sh ./certs
```

`gen-cert.sh` creates `ca.crt`, `server.crt`, `server.key`, and `fingerprint.txt` containing the pinned SHA-256 CA fingerprint expected by Sora pairing links.

### Example systemd Unit (`sora-relay.service`)

```ini
[Unit]
Description=Sora Relay Service
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
WorkingDirectory=/opt/sora-relay/apps/relay
Environment=SORA_HOST=0.0.0.0
Environment=SORA_PORT=443
Environment=SORA_DATA_DIR=/opt/sora-relay/data
Environment=SORA_CERT=/opt/sora-relay/certs/server.crt
Environment=SORA_KEY=/opt/sora-relay/certs/server.key
Environment=SORA_CA=/opt/sora-relay/certs/ca.crt
ExecStart=/usr/bin/node src/server/index.ts
Restart=always
RestartSec=3

[Install]
WantedBy=multi-user.target
```

When migrating an existing `/opt/superpi-relay` installation, preserve your `data/` directory and `certs/` files verbatim so existing paired devices keep their trust fingerprint and device tokens without re-pairing.

## 3. Environment Variables

| Variable | Fallback | Default | Purpose |
|---|---|---|---|
| `SORA_HOST` | `SUPERPI_HOST` | `0.0.0.0` | Listen address |
| `SORA_PORT` | `SUPERPI_PORT` | `8443` | Listen port (`0` for ephemeral test port) |
| `SORA_DATA_DIR` | `SUPERPI_DATA_DIR` | `./data` (`data/`) | SQLite (`relay.db`) storage directory |
| `SORA_CERT` | `SUPERPI_CERT` | unset | Server TLS certificate PEM path |
| `SORA_KEY` | `SUPERPI_KEY` | unset | Server TLS private key PEM path |
| `SORA_CA` | `SUPERPI_CA` | unset | CA certificate PEM returned at `GET /v1/ca` for fingerprint pinning |
| `SORA_PUBLIC_ORIGIN` | `SUPERPI_PUBLIC_ORIGIN` | unset | Public `https://...` origin advertised in pairing links |
| `SORA_LAN_ORIGIN` | `SUPERPI_LAN_ORIGIN` | unset | LAN `https://...` origin advertised in pairing links |

## 4. Health & Pairing

- Health check: `GET /v1/health` returns `version`, `protocolVersion`, CA `fingerprint`, and server `capabilities`.
- Pair your first device using `https://<host>:<port>/#fp=<sha256>` (or QR code) plus the one-time **login secret**.
- Additional phones or desktops pair using short-lived pairing codes generated from any paired device without exposing the master secret.
- On Android, when remote device hosting is enabled, exempt Sora from aggressive battery optimization so WebSocket presence stays reliable.
