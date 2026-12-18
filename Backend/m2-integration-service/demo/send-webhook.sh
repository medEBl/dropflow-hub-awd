#!/usr/bin/env bash
# Envoie un webhook de commande signé comme le ferait la plateforme (HMAC-SHA256 du corps, en Base64).
#   ./send-webhook.sh <shopId> <secret> <shopify|woocommerce> <fichier.json> [URL de base, défaut : Gateway]
set -euo pipefail

if [ $# -lt 4 ]; then
  echo "Usage : $0 <shopId> <secret> <shopify|woocommerce> <fichier.json> [http://localhost:8080]" >&2
  exit 1
fi

shop_id=$1
secret=$2
platform=$3
file=$4
base_url=${5:-http://localhost:8080}

case "$platform" in
  shopify) header="X-Shopify-Hmac-Sha256" ;;
  woocommerce) header="X-WC-Webhook-Signature" ;;
  *) echo "Plateforme inconnue : $platform (shopify ou woocommerce)" >&2; exit 1 ;;
esac

signature=$(openssl dgst -sha256 -hmac "$secret" -binary < "$file" | base64)

curl -s -w '\nHTTP %{http_code}\n' -X POST "$base_url/api/webhooks/$shop_id/orders" \
  -H 'Content-Type: application/json' \
  -H "$header: $signature" \
  --data-binary @"$file"
