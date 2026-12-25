#!/bin/sh
# Run against the local observability stack. No account or password required.
set -eu
gateway="http://127.0.0.1:$(sh "$(dirname "$0")/local-port.sh" BANKING_PORT 8080)"
grafana="http://127.0.0.1:$(sh "$(dirname "$0")/local-port.sh" GRAFANA_PORT 3000)"
prometheus="http://127.0.0.1:$(sh "$(dirname "$0")/local-port.sh" PROMETHEUS_PORT 9090)"
proxy="$grafana/api/datasources/proxy/uid"
command -v jq >/dev/null || { echo "Install jq to run this check." >&2; exit 1; }

check_metrics() {
    curl -fsS --max-time 5 -G "$prometheus/api/v1/query" \
        --data-urlencode 'query=up{job="banking"}' |
        jq -e '.data.result | length == 7 and all(.[]; .value[1] == "1")' >/dev/null
}

check_trace() {
    curl -fsS --max-time 5 -H 'Accept: application/json' "$proxy/tempo/api/traces/$trace_id" |
        jq -e '[.. | objects | select(.key? == "service.name") | .value.stringValue] |
            contains(["api-gateway","auth-service"])' >/dev/null
}

check_log() {
    curl -fsS --max-time 5 -G "$proxy/loki/loki/api/v1/query_range" \
        --data-urlencode "query={service_name=\"api-gateway\"} |= \"$trace_id\"" |
        jq -e '.data.result | length > 0' >/dev/null
}

wait_for() {
    for attempt in $(seq 1 80); do
        if "$1" 2>/dev/null; then
            echo "$1 passed"
            return
        fi
        sleep 3
    done
    echo "$1 failed" >&2
    "$1"
    exit 1
}

wait_for check_metrics
curl -fsS --max-time 5 "$grafana/api/dashboards/uid/banking" | jq -e '.dashboard.uid == "banking"' >/dev/null
# An invalid login exercises both HTTP services without creating a user.
headers=$(curl -sS --max-time 10 -D - -o /dev/null -H 'Content-Type: application/json' -d '{}' "$gateway/auth/login")
echo "$headers" | grep -q '^HTTP/[^ ]* 400 ' || { echo "Expected HTTP 400 from auth" >&2; exit 1; }
trace_id=$(echo "$headers" | awk 'tolower($1)=="x-trace-id:" {print $2}' | tr -d '\r')
echo "$trace_id" | grep -Eq '^[0-9a-f]{32}$' || { echo "Missing trace ID" >&2; exit 1; }
echo "Trace $trace_id"
wait_for check_trace
wait_for check_log
