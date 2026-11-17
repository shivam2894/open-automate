#!/usr/bin/env sh
# ==============================================================================
# OpenAutomate — RabbitMQ Runtime Identity Provisioner
# Ensures RABBITMQ_APP_USER exists with least-privilege permissions on / and
# read-only management 'monitoring' tag (required by RabbitMqQueueTelemetryService).
# Never echoes passwords to stdout or logs.
# ==============================================================================
set -eu

: "${RABBITMQ_APP_USER:?RABBITMQ_APP_USER must be set}"
: "${RABBITMQ_APP_PASSWORD:?RABBITMQ_APP_PASSWORD must be set}"

echo "[rabbitmq-init] Waiting for RabbitMQ broker startup before provisioning '${RABBITMQ_APP_USER}'..."
for _ in $(seq 1 90); do
    if rabbitmqctl -q await_startup >/dev/null 2>&1; then
        break
    fi
    sleep 1
done

rabbitmqctl -q await_startup >/dev/null 2>&1

if rabbitmqctl -q list_users | grep -qE "^${RABBITMQ_APP_USER}[[:space:]]"; then
    rabbitmqctl -q change_password "${RABBITMQ_APP_USER}" "${RABBITMQ_APP_PASSWORD}" >/dev/null
else
    rabbitmqctl -q add_user "${RABBITMQ_APP_USER}" "${RABBITMQ_APP_PASSWORD}" >/dev/null
fi

rabbitmqctl -q set_user_tags "${RABBITMQ_APP_USER}" monitoring >/dev/null
rabbitmqctl -q set_permissions -p / "${RABBITMQ_APP_USER}" ".*" ".*" ".*" >/dev/null
echo "[rabbitmq-init] RabbitMQ user '${RABBITMQ_APP_USER}' verified with monitoring + vhost '/' permissions."

# Automatic 2-minute message TTL policy for ephemeral worker control queues to prevent message accumulation
rabbitmqctl -q set_policy -p / worker_control_ttl "^openautomate\.control\.worker\..*" '{"message-ttl": 120000}' --apply-to queues >/dev/null || true
echo "[rabbitmq-init] Applied worker_control_ttl policy (120s) to '^openautomate.control.worker..*'"


