import { createRelay } from "@/lib/server/relay";
import { FINANCE_ROLES, MERCHANT_ROLES, STAFF_ROLES, SUPPLIER_ROLES } from "@/lib/m5";

export const dynamic = "force-dynamic";

const ID = "[\\w-][\\w.-]{0,63}";
const ROUTES: { method: string; path: RegExp; roles: string[] }[] = [
  { method: "GET", path: new RegExp(`^wallets/${ID}$`), roles: FINANCE_ROLES },
  { method: "GET", path: new RegExp(`^transactions/merchant/${ID}/history$`), roles: [...MERCHANT_ROLES, ...STAFF_ROLES] },
  { method: "GET", path: new RegExp(`^transactions/supplier/${ID}/history$`), roles: [...SUPPLIER_ROLES, ...STAFF_ROLES] },
  { method: "GET", path: new RegExp(`^settlements/merchant/${ID}$`), roles: [...MERCHANT_ROLES, ...STAFF_ROLES] },
  { method: "GET", path: /^payouts$/, roles: [...MERCHANT_ROLES, ...STAFF_ROLES] },
  { method: "POST", path: /^payouts$/, roles: MERCHANT_ROLES },
  { method: "PUT", path: /^payouts\/\d+$/, roles: MERCHANT_ROLES },
  { method: "DELETE", path: /^payouts\/\d+$/, roles: MERCHANT_ROLES },
  { method: "PUT", path: /^payouts\/\d+\/(approve|reject)$/, roles: STAFF_ROLES },
  { method: "POST", path: /^settlements\/calculate$/, roles: STAFF_ROLES },
  { method: "GET", path: /^transactions\/platform\/(commissions|report|commission-rules)$/, roles: STAFF_ROLES },
  { method: "POST", path: /^transactions\/platform\/commission-rules$/, roles: STAFF_ROLES },
  { method: "PUT", path: /^transactions\/platform\/commission-rules\/\d+$/, roles: STAFF_ROLES },
  { method: "DELETE", path: /^transactions\/platform\/commission-rules\/\d+$/, roles: STAFF_ROLES },
];

const relay = createRelay({
  target: process.env.M5_API_URL,
  allowed: /^(wallets|transactions|settlements|payouts)(\/|$)/,
  roles: (method, path) => ROUTES.find((route) => route.method === method && route.path.test(path))?.roles,
});

export { relay as GET, relay as POST, relay as PUT, relay as DELETE };
