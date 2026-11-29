#!/usr/bin/env bash
# Deploys the API to the voice VM from this Mac with Azure Run Command (the VM has no inbound access).
# Usage: api/deploy.sh [INTEGRITY_MODE]   (defaults to the mode in api/.deploy.env or off)
# Needs: az logged into the subscription that holds the VM, and api/.deploy.env with
#   RG=<resource group> VM=<vm name> VAULT=<key vault> VOICE_FROM=<line number E.164>
# .deploy.env is git-ignored: it names infrastructure that stays private.
set -euo pipefail
cd "$(dirname "$0")"
# shellcheck disable=SC1091
source .deploy.env
MODE=${1:-${INTEGRITY_MODE:-off}}
TGZ=$(tar -czf - --exclude='__pycache__' cunner | base64 | tr -d '\n')
SCRIPT=$(cat provision.sh)
az vm run-command invoke -g "$RG" -n "$VM" --command-id RunShellScript --scripts "export CUNNER_TGZ_B64='$TGZ' VAULT='$VAULT' VOICE_FROM='$VOICE_FROM' INTEGRITY_MODE='$MODE' INTEGRITY_CERT_SHA256='${INTEGRITY_CERT_SHA256:-}' SPOKEN_NAME='${SPOKEN_NAME:-Sanna}'
bash -s <<'PROVISION'
$SCRIPT
PROVISION" --query 'value[0].message' -o tsv
