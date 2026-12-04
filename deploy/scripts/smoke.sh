#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${1:-http://127.0.0.1:8080}"
SMOKE_DEMO_CHECK="${SMOKE_DEMO_CHECK:-true}"

echo "==> Smoke testing ExamForge at ${BASE_URL}"

for i in $(seq 1 30); do
  readiness_body="$(curl -fsS "${BASE_URL}/api/actuator/health/readiness" || true)"
  if grep -F '"UP"' <<< "${readiness_body}" >/dev/null; then
    echo "Readiness probe UP"
    break
  fi
  if [ "$i" -eq 30 ]; then
    echo "ERROR: readiness probe did not become UP in time" >&2
    exit 1
  fi
  sleep 2
done

# Prometheus metrics endpoint must return 200 with JVM metrics
prom_body="$(curl -fsS "${BASE_URL}/api/actuator/prometheus")"
if ! grep -F "jvm_memory_used_bytes" <<< "${prom_body}" >/dev/null; then
  echo "ERROR: Prometheus endpoint missing jvm_memory_used_bytes" >&2
  exit 1
fi
echo "Prometheus metrics OK"

# Login page renders with security headers
login_headers="$(curl -fsSI "${BASE_URL}/login")"
if ! grep -Fi "X-Content-Type-Options: nosniff" <<< "${login_headers}" >/dev/null; then
  echo "ERROR: Missing X-Content-Type-Options header" >&2
  exit 1
fi
if ! grep -Fi "X-Frame-Options: DENY" <<< "${login_headers}" >/dev/null; then
  echo "ERROR: Missing X-Frame-Options header" >&2
  exit 1
fi
login_body="$(curl -fsS "${BASE_URL}/login")"
if ! grep -F "ExamForge" <<< "${login_body}" >/dev/null; then
  echo "ERROR: /login page did not contain ExamForge" >&2
  exit 1
fi
echo "Login page & security headers OK"

# Unauthenticated API access must return 401
unauth_code="$(curl -s -o /dev/null -w '%{http_code}' "${BASE_URL}/api/v1/auth/me")"
if [ "${unauth_code}" != "401" ]; then
  echo "ERROR: Expected 401 for unauthenticated /api/v1/auth/me, got ${unauth_code}" >&2
  exit 1
fi
echo "Unauthenticated 401 guard OK"

if [ "${SMOKE_DEMO_CHECK}" = "true" ]; then
  login_json="$(curl -fsS -H 'Content-Type: application/json' \
    -d '{"email":"student1@examforge.local","password":"Demo1234!"}' \
    "${BASE_URL}/api/v1/auth/login")"
  if ! grep -F '"accessToken"' <<< "${login_json}" >/dev/null; then
    echo "ERROR: Demo login did not return accessToken" >&2
    exit 1
  fi
  echo "Demo student login OK"
fi

echo "==> All smoke checks passed"
