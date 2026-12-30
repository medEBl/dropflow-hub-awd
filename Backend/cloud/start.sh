#!/usr/bin/env bash
# Met tout le projet en ligne sur une machine Linux avec Docker : GitHub Codespaces, KillerCoda, AWS... Guide : Backend/cloud/README.md
#   Codespaces, KillerCoda : bash Backend/cloud/start.sh
#   Ailleurs               : PUBLIC_HOST=<adresse IP ou nom de la machine> bash Backend/cloud/start.sh
set -euo pipefail
cd "$(dirname "$0")/../.."
generated=Backend/cloud/.generated
mkdir -p "$generated"
say() { printf '\n\033[1;36m== %s\033[0m\n' "$1"; }

say "1/5 La machine"
# Le projet demande environ 4 Go : le disque complète la mémoire si elle est trop juste
ram=$(awk '/^MemTotal/ {print int($2 / 1024)}' /proc/meminfo)
swap=$(awk '/^SwapTotal/ {print int($2 / 1024)}' /proc/meminfo)
if [ $((ram + swap)) -lt 6000 ] && [ "$(id -u)" = 0 ] && [ ! -e /swapfile ]; then
  { fallocate -l 4G /swapfile && chmod 600 /swapfile && mkswap /swapfile > /dev/null && swapon /swapfile; } \
    || { rm -f /swapfile; echo "Pas de mémoire d'appoint possible ici"; }
fi
echo "Mémoire : ${ram} Mo, mémoire d'appoint : $(awk '/^SwapTotal/ {print int($2 / 1024)}' /proc/meminfo) Mo, processeurs : $(nproc)"
[ "$ram" -ge 3400 ] || echo "ATTENTION : moins de 4 Go, le démarrage sera très lent"

# Les fichiers demandent Docker Compose 2.24 ou plus
version=$(docker compose version --short 2> /dev/null | tr -d v || true)
if [ "$(printf '2.24.0\n%s\n' "${version:-0}" | sort -V | head -1)" != 2.24.0 ]; then
  mkdir -p ~/.docker/cli-plugins
  curl -fsSL "https://github.com/docker/compose/releases/download/v2.40.3/docker-compose-linux-$(uname -m)" -o ~/.docker/cli-plugins/docker-compose
  chmod +x ~/.docker/cli-plugins/docker-compose
fi

say "2/5 Les adresses publiques"
# Codespaces et KillerCoda donnent une adresse HTTPS par port. KillerCoda l'écrit dans un fichier, avec le mot PORT à remplacer
address() {
  if [ -n "${CODESPACE_NAME:-}" ]; then echo "https://$CODESPACE_NAME-$1.${GITHUB_CODESPACES_PORT_FORWARDING_DOMAIN:-app.github.dev}"
  elif [ -f /etc/killercoda/host ]; then sed "s/PORT/$1/g" /etc/killercoda/host | tr -d '[:space:]'
  else echo "http://${PUBLIC_HOST:?donner PUBLIC_HOST, l adresse publique de la machine}:$1"; fi
}
export SITE_URL=${SITE_URL:-$(address 3000)}
export GATEWAY_PUBLIC_URL=${GATEWAY_PUBLIC_URL:-$(address 8080)}
export KEYCLOAK_URL=${KEYCLOAK_URL:-$(address 8180)}
export KEYCLOAK_ISSUER=$KEYCLOAK_URL/realms/dropflow
export REGISTRY=${REGISTRY:-ghcr.io/medebl/dropflow-hub-awd} IMAGE_TAG=${IMAGE_TAG:-develop}
printf 'Site      %s\nGateway   %s\nKeycloak  %s\n' "$SITE_URL" "$GATEWAY_PUBLIC_URL" "$KEYCLOAK_URL"

# Keycloak n'accepte que les adresses de sa liste : celles du PC sont remplacées par celles du cloud
sed -e "s#http://localhost:3000#$SITE_URL#g" -e "s#http://localhost:8080#$GATEWAY_PUBLIC_URL#g" \
    -e '0,/{/s//{ "sslRequired": "none",/' Backend/keycloak/dropflow-realm.json > "$generated/dropflow-realm.json"
chmod 644 "$generated/dropflow-realm.json"
[ -s "$generated/auth-secret" ] || (umask 077; head -c 32 /dev/urandom | base64 > "$generated/auth-secret")
AUTH_SECRET=$(cat "$generated/auth-secret"); export AUTH_SECRET
WEB_CLIENT_SECRET=$(sed -n 's/^AUTH_KEYCLOAK_SECRET=//p' Frontend/.env.example | tr -d '\r"'); export WEB_CLIENT_SECRET

# Garde ces réglages pour les commandes suivantes : source Backend/cloud/.generated/env
umask 077
{
  for name in SITE_URL GATEWAY_PUBLIC_URL KEYCLOAK_URL KEYCLOAK_ISSUER REGISTRY IMAGE_TAG AUTH_SECRET WEB_CLIENT_SECRET; do
    printf 'export %s=%q\n' "$name" "${!name}"
  done
  echo 'export COMPOSE_FILE=docker-compose.yml:Backend/cloud/docker-compose.cloud.yml COMPOSE_PATH_SEPARATOR=:'
} > "$generated/env"
# shellcheck disable=SC1091
source "$generated/env"

say "3/5 Télécharger les images"
[ "${PULL:-oui}" = non ] || docker compose pull --quiet

say "4/5 Démarrer, par petits groupes pour ne pas saturer la machine"
up() { echo "   $*"; docker compose up -d --wait --wait-timeout 900 --quiet-pull "$@" > "$generated/up.log" 2>&1 || { tail -20 "$generated/up.log"; docker compose ps -a; exit 1; }; }
up m1-db m2-db m3-db m4-db m5-db m6-db m7-db rabbitmq
up keycloak eureka-server
up config-server api-gateway
up m1-product-service m2-integration-service
up m3-order-service m4-logistics-service
up transaction-service echanges-service
up m7-support-service site

# Codespaces garde chaque port privé au départ. Keycloak doit être public : le site et le navigateur l'appellent par son adresse publique
if [ -n "${CODESPACE_NAME:-}" ]; then
  gh codespace ports visibility 3000:public 8080:public 8180:public 8761:public -c "$CODESPACE_NAME" > /dev/null 2>&1 || true
  asked=
  for port in 3000/ 8080/swagger-ui/index.html 8180/realms/dropflow; do
    # 200 exactement : un port encore privé répond par une redirection vers la connexion GitHub
    until [ "$(curl -s -m 10 -o /dev/null -w '%{http_code}' "$(address "${port%%/*}")/${port#*/}")" = 200 ]; do
      [ -n "$asked" ] || printf '\n\033[1;33mA FAIRE : onglet PORTS, clic droit sur 3000, 8080, 8180 et 8761 > Port Visibility > Public.\033[0m\nDéjà Public et toujours bloqué ? Retirer le port avec la croix, le rajouter avec Add Port, puis Public.\nLa suite reprend toute seule.\n'
      asked=oui
      sleep 5
    done
  done
fi

say "5/5 Vérifier et ajouter les données d'exemple"
SUPERVISION=non bash .github/scripts/smoke-test.sh
docker compose exec -T -e GATEWAY_URL=http://api-gateway:8080 -e KEYCLOAK_URL=http://keycloak:8080 site \
  node --input-type=module - < Backend/demo-data/seed.mjs > "$generated/seed.log" 2>&1 \
  && echo "Données d'exemple ajoutées" || { echo "Données d'exemple : échec"; tail -5 "$generated/seed.log"; }

say "DropFlow est en ligne"
printf 'Site      %s\nAPI       %s/swagger-ui.html\nEureka    %s\nComptes   admin1, merchant1, agent1, logistic1, finance1, support1, supplier1 (mot de passe = nom)\n' \
  "$SITE_URL" "$GATEWAY_PUBLIC_URL" "$(address 8761)"
