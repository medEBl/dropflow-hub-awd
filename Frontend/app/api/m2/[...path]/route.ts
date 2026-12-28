import { getServerAuthContext, withAuthCookies } from "@/lib/server/keycloak-session";
import { NextRequest, NextResponse } from "next/server";

/**
 * Relais vers l'API Gateway pour les écrans de M2 (Integration Service).
 * - ajoute « Authorization: Bearer <jeton Keycloak> » côté serveur : le jeton ne passe jamais par le navigateur ;
 * - évite le CORS (la Gateway n'autorise que son propre front) ;
 * - ne relaie que /api/integrations/** et /api/webhooks/**, rien d'autre.
 * AUTH_DISABLED=true (démonstration locale sans Keycloak) : aucun jeton n'est exigé ni ajouté.
 */
const GATEWAY = process.env.GATEWAY_URL || process.env.NEXT_PUBLIC_GATEWAY_URL || "http://localhost:8080";
const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";
const ALLOWED = /^(integrations|webhooks)(\/|$)/;
/** La signature HMAC d'un webhook voyage dans un en-tête propre à chaque plateforme. */
const FORWARDED_HEADERS = ["content-type", "x-shopify-hmac-sha256", "x-wc-webhook-signature"];

export const dynamic = "force-dynamic";

async function relay(req: NextRequest, { params }: { params: Promise<{ path: string[] }> }) {
  const path = (await params).path.join("/");
  if (!ALLOWED.test(path)) {
    return NextResponse.json({ title: "Route non relayée", status: 404 }, { status: 404 });
  }

  const headers = new Headers();
  FORWARDED_HEADERS.forEach((name) => {
    const value = req.headers.get(name);
    if (value) headers.set(name, value);
  });

  let sessionCookies: string[] = [];
  if (!AUTH_DISABLED) {
    const authContext = await getServerAuthContext(req);
    if (!authContext.session?.user || !authContext.accessToken) {
      return withAuthCookies(
        NextResponse.json({ title: "Non authentifié", detail: "Session expirée : reconnectez-vous.", status: 401 }, { status: 401 }),
        authContext.setCookies
      );
    }
    headers.set("Authorization", `Bearer ${authContext.accessToken}`);
    sessionCookies = authContext.setCookies;
  }

  const hasBody = req.method !== "GET" && req.method !== "HEAD";
  let upstream: Response;
  try {
    upstream = await fetch(`${GATEWAY}/api/${path}${req.nextUrl.search}`, {
      method: req.method,
      headers,
      body: hasBody ? await req.text() : undefined,
      cache: "no-store",
    });
  } catch {
    return withAuthCookies(NextResponse.json(
      { title: "Gateway injoignable", detail: `Impossible de joindre l'API Gateway (${GATEWAY}). Les services sont-ils démarrés ?`, status: 502 },
      { status: 502 }
    ), sessionCookies);
  }

  return withAuthCookies(new NextResponse(upstream.status === 204 ? null : await upstream.text(), {
    status: upstream.status,
    headers: { "Content-Type": upstream.headers.get("content-type") ?? "application/json" },
  }), sessionCookies);
}

export { relay as GET, relay as POST, relay as PATCH };
