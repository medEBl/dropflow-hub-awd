import { createRelay } from "@/lib/server/relay";

export const dynamic = "force-dynamic";

const relay = createRelay({
  target: process.env.M1_API_URL,
  allowed: /^products(\/|$)/,
  forward: ["idempotency-key"],
});

export { relay as GET, relay as POST, relay as PUT, relay as PATCH, relay as DELETE };
