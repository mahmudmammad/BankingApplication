#!/bin/bash
set -euo pipefail
export PATH="$PATH:/opt/homebrew/bin:/usr/local/bin"
cd "$(dirname "$0")"
for tool in curl jq openssl; do
    command -v "$tool" >/dev/null || { echo "Missing $tool. Install it before running this demo."; exit 1; }
done
api="http://127.0.0.1:$(sh scripts/local-port.sh BANKING_PORT 8080)"
grafana="http://127.0.0.1:$(sh scripts/local-port.sh GRAFANA_PORT 3000)"
dashboard="$grafana/d/banking?from=now-5m&to=now&refresh=5s"
curl_local() {
    curl -q --noproxy '*' --connect-timeout 2 --max-time 15 -sS "$@"
}
ready() {
    curl_local -f "$grafana/api/health" >/dev/null 2>&1 || return 1
    local path status
    for path in /customers/me /accounts/00000000-0000-0000-0000-000000000001 /api/transactions/00000000-0000-0000-0000-000000000001; do
        status=$(curl_local -o /dev/null -w '%{http_code}' "$api$path") || return 1
        [[ "$status" == 401 ]] || return 1
    done
    [[ $(curl_local -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json' -d '{}' "$api/auth/login") == 400 ]]
}
if ! ready; then
    echo "Starting the monitored banking stack..."
    docker compose -f compose.yaml -f compose.observability.yaml --profile stack up -d --build
    deadline=$((SECONDS + 240))
    until ready; do
        if (( SECONDS >= deadline )); then
            echo "Services did not become ready. Check Compose logs and port overrides."
            exit 1
        fi
        sleep 4
    done
fi

umask 077
workdir=$(mktemp -d)
trap 'rm -f "$workdir/body" "$workdir/headers" "$workdir/auth"; rmdir "$workdir"' EXIT
trap 'exit 130' INT TERM
touch "$workdir/auth"
count=0
request() {
    local path=$1 body=${2:-} expected=${3:-2??} status trace
    local args=(-H "@$workdir/auth" -D "$workdir/headers" -o "$workdir/body" -w '%{http_code}')
    if [[ -n "$body" ]]; then
        args+=(-H 'Content-Type: application/json' --data-binary @-)
    fi
    if [[ "$path" == /transfers ]]; then
        args+=(-H "Idempotency-Key: demo-$run_id-$count")
    fi
    status=$(curl_local "${args[@]}" "$api$path" <<<"$body")
    trace=$(awk 'tolower($1)=="x-trace-id:" {print $2}' "$workdir/headers" | tr -d '\r')
    count=$((count + 1))
    printf '%4d  %s  %-48s  %s\n' "$count" "$status" "${path//????????-????-????-????-????????????/:id}" "${trace:-no-trace}"
    if [[ "$status" != $expected ]]; then
        echo "Unexpected HTTP $status. Stopping demo."
        exit 1
    fi
}

echo "Dashboard: $dashboard"
if [[ $(uname) == Darwin ]]; then open "$dashboard" || true; fi
run_id=$(openssl rand -hex 8)
credentials=$(printf '{"username":"grafana_%s","password":"%s"}' "$run_id" "$(openssl rand -hex 16)")
request /auth/register "$credentials"
request /auth/login "$credentials"
unset credentials
jq -er '"Authorization: Bearer " + (.accessToken | select(type=="string" and length>0))' "$workdir/body" > "$workdir/auth"
request /customers '{"displayName":"Grafana Demo"}'
customer=$(jq -er '.id // empty' "$workdir/body")
request /accounts "{\"customerId\":\"$customer\",\"accountType\":\"CURRENT\"}"
source=$(jq -er '.id // empty' "$workdir/body")
request /accounts "{\"customerId\":\"$customer\",\"accountType\":\"SAVINGS\"}"
destination=$(jq -er '.id // empty' "$workdir/body")
transfer="{\"sourceAccountId\":\"$source\",\"destinationAccountId\":\"$destination\",\"amount\":1}"
echo "Generating five minutes of traffic. HTTP 403 and 409 are expected. Press Ctrl+C to stop."
deadline=$((SECONDS + 300))
round=0
while (( SECONDS < deadline )); do
    request /customers/me
    request "/accounts/$source"
    request "/accounts/$destination/transactions"
    if (( round % 3 == 0 )); then
        request "/customers/$customer/accounts"
        request /transfers "$transfer" 409
    fi
    if (( round % 5 == 0 )); then request /api/audit '' 403; fi
    round=$((round + 1))
    sleep $((1 + round / 5 % 3))
done
echo "Complete. Sent $count requests. The stack is still running."
