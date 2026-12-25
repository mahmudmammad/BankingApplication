#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
compose_stack() {
    docker compose -f compose.yaml -f compose.observability.yaml --profile stack "$@"
}

if ! docker info >/dev/null 2>&1; then
    echo "Starting Docker Desktop..."
    open -a Docker
    for attempt in {1..60}; do
        if docker info >/dev/null 2>&1; then break; fi
        sleep 2
    done
    docker info >/dev/null
fi

compose_stack up -d --build --force-recreate --wait --wait-timeout 240
compose_stack ps
published_port() {
    compose_stack port "$1" "$2" | awk -F: 'NR == 1 {print $NF}'
}
BANKING_PORT=$(published_port api-gateway 8080)
GRAFANA_PORT=$(published_port grafana 3000)
PROMETHEUS_PORT=$(published_port prometheus 9090)
export BANKING_PORT GRAFANA_PORT PROMETHEUS_PORT
trap 'compose_stack ps -a; compose_stack logs --tail 40 api-gateway' ERR
./scripts/check-observability.sh
curl -fsS --max-time 10 "http://127.0.0.1:$(published_port mailpit 8025)/api/v1/messages?limit=1" -o /dev/null
echo "Grafana http://127.0.0.1:$GRAFANA_PORT/d/banking"
