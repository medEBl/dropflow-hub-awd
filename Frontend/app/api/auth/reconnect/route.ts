import { NextResponse } from "next/server";
import { signIn } from "@/auth";
import { siteUrl } from "@/lib/server/site-url";

/**
 * Départ vers la page de connexion, puis retour sur `returnTo`.
 * `email` : déjà rempli dans le formulaire. `action=password` : changer son mot de passe.
 */
export async function GET(request: Request) {
  const params = new URL(request.url).searchParams;
  const returnTo = params.get("returnTo") ?? "";
  // Seulement une page de ce site : jamais une adresse externe (//site.com, /\site.com, https://...)
  const redirectTo = /^\/(?![/\\])/.test(returnTo) ? returnTo : "/dashboard";
  try {
    const url: string = await signIn(
      "keycloak",
      { redirectTo, redirect: false },
      {
        ...(params.get("email") && { login_hint: params.get("email")! }),
        ...(params.get("action") === "password" && { kc_action: "UPDATE_PASSWORD" }),
      }
    );
    return NextResponse.redirect(url);
  } catch (error) {
    console.error(error);
    return NextResponse.redirect(new URL("/login?error=unavailable", siteUrl(request)));
  }
}
