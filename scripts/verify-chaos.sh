#!/usr/bin/env bash
set -euo pipefail

BATCH_SIZE="${BATCH_SIZE:-30}"
WORKER_SCALE="${WORKER_SCALE:-3}"
CLAIM_IDLE_MS="${WORKER_CLAIM_IDLE_MS:-5000}"
API_URL="${API_URL:-http://127.0.0.1:8080}"
MAILPIT_URL="${MAILPIT_URL:-http://127.0.0.1:${MAILPIT_UI_PORT:-8025}}"
TIMEOUT_SECONDS="${CHAOS_TIMEOUT_SECONDS:-90}"
KEEP_UP="${1:-}"
CORRELATION_ID="chaos-proof-$(date +%s)"
if python3 --version >/dev/null 2>&1; then
  PYTHON_BIN="python3"
else
  PYTHON_BIN="python"
fi

cleanup() {
  if [[ "$KEEP_UP" != "--keep-up" ]]; then
    echo "[chaos] Tearing down Docker Compose stack..."
    docker compose down -v --remove-orphans >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT

wait_for_url() {
  local url="$1"
  local label="$2"
  local elapsed=0
  while (( elapsed < TIMEOUT_SECONDS )); do
    if curl -fsS "$url" >/dev/null 2>&1; then
      return 0
    fi
    sleep 2
    elapsed=$((elapsed + 2))
  done
  echo "[chaos] Timed out waiting for ${label} at ${url}" >&2
  return 1
}

echo "[chaos] Ensuring clean Docker Compose state..."
docker compose down -v --remove-orphans >/dev/null 2>&1 || true

echo "[chaos] Starting Postyard stack with --scale delivery-worker=${WORKER_SCALE} (WORKER_CLAIM_IDLE_MS=${CLAIM_IDLE_MS}ms)..."
WORKER_CLAIM_IDLE_MS="$CLAIM_IDLE_MS" docker compose up -d --build --scale "delivery-worker=${WORKER_SCALE}"

wait_for_url "${API_URL}/actuator/health" "dispatch-api"
wait_for_url "${MAILPIT_URL}/readyz" "mailpit"

echo "[chaos] Waiting for ${WORKER_SCALE} active delivery-worker heartbeats..."
elapsed=0
while (( elapsed < TIMEOUT_SECONDS )); do
  active_workers=$(curl -fsS "${API_URL}/api/workers" | "$PYTHON_BIN" -c "import json,sys; print(len(json.load(sys.stdin)['workers']))" | tr -d '\r')
  if (( active_workers >= WORKER_SCALE )); then
    break
  fi
  sleep 2
  elapsed=$((elapsed + 2))
done
if (( active_workers < WORKER_SCALE )); then
  echo "[chaos] Expected ${WORKER_SCALE} workers, saw ${active_workers}" >&2
  docker compose logs --tail=60 delivery-worker dispatch-api >&2 || true
  exit 1
fi
echo "[chaos] ${active_workers} worker replicas reporting live heartbeats."

curl -fsS -X DELETE "${MAILPIT_URL}/api/v1/messages" >/dev/null || true

victim_container=$(docker compose ps -q delivery-worker | head -n 1)
if [[ -z "$victim_container" ]]; then
  echo "[chaos] Could not resolve a delivery-worker container ID." >&2
  exit 1
fi

echo "[chaos] Dispatching ${BATCH_SIZE}-email batch (X-Correlation-ID: ${CORRELATION_ID})..."
curl -fsS -X POST "${API_URL}/api/messages/batch" \
  -H "Content-Type: application/json" \
  -H "X-Correlation-ID: ${CORRELATION_ID}" \
  -d "{\"recipient\":\"chaos@postyard.local\",\"subject\":\"Chaos Recovery Proof\",\"body\":\"Verifying XPENDING/XCLAIM zero-loss delivery\",\"count\":${BATCH_SIZE},\"simulateFailure\":false}" \
  >/dev/null

echo "[chaos] Executing SIGKILL (docker kill + rm) on worker container ${victim_container:0:12} mid-flight..."
docker kill "$victim_container" >/dev/null
docker rm -f "$victim_container" >/dev/null 2>&1 || true

echo "[chaos] Polling PostgreSQL state and Mailpit inbox for ${BATCH_SIZE}/${BATCH_SIZE} zero-loss recovery..."
elapsed=0
sent_count=0
dlq_count=0
mailpit_count=0
while (( elapsed < TIMEOUT_SECONDS )); do
  read -r sent_count dlq_count < <(
    curl -fsS "${API_URL}/api/workers" | "$PYTHON_BIN" -c "import json,sys; m=json.load(sys.stdin)['metrics']; print(m['sentCount'], m['deadLetterCount'])" | tr -d '\r'
  )
  mailpit_count=$(curl -fsS "${MAILPIT_URL}/api/v1/messages?limit=1" | "$PYTHON_BIN" -c "import json,sys; print(json.load(sys.stdin).get('total', 0))" | tr -d '\r')
  echo "[chaos] t=${elapsed}s | DB SENT=${sent_count}/${BATCH_SIZE} | DB DLQ=${dlq_count} | Mailpit=${mailpit_count}/${BATCH_SIZE}"
  if (( sent_count >= BATCH_SIZE && mailpit_count >= BATCH_SIZE )); then
    break
  fi
  sleep 3
  elapsed=$((elapsed + 3))
done

if (( sent_count < BATCH_SIZE || mailpit_count != BATCH_SIZE || dlq_count != 0 )); then
  echo "[chaos] FAILED: expected SENT>=${BATCH_SIZE}, Mailpit==${BATCH_SIZE}, DLQ==0; got SENT=${sent_count}, Mailpit=${mailpit_count}, DLQ=${dlq_count}" >&2
  docker compose logs --tail=60 dispatch-api delivery-worker >&2 || true
  exit 1
fi

echo "[chaos] PASSED: ${mailpit_count}/${BATCH_SIZE} emails delivered to Mailpit with 0 lost and 0 duplicates after SIGKILL on ${victim_container:0:12}."
