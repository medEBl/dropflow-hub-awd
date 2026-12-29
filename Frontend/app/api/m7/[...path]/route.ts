import { createRelay } from "@/lib/server/relay";

export const dynamic = "force-dynamic";

const relay = createRelay({
  target: process.env.M7_API_URL,
  allowed: /^(support|events)(\/|$)/,
});

export { relay as GET, relay as POST, relay as PUT, relay as DELETE };
