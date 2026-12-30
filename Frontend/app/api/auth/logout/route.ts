import { NextResponse } from "next/server";
import { signOut } from "@/auth";
import { getServerAuthContext } from "@/lib/server/keycloak-session";
import { siteUrl } from "@/lib/server/site-url";
import { CLOSED_SESSION } from "@/lib/session";

/** Déconnexion complète : le site, puis le serveur de connexion, et retour à l'accueil. */
export async function GET(request: Request) {
  const { idToken, session } = await getServerAuthContext(request);
  await signOut({ redirect: false });
  const end = new URL(`${process.env.AUTH_KEYCLOAK_ISSUER}/protocol/openid-connect/logout`);
  end.searchParams.set("client_id", process.env.AUTH_KEYCLOAK_ID ?? "");
  end.searchParams.set("post_logout_redirect_uri", `${siteUrl(request)}/`);
  // Prouve de quelle session il s'agit : sans lui, une page de confirmation s'affiche
  if (idToken) end.searchParams.set("id_token_hint", idToken);
  const response = NextResponse.redirect(end);
  // Une page encore ouverte peut remettre le cookie qui vient d'être effacé : cette session reste refusée (voir middleware.ts)
  if (session?.sid) response.cookies.set(CLOSED_SESSION, session.sid, { httpOnly: true, sameSite: "lax", path: "/", maxAge: 24 * 60 * 60 });
  return response;
}
