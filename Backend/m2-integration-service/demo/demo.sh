#!/usr/bin/env bash
# Scénario de démonstration de M2, entièrement via l'API Gateway (http://localhost:8080).
# Prérequis : services démarrés (start-local.sh, ou docker compose) et stock de démonstration chargé.
set -euo pipefail
cd "$(dirname "$0")"

GW=${GATEWAY_URL:-http://localhost:8080}
suffix=$(date +%s)

json() { python3 -c "import json,sys; d=json.load(sys.stdin); print(eval('d' + sys.argv[1]))" "$1"; }
title() { printf '\n\033[1m== %s\033[0m\n' "$1"; }
pretty() { python3 -m json.tool; }

# Juste après le démarrage, la Gateway peut ne pas encore connaître integration-service (cache Eureka ~30 s).
printf 'Attente de la route Gateway → integration-service'
for _ in $(seq 1 45); do
  [ "$(curl -s -o /dev/null -w '%{http_code}' "$GW/api/integrations/shops")" = 200 ] && break
  printf '.'; sleep 2
done
echo ' ✓'

title "1. Connecter une boutique Shopify (POST /api/integrations/shops)"
shopify=$(curl -s -X POST "$GW/api/integrations/shops" -H 'Content-Type: application/json' \
  -d "{\"name\":\"DropFlow Tunis\",\"platform\":\"SHOPIFY\",\"domain\":\"dropflow-tunis-$suffix.myshopify.com\"}")
echo "$shopify" | pretty
shopify_id=$(echo "$shopify" | json "['shop']['id']")
shopify_secret=$(echo "$shopify" | json "['webhookSecret']")

title "2. Shopify envoie la commande #1042 (signée) → 202 Accepted"
./send-webhook.sh "$shopify_id" "$shopify_secret" shopify shopify-order.json "$GW"

title "3. Même webhook renvoyé par Shopify → 200, pas de doublon (idempotence)"
./send-webhook.sh "$shopify_id" "$shopify_secret" shopify shopify-order.json "$GW"

title "4. Webhook avec un mauvais secret → 401"
./send-webhook.sh "$shopify_id" "mauvais-secret" shopify shopify-order.json "$GW"

sleep 3
title "5. Commandes de la boutique : IMPORTED après vérification de chaque SKU par M1 (OpenFeign)"
curl -s "$GW/api/integrations/shops/$shopify_id/orders" | pretty

title "6. Connecter une boutique WooCommerce et recevoir une commande avec un article épuisé"
woo=$(curl -s -X POST "$GW/api/integrations/shops" -H 'Content-Type: application/json' \
  -d "{\"name\":\"DropFlow Sousse\",\"platform\":\"WOOCOMMERCE\",\"domain\":\"dropflow-sousse-$suffix.tn\"}")
woo_id=$(echo "$woo" | json "['shop']['id']")
woo_secret=$(echo "$woo" | json "['webhookSecret']")
./send-webhook.sh "$woo_id" "$woo_secret" woocommerce woocommerce-order.json "$GW"
sleep 3
curl -s "$GW/api/integrations/shops/$woo_id/orders" | pretty

title "7. Journal d'intégration"
curl -s "$GW/api/integrations/logs" | python3 -c "
import json,sys
for e in reversed(json.load(sys.stdin)[:12]):
    print(e['createdAt'][11:19], e['type'].ljust(20), e['message'])"

echo
echo "Boutique Shopify : $shopify_id  (secret : $shopify_secret)"
echo "Boutique WooCommerce : $woo_id"
