import { NextRequest, NextResponse } from "next/server";
import { getServerAuthContext, withAuthCookies } from "@/lib/server/keycloak-session";

/**
 * Relais vers l'API de M7 (support-service), même principe que /api/m2 :
 * - ajoute « Authorization: Bearer <jeton Keycloak> » côté serveur : le jeton ne passe jamais par le navigateur ;
 * - évite le CORS ;
 * - ne relaie que /api/support/** et /api/events/**.
 * Cible : la Gateway (GATEWAY_URL), ou M7 en direct avec M7_API_URL=http://localhost:8087 (démo sans Eureka ni Gateway).
 * AUTH_DISABLED=true : aucun jeton n'est ajouté (M7 doit alors tourner avec SECURITY_ENABLED=false).
 */
const TARGET =
  process.env.M7_API_URL || process.env.GATEWAY_URL || process.env.NEXT_PUBLIC_GATEWAY_URL || "http://localhost:8080";
const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";
const ALLOWED = /^(support|events)(\/|$)/;

export const dynamic = "force-dynamic";

async function relay(req: NextRequest, { params }: { params: Promise<{ path: string[] }> }) {
  const path = (await params).path.join("/");
  if (!ALLOWED.test(path)) {
    return NextResponse.json({ title: "Route non relayée", status: 404 }, { status: 404 });
  }

  const headers = new Headers({ "Content-Type": "application/json" });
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
    upstream = await fetch(`${TARGET}/api/${path}${req.nextUrl.search}`, {
      method: req.method,
      headers,
      body: hasBody ? await req.text() : undefined,
      cache: "no-store",
    });
  } catch {
    return withAuthCookies(NextResponse.json(
      { title: "Service injoignable", detail: `Impossible de joindre M7 (${TARGET}). Le service est-il démarré ?`, status: 502 },
      { status: 502 }
    ), sessionCookies);
  }

  return withAuthCookies(new NextResponse(upstream.status === 204 ? null : await upstream.text(), {
    status: upstream.status,
    headers: { "Content-Type": upstream.headers.get("content-type") ?? "application/json" },
  }), sessionCookies);
}

export { relay as GET, relay as POST, relay as PUT };
