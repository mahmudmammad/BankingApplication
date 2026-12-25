#!/bin/sh
# Use explicit overrides first. Read only numeric ports from the project's .env.
set -eu
env_file="$(dirname "$0")/../.env"
port=$(printenv "$1" || true)
if [ -z "$port" ] && [ -f "$env_file" ]; then
    port=$(awk -F= -v name="$1" '$1 == name {value=$2} END {print value}' "$env_file")
fi
port=${port:-$2}
case "$port" in
    *[!0-9]*) echo "Invalid port for $1" >&2; exit 1 ;;
esac
printf '%s\n' "$port"
