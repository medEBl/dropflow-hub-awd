#!/usr/bin/env bash
# Vérifie le projet démarré avec « docker compose --profile monitoring up -d ». Lecture seule : ne crée et ne supprime rien.
# Utilisable aussi sur son PC (Git Bash) : bash .github/scripts/smoke-test.sh
# Sur Kubernetes, sans Prometheus ni Grafana : SUPERVISION=non bash .github/scripts/smoke-test.sh
set -u
GATEWAY=http://localhost:8080
KEYCLOAK=http://localhost:8180/realms/dropflow/protocol/openid-connect/token
failed=0

# check "ce qu'on vérifie" résultat_attendu commande... : réessaie pendant 60 s (la Gateway met quelques secondes à trouver les services)
check() {
  local label=$1 expected=$2 result=
  shift 2
  for _ in $(seq 1 20); do
    result=$("$@")
    [ "$result" = "$expected" ] && { echo "OK      $label"; return; }
    sleep 3
  done
  echo "ECHEC   $label : attendu $expected, obtenu $result"
  failed=1
}

status() { curl -s -o /dev/null -m 15 -w '%{http_code}' "$@"; }
get_as() { status -H "Authorization: Bearer $1" "$GATEWAY$2"; }
token() {
  curl -s -m 15 "$KEYCLOAK" -d grant_type=password -d client_id=dropflow-swagger -d "username=$1" -d "password=$1" \
    | sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p'
}
eureka_up() { curl -s -m 10 -H 'Accept: application/json' http://localhost:8761/eureka/apps | grep -o '"status":"UP"' | wc -l | tr -d ' '; }
prometheus_down() { curl -s -m 10 'http://localhost:9090/api/v1/targets?state=active' | grep -oE '"health":"(down|unknown)"' | wc -l | tr -d ' '; }
prometheus_up() { curl -s -m 10 'http://localhost:9090/api/v1/targets?state=active' | grep -o '"health":"up"' | wc -l | tr -d ' '; }

check "Eureka : les 7 microservices, la Gateway et le Config Server" 9 eureka_up

admin=$(token admin1)
supplier=$(token supplier1)
[ -n "$admin" ] && [ -n "$supplier" ] || { echo "ECHEC   Keycloak ne donne pas de jeton"; exit 1; }
echo "OK      Keycloak : connexion de admin1 et supplier1"

# service | une adresse à lire | sa documentation
while read -r service path docs; do
  check "$service sans connexion : refusé" 401 status "$GATEWAY$path"
  check "$service avec admin1 : autorisé" 200 get_as "$admin" "$path"
  check "$service : documentation Swagger" 200 status "$GATEWAY$docs"
done <<'LIST'
M1 /api/products /produits-service/v3/api-docs
M2 /api/integrations/shops /api/integrations/v3/api-docs
M3 /api/orders /api/orders/v3/api-docs
M4 /api/logistics/parcels /api/logistics/v3/api-docs
M5 /api/payouts /api/transactions/v3/api-docs
M6 /api/exchanges /api/exchanges/v3/api-docs
M7 /api/support/tickets /api/support/v3/api-docs
LIST

check "Un fournisseur ne lit pas les commandes" 403 get_as "$supplier" /api/orders
check "Pages techniques fermées à travers la Gateway" 404 status "$GATEWAY/support-service/actuator/health"
if [ "${SUPERVISION:-oui}" = oui ]; then
  check "Prometheus reçoit les chiffres des 11 programmes" 11 prometheus_up
  check "Prometheus : aucun programme arrêté" 0 prometheus_down
  check "Grafana répond" 200 status http://localhost:3001/api/health
fi

[ "$failed" = 0 ] && echo "Tout fonctionne." || echo "Au moins une vérification a échoué."
exit "$failed"
