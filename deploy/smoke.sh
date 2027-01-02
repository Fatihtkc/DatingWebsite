#!/usr/bin/env bash
# Checks a running deployment from this machine: bash deploy/smoke.sh
# Talks to Caddy on localhost under the public host name, so DNS need not point here yet.
set -uo pipefail
cd "$(dirname "$0")"
value() { sed -n "s/^$1=//p" .env | tail -n 1; }
host="$(value SITE_HOST)"; port="$(value HTTPS_PORT)"; port="${port:-443}"; http="$(value HTTP_PORT)"; http="${http:-80}"
failures=0
check() { if [[ "$2" == "$3" ]]; then echo "  ok    $1"; else echo "  FAIL  $1 (expected $3, got $2)"; failures=$((failures + 1)); fi; }
call() { curl -sk --max-time 10 --resolve "$host:$port:127.0.0.1" --resolve "$host:$http:127.0.0.1" "$@"; }
code() { call -o /dev/null -w '%{http_code}' "$@"; }
site="https://$host:$port"

check "the app is served"                              "$(code "$site/")" 200
check "a client-side route gets the app"               "$(code "$site/app/discover")" 200
check "a missing asset is a 404, not the app"          "$(code "$site/assets/none.js")" 404
check "http is redirected to https"                    "$(code "http://$host:$http/")" 308
check "the API answers and the database is reached"    "$(code -X POST -H 'Content-Type: application/json' -d '{"email":"smoke@soulm.test","username":"smoke_check"}' "$site/api/users/check-user")" 200
check "a protected endpoint asks for a login"          "$(code "$site/api/users/profile")" 401
check "an unknown photo is a 404"                      "$(code "$site/uploads/00000000-0000-0000-0000-000000000000.jpg")" 404
check "the chat socket endpoint is reachable"          "$(code "$site/chat/info")" 200
check "metrics are not reachable from outside"         "$(call "$site/actuator/prometheus" | grep -c '^# HELP')" 0
check "a Content-Security-Policy is sent"              "$(call -I "$site/" | grep -ci '^content-security-policy:')" 1
check "the backend is ready"                           "$(docker compose exec -T backend curl -s http://localhost:8090/actuator/health/readiness | tr -d ' ' | grep -c '"status":"UP"')" 1
check "Prometheus scrapes the backend"                 "$(for _ in 1 2 3 4 5 6 7 8; do r="$(docker compose exec -T prometheus wget -qO- 'http://localhost:9090/api/v1/query?query=up%7Bjob%3D%22backend%22%7D' | grep -c '"1"\]')"; [[ "$r" == 1 ]] && break; sleep 5; done; echo "$r")" 1
check "the alert rules are loaded"                     "$(docker compose exec -T prometheus wget -qO- http://localhost:9090/api/v1/rules | grep -c BackendDown)" 1
check "Grafana has the dashboard"                      "$(docker compose exec -T grafana sh -c 'wget -qO- "http://admin:$GF_SECURITY_ADMIN_PASSWORD@localhost:3000/api/dashboards/uid/soulm"' | grep -c '"title":"SoulM"')" 1

if [[ $failures -gt 0 ]]; then echo "$failures check(s) failed."; exit 1; fi
echo "All checks passed."
