#!/usr/bin/env bash
# Montre les messages d'une file RabbitMQ sans les consommer.
#   ./peek-queue.sh                                   → file de M3 : m3.orders.imported
#   ./peek-queue.sh m2.webhooks.received.dlq
set -euo pipefail
cd "$(dirname "$0")"

repo="$HOME/.m2/repository"
amqp=$(find "$repo/com/rabbitmq/amqp-client" -name 'amqp-client-*.jar' | sort | tail -1)
slf4j=$(find "$repo/org/slf4j/slf4j-api" -name 'slf4j-api-2*.jar' | sort | tail -1)

java -cp "$amqp:$slf4j" PeekQueue.java "${1:-m3.orders.imported}" "${2:-10}" 2>/dev/null \
  | python3 -c "
import json, sys
for line in sys.stdin:
    line = line.rstrip()
    try:
        print(json.dumps(json.loads(line), indent=2, ensure_ascii=False))
    except ValueError:
        print(line)"
