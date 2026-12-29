import { createRelay } from "@/lib/server/relay";

export const dynamic = "force-dynamic";

const relay = createRelay({
  target: process.env.M4_API_URL,
  allowed: /^logistics(\/|$)/,
});

export { relay as GET, relay as POST, relay as PUT };
