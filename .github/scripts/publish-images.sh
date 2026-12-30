#!/usr/bin/env bash
# Publie les 11 images, les 10 programmes de docker compose et le site : ghcr.io/<compte>/<dépôt>/<service>:<branche> et :<commit>.
set -euo pipefail
registry="ghcr.io/$(echo "$REPOSITORY" | tr '[:upper:]' '[:lower:]')"
echo "$TOKEN" | docker login ghcr.io -u "$GITHUB_ACTOR" --password-stdin

for service in eureka-server config-server api-gateway m1-product-service m2-integration-service m3-order-service \
               m4-logistics-service transaction-service echanges-service m7-support-service site; do
  [ "$service" = site ] && image=dropflow-site || image=$(docker compose images -q "$service")
  for tag in "$GITHUB_REF_NAME" "$GITHUB_SHA"; do
    docker tag "$image" "$registry/$service:$tag"
    # Un deuxième essai : le registre refuse parfois un envoi sans raison
    docker push -q "$registry/$service:$tag" || { sleep 15; docker push -q "$registry/$service:$tag"; }
  done
done
