import { NextRequest, NextResponse } from "next/server";
import { getServerAuthContext, withAuthCookies } from "@/lib/server/keycloak-session";
import { FINANCE_ROLES, MERCHANT_ROLES, STAFF_ROLES, SUPPLIER_ROLES } from "@/lib/m5";

const TARGET =
  process.env.M5_API_URL || process.env.GATEWAY_URL || process.env.NEXT_PUBLIC_GATEWAY_URL || "http://localhost:8080";
// Seules ces routes sont relayées. M5 revérifie le rôle et le propriétaire du wallet avec le jeton.
const ID = "[\\w-][\\w.-]{0,63}";
const ROUTES: { method: string; path: RegExp; roles: string[] }[] = [
  { method: "GET", path: new RegExp(`^wallets/${ID}$`), roles: FINANCE_ROLES },
  { method: "GET", path: new RegExp(`^transactions/merchant/${ID}/history$`), roles: [...MERCHANT_ROLES, ...STAFF_ROLES] },
  { method: "GET", path: new RegExp(`^transactions/supplier/${ID}/history$`), roles: [...SUPPLIER_ROLES, ...STAFF_ROLES] },
  { method: "GET", path: new RegExp(`^settlements/merchant/${ID}$`), roles: [...MERCHANT_ROLES, ...STAFF_ROLES] },
  { method: "GET", path: /^payouts$/, roles: [...MERCHANT_ROLES, ...STAFF_ROLES] },
  { method: "POST", path: /^payouts$/, roles: MERCHANT_ROLES },
  { method: "PUT", path: /^payouts\/\d+\/(approve|reject)$/, roles: STAFF_ROLES },
  { method: "POST", path: /^settlements\/calculate$/, roles: STAFF_ROLES },
  { method: "GET", path: /^transactions\/platform\/(commissions|report|commission-rules)$/, roles: STAFF_ROLES },
  { method: "POST", path: /^transactions\/platform\/commission-rules$/, roles: STAFF_ROLES },
];

export const dynamic = "force-dynamic";

function failure(status: number, title: string, detail: string) {
  return NextResponse.json({ title, detail, status }, { status });
}

async function relay(req: NextRequest, { params }: { params: Promise<{ path: string[] }> }) {
  const path = (await params).path.join("/");
  const candidates = ROUTES.filter((route) => route.path.test(path));
  if (candidates.length === 0) {
    return failure(404, "Route M5 non relayée", "Cette route n'est pas exposée par le proxy financier.");
  }
  const route = candidates.find((candidate) => candidate.method === req.method);
  if (!route) {
    return failure(405, "Méthode non autorisée", "Cette méthode HTTP n'est pas autorisée pour cette route M5.");
  }

  const authContext = await getServerAuthContext(req);
  if (!authContext.session?.user || !authContext.accessToken) {
    return withAuthCookies(
      failure(401, "Non authentifié", "Session Keycloak absente ou expirée : reconnectez-vous."),
      authContext.setCookies
    );
  }

  const roles = authContext.session.roles ?? [];
  if (!roles.some((role) => route.roles.includes(role))) {
    return withAuthCookies(
      failure(403, "Accès refusé", `Rôle requis : ${route.roles.join(", ")}.`),
      authContext.setCookies
    );
  }

  const headers = new Headers({ "Content-Type": "application/json" });
  headers.set("Authorization", `Bearer ${authContext.accessToken}`);

  let upstream: Response;
  try {
    const hasBody = req.method !== "GET";
    upstream = await fetch(`${TARGET}/api/${path}${req.nextUrl.search}`, {
      method: req.method,
      headers,
      body: hasBody ? await req.text() : undefined,
      cache: "no-store",
    });
  } catch {
    return withAuthCookies(failure(502, "Service financier injoignable", "Impossible de joindre M5 via la Gateway ou M5_API_URL."), authContext.setCookies);
  }

  return withAuthCookies(new NextResponse(upstream.status === 204 ? null : await upstream.text(), {
    status: upstream.status,
    headers: { "Content-Type": upstream.headers.get("content-type") ?? "application/json" },
  }), authContext.setCookies);
}

export { relay as GET, relay as POST, relay as PUT };
