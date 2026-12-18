#!/usr/bin/env bash
# Arrête les services lancés par start-local.sh, dans l'ordre inverse du démarrage.
set -uo pipefail
PIDS="$(cd "$(dirname "$0")" && pwd)/logs/pids"
[ -f "$PIDS" ] || { echo "Rien à arrêter."; exit 0; }

while read -r pid name; do
  if kill "$pid" 2>/dev/null; then echo "■ $name"; fi
done < <(tail -r "$PIDS" 2>/dev/null || tac "$PIDS")
rm -f "$PIDS"
