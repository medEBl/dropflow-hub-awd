#!/usr/bin/env bash
# Calcule la signature à coller dans Swagger pour POST /api/webhooks/{shopId}/orders.
# Swagger envoie l'exemple « Commande Shopify » indenté sur 2 espaces : on signe exactement ces octets.
#   ./swagger-signature.sh <webhookSecret> [URL de M2, défaut : http://localhost:8082]
# Ne pas modifier le corps dans Swagger : la moindre différence donne 401.
set -euo pipefail

if [ $# -lt 1 ]; then
  echo "Usage : $0 <webhookSecret> [http://localhost:8082]" >&2
  exit 1
fi

secret=$1
m2_url=${2:-http://localhost:8082}

case "$secret" in
  whsec_*) ;;
  *) echo "Ce n'est pas un webhookSecret (il commence par whsec_) : copiez celui renvoyé par POST /api/integrations/shops." >&2
     exit 1 ;;
esac

# Étapes séparées : si M2 ne répond pas, on s'arrête au lieu de signer un corps vide.
if ! docs=$(curl -sf "$m2_url/api/integrations/v3/api-docs"); then
  echo "M2 ne répond pas sur $m2_url : démarrez-le (demo/start-local.sh) puis relancez." >&2
  exit 1
fi

body=$(printf '%s' "$docs" | python3 -I -c "
import sys, json
op = json.load(sys.stdin)['paths']['/api/webhooks/{shopId}/orders']['post']
value = op['requestBody']['content']['application/json']['examples']['Commande Shopify']['value']
sys.stdout.write(json.dumps(value, indent=2, ensure_ascii=False))
")

printf '%s' "$body" | openssl dgst -sha256 -hmac "$secret" -binary | base64
