import { signIn } from "@/auth";
import { NextResponse } from "next/server";

/**
 * Reconnexion quand Keycloak a fermé la session mais que le cookie du site existe encore : /login ne convient pas
 * (le middleware renvoie un utilisateur « connecté » vers /dashboard). On relance donc la connexion Keycloak,
 * qui remplace le cookie, puis on revient sur la page de départ.
 */
export async function GET(request: Request) {
  const returnTo = new URL(request.url).searchParams.get("returnTo") ?? "";
  // Seulement une page de ce site : jamais une adresse externe (//site.com, /\site.com, https://...)
  const redirectTo = /^\/(?![/\\])/.test(returnTo) ? returnTo : "/dashboard";
  const keycloakUrl: string = await signIn("keycloak", { redirectTo, redirect: false });
  return NextResponse.redirect(keycloakUrl);
}
