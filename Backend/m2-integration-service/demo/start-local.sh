#!/usr/bin/env bash
# Démarre la chaîne nécessaire à la démonstration de M2 :
#   RabbitMQ (Docker) → config-server → eureka-server → simulateur du contrat M1 → m2-integration-service (profil local)
#   → api-gateway (profil local)
# M2 appelle « produits-service » (M1) par son nom Eureka ; tout passe par la Gateway.
# Prérequis : jars construits (voir README de M2). Arrêt : ./stop-local.sh
set -euo pipefail

DEMO=$(cd "$(dirname "$0")" && pwd)
BACKEND=$(cd "$DEMO/../.." && pwd)
ROOT=$(cd "$BACKEND/.." && pwd)
LOGS="$DEMO/logs"
mkdir -p "$LOGS"
: > "$LOGS/pids"

jar() { ls "$BACKEND/$1"/target/*-SNAPSHOT.jar 2>/dev/null | head -1; }

for module in config-server eureka-server m2-integration-service api-gateway; do
  if [ -z "$(jar "$module")" ]; then
    echo "Jar manquant pour $module : construisez d'abord les projets (voir README de M2)." >&2
    exit 1
  fi
done

start() {  # nom, puis la commande
  local name=$1; shift
  echo "→ $name"
  nohup "$@" > "$LOGS/$name.log" 2>&1 &
  echo "$! $name" >> "$LOGS/pids"
}

wait_http() {  # nom, url
  printf '   attente de %s' "$1"
  for _ in $(seq 1 90); do
    if curl -sf -o /dev/null "$2"; then echo " ✓"; return 0; fi
    printf '.'; sleep 2
  done
  echo " ✗ (voir $LOGS/$1.log)"; exit 1
}

if ! nc -z localhost 5672 2>/dev/null; then
  echo "→ RabbitMQ (docker compose)"
  docker compose -f "$ROOT/docker-compose.yml" up -d rabbitmq
  printf '   attente de RabbitMQ'
  for _ in $(seq 1 60); do nc -z localhost 5672 2>/dev/null && break; printf '.'; sleep 2; done
  echo " ✓"
else
  echo "→ RabbitMQ déjà présent sur 5672"
fi

start config-server java -jar "$(jar config-server)"
wait_http config-server http://localhost:8888/actuator/health

start eureka-server java -jar "$(jar eureka-server)"
wait_http eureka-server http://localhost:8761/actuator/health

if curl -sf -o /dev/null http://localhost:8081/actuator/health; then
  echo "→ un service répond déjà sur 8081 (vrai M1 ?) : simulateur non lancé"
else
  start m1-simulator java "$DEMO/M1ContractSimulator.java"
  wait_http m1-simulator http://localhost:8081/actuator/health
fi

start m2-integration-service env SPRING_PROFILES_ACTIVE=local java -jar "$(jar m2-integration-service)"
wait_http m2-integration-service http://localhost:8082/actuator/health

start api-gateway java -jar "$(jar api-gateway)"
wait_http api-gateway http://localhost:8080/actuator/health

echo
echo "Prêt. Eureka : http://localhost:8761   Swagger M2 : http://localhost:8082/api/integrations/swagger-ui.html   RabbitMQ : http://localhost:15672"
echo "Démonstration : $DEMO/demo.sh   Messages en attente : $DEMO/peek-queue.sh   Arrêt : $DEMO/stop-local.sh"
