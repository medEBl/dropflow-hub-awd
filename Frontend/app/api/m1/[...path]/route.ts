import { getServerAuthContext, withAuthCookies } from "@/lib/server/keycloak-session";
import { NextRequest, NextResponse } from "next/server";

/**
 * Relais vers l'API de M1 (Product & Stock Service), même principe que /api/m2 et /api/m6 :
 * - ajoute « Authorization: Bearer <jeton Keycloak> » côté serveur : le jeton ne passe jamais par le navigateur ;
 * - évite le CORS ;
 * - ne relaie que /api/products/**.
 * Cible : la Gateway (GATEWAY_URL, route /api/products/** → produits-service), ou M1 en direct avec
 * M1_API_URL=http://localhost:8081 (démo sans Eureka ni Gateway).
 * M1 ne s'exécute jamais avec la sécurité coupée : AUTH_DISABLED=true n'est donc pas pris en charge ici.
 */
const TARGET =
  process.env.M1_API_URL || process.env.GATEWAY_URL || process.env.NEXT_PUBLIC_GATEWAY_URL || "http://localhost:8080";
const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";
const ALLOWED = /^products(\/|$)/;
/** Idempotency-Key : rejeu sans risque d'une réservation (M1 renvoie la même réservation). */
const FORWARDED_HEADERS = ["content-type", "idempotency-key"];

export const dynamic = "force-dynamic";

async function relay(req: NextRequest, { params }: { params: Promise<{ path: string[] }> }) {
  const path = (await params).path.join("/");
  if (!ALLOWED.test(path)) {
    return NextResponse.json({ title: "Route non relayée", status: 404 }, { status: 404 });
  }

  if (AUTH_DISABLED) {
    return NextResponse.json(
      {
        title: "Connexion requise",
        detail: "M1 exige un jeton Keycloak (sa sécurité n'est jamais désactivée). Relancez le front sans AUTH_DISABLED et connectez-vous.",
        status: 401,
      },
      { status: 401 }
    );
  }

  const authContext = await getServerAuthContext(req);
  if (!authContext.session?.user || !authContext.accessToken) {
    return withAuthCookies(
      NextResponse.json({ title: "Non authentifié", detail: "Session expirée : reconnectez-vous.", status: 401 }, { status: 401 }),
      authContext.setCookies
    );
  }

  const headers = new Headers({ "Content-Type": "application/json" });
  FORWARDED_HEADERS.forEach((name) => {
    const value = req.headers.get(name);
    if (value) headers.set(name, value);
  });
  headers.set("Authorization", `Bearer ${authContext.accessToken}`);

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
      { title: "Service injoignable", detail: `Impossible de joindre M1 (${TARGET}). Le service est-il démarré ?`, status: 502 },
      { status: 502 }
    ), authContext.setCookies);
  }

  return withAuthCookies(new NextResponse(upstream.status === 204 ? null : await upstream.text(), {
    status: upstream.status,
    headers: { "Content-Type": upstream.headers.get("content-type") ?? "application/json" },
  }), authContext.setCookies);
}

export { relay as GET, relay as POST, relay as PUT, relay as PATCH, relay as DELETE };
