import { NextRequest, NextResponse } from "next/server";
import { getServerAuthContext, withAuthCookies } from "@/lib/server/keycloak-session";

const TARGET =
  process.env.M5_API_URL || process.env.GATEWAY_URL || process.env.NEXT_PUBLIC_GATEWAY_URL || "http://localhost:8080";
const ADMIN_ROLES = ["ADMIN"];
const MERCHANT_ROLES = ["MERCHANT", "ECOMMERCANT"];
const SUPPLIER_ROLES = ["SUPPLIER", "FOURNISSEUR"];

export const dynamic = "force-dynamic";

function failure(status: number, title: string, detail: string) {
  return NextResponse.json({ title, detail, status }, { status });
}

async function relay(req: NextRequest, { params }: { params: Promise<{ path: string[] }> }) {
  const path = (await params).path.join("/");
  const commissionPath = path === "transactions/platform/commissions";
  const merchantPath = path.match(/^transactions\/merchant\/([1-9]\d*)\/(wallet|history|payout|payouts)$/);
  const supplierPath = path.match(/^transactions\/supplier\/([1-9]\d*)\/(wallet|history)$/);

  if (!commissionPath && !merchantPath && !supplierPath) {
    return failure(404, "Route M5 non relayée", "Cette route n'est pas exposée par le proxy financier.");
  }

  const authContext = await getServerAuthContext(req);
  if (!authContext.session?.user || !authContext.accessToken) {
    return withAuthCookies(
      failure(401, "Non authentifié", "Session Keycloak absente ou expirée : reconnectez-vous."),
      authContext.setCookies
    );
  }

  const roles = authContext.session.roles ?? [];
  if (commissionPath && !roles.some((role) => ADMIN_ROLES.includes(role))) {
    return withAuthCookies(failure(403, "Accès refusé", "Le rôle ADMIN est requis pour consulter les commissions plateforme."), authContext.setCookies);
  }

  if (merchantPath || supplierPath) {
    const isMerchant = Boolean(merchantPath);
    const allowedRoles = isMerchant ? MERCHANT_ROLES : SUPPLIER_ROLES;
    if (!roles.some((role) => allowedRoles.includes(role))) {
      return withAuthCookies(failure(403, "Accès refusé", `Un rôle ${isMerchant ? "MERCHANT" : "SUPPLIER"} est requis.`), authContext.setCookies);
    }

    if (process.env.M5_WALLET_ACCESS_ENABLED !== "true") {
      return withAuthCookies(failure(409, "Identité financière non validée", "Les wallets et payouts sont bloqués jusqu'à validation du mapping Keycloak–M5."), authContext.setCookies);
    }
    const [, operation] = (merchantPath ?? supplierPath)!.slice(1);
    const readOperation = operation !== "payout";
    if (!(readOperation && req.method === "GET") && !(isMerchant && operation === "payout" && req.method === "POST")) {
      return withAuthCookies(failure(405, "Méthode non autorisée", "Cette méthode HTTP n'est pas autorisée pour cette route M5."), authContext.setCookies);
    }
  } else if (req.method !== "GET") {
    return withAuthCookies(failure(405, "Méthode non autorisée", "Seule la lecture des commissions plateforme est autorisée."), authContext.setCookies);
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

export { relay as GET, relay as POST };
