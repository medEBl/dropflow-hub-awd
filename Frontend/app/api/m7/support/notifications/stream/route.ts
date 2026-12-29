import { NextRequest, NextResponse } from "next/server";
import { getServerAuthContext, withAuthCookies } from "@/lib/server/keycloak-session";
import { gateway } from "@/lib/server/relay";

export const dynamic = "force-dynamic";

/**
 * Notifications en direct. Le relais habituel attend la fin de la réponse ; celle-ci ne finit pas, elle est donc
 * transmise au navigateur au fur et à mesure. Fermée avec la page.
 */
export async function GET(req: NextRequest) {
  const { session, accessToken, setCookies } = await getServerAuthContext(req);
  // 204 : le navigateur ne réessaie pas tout seul en boucle sans connexion valide
  if (!session?.user || !accessToken) return withAuthCookies(new NextResponse(null, { status: 204 }), setCookies);
  try {
    const upstream = await fetch(`${process.env.M7_API_URL || gateway()}/api/support/notifications/stream`, {
      headers: { Accept: "text/event-stream", Authorization: `Bearer ${accessToken}` },
      cache: "no-store",
      signal: req.signal,
    });
    if (!upstream.ok) return withAuthCookies(NextResponse.json({ status: upstream.status }, { status: upstream.status }), setCookies);
    return withAuthCookies(
      new NextResponse(upstream.body, {
        headers: { "Content-Type": "text/event-stream", "Cache-Control": "no-cache, no-transform" },
      }),
      setCookies
    );
  } catch {
    return withAuthCookies(NextResponse.json({ title: "Bad gateway", status: 502 }, { status: 502 }), setCookies);
  }
}
