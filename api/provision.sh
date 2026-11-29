#!/usr/bin/env bash
# Installs or updates cunner-api on the voice VM (Ubuntu 24.04), beside the voice bridge it talks to over
# localhost. Run as root by Azure Run Command (`az vm run-command invoke ... --command-id RunShellScript`, wrapped in
# `bash -s <<'EOF' ... EOF` because Run Command uses sh); safe to rerun.
#   CUNNER_TGZ_B64  base64 of a tar.gz of the cunner/ package directory (made by deploy.sh)
#   VAULT           Key Vault holding bridge-token (the shared token the bridge checks)
#   VOICE_FROM      the line's number, E.164
#   SPOKEN_NAME     how the voice should spell "Cunner" to say it right (default Sanna)
#   INTEGRITY_MODE  off | google (google also needs play-integrity-key in the vault: the service-account JSON)
# Nothing here listens on a public address: the API is reached through the Cloudflare Tunnel already on the VM.
set -euo pipefail
export DEBIAN_FRONTEND=noninteractive
: "${CUNNER_TGZ_B64:?}" "${VAULT:?}" "${VOICE_FROM:?}"
INTEGRITY_MODE=${INTEGRITY_MODE:-off}

apt-get install -y -q python3-cryptography >/dev/null

TOK=$(curl -s -H Metadata:true "http://169.254.169.254/metadata/identity/oauth2/token?api-version=2018-02-01&resource=https%3A%2F%2Fvault.azure.net" | python3 -c 'import json,sys;print(json.load(sys.stdin)["access_token"])')
secret() { curl -s -H "Authorization: Bearer $TOK" "https://$VAULT.vault.azure.net/secrets/$1?api-version=7.4" | python3 -c 'import json,sys;print(json.load(sys.stdin)["value"],end="")'; }
BRIDGE_TOKEN=$(secret bridge-token)

id -u cunner >/dev/null 2>&1 || useradd --system --home /var/lib/cunner --shell /usr/sbin/nologin cunner
install -d -o root -g root -m 755 /opt/cunner-api
rm -rf /opt/cunner-api/cunner
echo "$CUNNER_TGZ_B64" | base64 -d | tar -xzf - -C /opt/cunner-api
chmod -R a+rX /opt/cunner-api
install -d -o cunner -g cunner -m 750 /var/lib/cunner
install -d -o root -g cunner -m 750 /etc/cunner-api

umask 027
{
  echo "VOICE_API_BASE=http://127.0.0.1:8088"
  echo "VOICE_ACCOUNT=cunner"
  echo "VOICE_TOKEN=$BRIDGE_TOKEN"
  echo "VOICE_FROM=$VOICE_FROM"
  # callbacks from the bridge stay on the box; the signature covers this URL, so both sides use the same one
  echo "PUBLIC_URL=http://127.0.0.1:8090"
  echo "DB_PATH=/var/lib/cunner/cunner.db"
  echo "INTEGRITY_MODE=$INTEGRITY_MODE"
  echo "PACKAGE_NAME=com.sequrin.cunner"
  echo "SPOKEN_NAME=${SPOKEN_NAME:-Sanna}"
  if [ "$INTEGRITY_MODE" = google ]; then
    secret play-integrity-key > /etc/cunner-api/play-integrity.json
    chown root:cunner /etc/cunner-api/play-integrity.json && chmod 640 /etc/cunner-api/play-integrity.json
    echo "INTEGRITY_SERVICE_ACCOUNT=/etc/cunner-api/play-integrity.json"
    [ -n "${INTEGRITY_CERT_SHA256:-}" ] && echo "INTEGRITY_CERT_SHA256=$INTEGRITY_CERT_SHA256"
  fi
} > /etc/cunner-api/env
chown root:cunner /etc/cunner-api/env && chmod 640 /etc/cunner-api/env

cat > /etc/systemd/system/cunner-api.service <<'UNIT'
[Unit]
Description=Cunner API (distress calls)
After=network-online.target
Wants=network-online.target

[Service]
User=cunner
Group=cunner
EnvironmentFile=/etc/cunner-api/env
WorkingDirectory=/opt/cunner-api
ExecStart=/usr/bin/python3 -m cunner.server
Restart=always
RestartSec=3
NoNewPrivileges=yes
ProtectSystem=strict
ReadWritePaths=/var/lib/cunner
ProtectHome=yes
PrivateTmp=yes

[Install]
WantedBy=multi-user.target
UNIT

systemctl daemon-reload && systemctl enable -q cunner-api && systemctl restart cunner-api
unset BRIDGE_TOKEN TOK
sleep 3
echo "cunner-api: $(systemctl is-active cunner-api)"
curl -s http://127.0.0.1:8090/health; echo
journalctl -u cunner-api -n 5 --no-pager -o cat
