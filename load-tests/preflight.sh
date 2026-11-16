#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# OpenAutomate — Phase 11K macOS Preflight Verification Gate
# Authoritative runbook script with secure password handling
# ==============================================================================

HOST="${OPENAUTOMATE_BASE_URL:-https://egov-oam.pune.cdac.in}"
# Strip protocol prefix for host-level checks
HOSTNAME=$(echo "$HOST" | sed -E 's|^https?://||' | sed -E 's|:[0-9]+$||')
if [[ -f "load-tests/certs/ca.crt" ]]; then
  CA_CERT="load-tests/certs/ca.crt"
elif [[ -n "${SSL_CERT_FILE:-}" && -f "${SSL_CERT_FILE}" ]]; then
  CA_CERT="${SSL_CERT_FILE}"
else
  CA_CERT="load-tests/certs/ca.crt"
fi
EMAIL="${OPENAUTOMATE_DEVADMIN_EMAIL:-openautomate_devadmin@cdac.in}"

echo "======================================================================"
echo " OpenAutomate Phase 11K Preflight Validation Gate"
echo " Target Host: $HOSTNAME"
echo " CA Cert:     $CA_CERT"
echo " User Email:  $EMAIL"
echo "======================================================================"

# Verify CA Cert exists
if [[ ! -f "$CA_CERT" ]]; then
  echo "[-] ERROR: CA Certificate not found at: $CA_CERT" >&2
  exit 1
fi

# Ensure password is provided via env
if [[ -z "${OPENAUTOMATE_DEVADMIN_PASSWORD:-}" ]]; then
  printf "Enter DevAdmin Password: "
  read -s -r OPENAUTOMATE_DEVADMIN_PASSWORD
  echo ""
  export OPENAUTOMATE_DEVADMIN_PASSWORD
fi

# 1. DNS Resolution
echo "[1/5] Checking DNS Resolution..."
RESOLVED_IP=$(dscacheutil -q host -a name "$HOSTNAME" | awk '/^ip_address:/ {print $2; exit}')
if [[ -z "$RESOLVED_IP" ]]; then
  RESOLVED_IP=$(dig +short "$HOSTNAME" | tail -n 1)
fi
echo "      Resolved: $HOSTNAME -> $RESOLVED_IP"

# 2. TCP Reachability on Port 443
echo "[2/5] Checking TCP Port 443 Reachability..."
nc -z -v -w 3 "$HOSTNAME" 443

# 3. Strict HTTPS & Ingress /healthz
echo "[3/5] Validating Strict HTTPS Ingress (/healthz)..."
HEALTH_RESP=$(curl --cacert "$CA_CERT" -fsS "https://${HOSTNAME}/healthz")
echo "      Response: $HEALTH_RESP (200 OK)"

# 4. Actuator Health
echo "[4/5] Checking Spring Boot Actuator Health (/actuator/health)..."
ACTUATOR_STATUS=$(curl --cacert "$CA_CERT" -fsS "https://${HOSTNAME}/actuator/health" | python3 -c "import sys, json; print(json.load(sys.stdin).get('status', 'UNKNOWN'))")
echo "      Actuator Status: $ACTUATOR_STATUS"

# 5. Secure Authentication Preflight (Zero Process Argument Exposure)
echo "[5/5] Performing Secure DevAdmin Authentication Preflight..."

COOKIE_JAR=$(mktemp /tmp/oa-preflight-cookie-XXXXXX.txt)
PAYLOAD_FILE=$(mktemp /tmp/oa-preflight-payload-XXXXXX.json)
chmod 0600 "$COOKIE_JAR" "$PAYLOAD_FILE"

# Guarantee cleanup of sensitive temporary files on exit, interruption, or failure
cleanup() {
  rm -f "$COOKIE_JAR" "$PAYLOAD_FILE"
}
trap cleanup EXIT INT TERM HUP

# Fetch CSRF Token
CSRF_JSON=$(curl --cacert "$CA_CERT" -c "$COOKIE_JAR" -fsS "https://${HOSTNAME}/api/v1/auth/csrf")
CSRF_TOKEN=$(echo "$CSRF_JSON" | python3 -c "import sys, json; print(json.load(sys.stdin).get('token', ''))")

if [[ -z "$CSRF_TOKEN" ]]; then
  echo "[-] ERROR: Failed to extract CSRF token from endpoint" >&2
  exit 1
fi

# Securely write JSON payload to 0600 temporary file without expanding on CLI
PAYLOAD_FILE="$PAYLOAD_FILE" python3 -c "
import json, os
data = {
    'email': os.environ.get('OPENAUTOMATE_DEVADMIN_EMAIL', 'openautomate_devadmin@cdac.in'),
    'password': os.environ.get('OPENAUTOMATE_DEVADMIN_PASSWORD', '')
}
with open(os.environ.get('PAYLOAD_FILE'), 'w') as f:
    json.dump(data, f)
"

# Execute POST with --data-binary @$PAYLOAD_FILE (password never appears in process list / argv)
AUTH_HTTP_STATUS=$(curl --cacert "$CA_CERT" \
  -b "$COOKIE_JAR" -c "$COOKIE_JAR" \
  -s -o /tmp/oa-auth-resp.json -w "%{http_code}" \
  -X POST "https://${HOSTNAME}/api/v1/auth/login" \
  -H "Content-Type: application/json" \
  -H "X-XSRF-TOKEN: $CSRF_TOKEN" \
  --data-binary @"$PAYLOAD_FILE")

if [[ "$AUTH_HTTP_STATUS" != "200" ]]; then
  echo "[-] ERROR: Authentication failed with HTTP status: $AUTH_HTTP_STATUS" >&2
  rm -f /tmp/oa-auth-resp.json
  exit 1
fi

# Validate authenticated roles without logging tokens or session IDs
AUTH_USER_INFO=$(python3 -c "
import json
with open('/tmp/oa-auth-resp.json') as f:
    d = json.load(f)
print('User:', d.get('email'), '| Roles:', ', '.join(d.get('roles', [])))
")
rm -f /tmp/oa-auth-resp.json

echo "      Authentication Successful: $AUTH_USER_INFO"
echo "======================================================================"
echo " [PASS] ALL PREFLIGHT VALIDATION GATES COMPLETED SUCCESSFULLY"
echo "======================================================================"
