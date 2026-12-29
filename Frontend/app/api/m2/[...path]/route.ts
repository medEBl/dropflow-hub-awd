import { createRelay } from "@/lib/server/relay";

export const dynamic = "force-dynamic";

const relay = createRelay({
  allowed: /^(integrations|webhooks)(\/|$)/,
  // La signature d’une commande reçue voyage dans un en-tête propre à chaque plateforme.
  forward: ["x-shopify-hmac-sha256", "x-wc-webhook-signature"],
});

export { relay as GET, relay as POST, relay as PUT, relay as PATCH, relay as DELETE };
