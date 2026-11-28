#!/usr/bin/env bash
# OA-02 operator-local read-only verification. No service/DB mutations.
set -euo pipefail
cd "$(dirname "$0")/.."
action="${1:-}"
if [[ "$action" != gateway && "$action" != check && "$action" != offline ]]; then
  echo "Usage: bash scripts/oa02-payment-metrics-check.sh {gateway|check|offline}" >&2
  exit 2
fi

if [[ "$action" == gateway ]]; then
  # Compose service label avoids assumptions about container IDs or project names.
  id="$(docker compose -f docker-compose.yml ps -q fraud-service)"
  [[ -n "$id" ]] || { echo "Root Compose fraud-service is not running" >&2; exit 1; }
  gateway="$(docker inspect "$id" | python3 -c '
import ipaddress, json, sys
networks=json.load(sys.stdin)[0]["NetworkSettings"]["Networks"]
candidates=[]
for name, net in networks.items():
    address=net.get("Gateway")
    if not address:
        continue
    ip=ipaddress.ip_address(address)
    if ip.is_private and not ip.is_loopback and not ip.is_unspecified:
        candidates.append((name,address))
if len(candidates)!=1:
    raise SystemExit(f"Expected exactly one private Docker network gateway; found {len(candidates)}")
print(candidates[0][1])
')"
  # Output is a single IP to be captured in a shell variable. Never eval content.
  printf '%s\n' "$gateway"
  exit 0
fi

query() {
  local expression="$1"
  curl -fsS --max-time 5 --get "http://127.0.0.1:9090/api/v1/query" \
      --data-urlencode "query=$expression"
}
verify() {
  local expression="$1" expected="$2"
  query "$expression" | python3 -c '
import json, math, sys
expression=sys.argv[1]; expected=sys.argv[2]
response=json.load(sys.stdin)
assert response.get("status")=="success", "Prometheus query failed"
rows=response.get("data",{}).get("result",[])
assert len(rows)==1, "Expected exactly one Prometheus target/series"
value=float(rows[0]["value"][1])
assert math.isfinite(value), "Nonfinite sample"
if expected=="positive":
    assert value>0, "No observed payment activity"
else:
    assert value==float(expected), f"Expected {expected}, got {value}"
print(f"OA-02 PASS: {expression.split(chr(123))[0]} = {value}")
' "$expression" "$expected"
}

if [[ "$action" == check ]]; then
  verify 'up{job="payment-integration"}' 1
  verify 'payment_iso_requests_total{job="payment-integration",mti="0200"}' positive
  # The original fraud target must remain intact.
  verify 'up{job="fraud-service"}' 1
else
  # Run only AFTER manually stopping the disposable/local exporter (not the DB).
  # This is not a payment count and must not be interpreted as a success.
  verify 'up{job="payment-integration"}' 0
fi
