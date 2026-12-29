import { NextResponse } from "next/server";
import { auth } from "@/auth";
import { PRODUCT_ROLES } from "@/lib/m1";
import { INTEGRATION_ROLES } from "@/lib/m2";
import { CALL_CENTER_ROLES, ORDER_ROLES } from "@/lib/m3";
import { LOGISTICS_ROLES } from "@/lib/m4";
import { FINANCE_ROLES } from "@/lib/m5";
import { EXCHANGE_ROLES } from "@/lib/m6";
import { can as canSupport } from "@/lib/m7";
import { CLOSED_SESSION } from "@/lib/session";

/** Pages d'accueil : ouvertes à tous, inutiles une fois connecté. */
const WELCOME = ["/", "/login", "/register"];
/** Ouvert à tous, connecté ou non. */
const PUBLIC = ["/api/auth", "/api/register", "/unauthorized"];

/** Qui peut ouvrir chaque page ; les autres pages demandent seulement d'être connecté. Les services revérifient toujours. */
const some = (wanted: string[]) => (roles: string[]) => roles.some((role) => wanted.includes(role));
const PAGES: [prefix: string, allowed: (roles: string[]) => boolean][] = [
  ["/admin", some(["ADMIN"])],
  ["/events", canSupport.events],
  ["/products", some(PRODUCT_ROLES)],
  ["/integrations", some(INTEGRATION_ROLES)],
  ["/orders", some(ORDER_ROLES)],
  ["/call-center", some(CALL_CENTER_ROLES)],
  ["/logistics", some(LOGISTICS_ROLES)],
  ["/exchanges", some(EXCHANGE_ROLES)],
  ["/finance", some(FINANCE_ROLES)],
  ["/support", canSupport.tickets],
];

const under = (path: string, prefix: string) => path === prefix || path.startsWith(`${prefix}/`);

export default auth((req) => {
  const { pathname, search } = req.nextUrl;
  const go = (path: string) => NextResponse.redirect(new URL(path, req.nextUrl));
  if (PUBLIC.some((prefix) => under(pathname, prefix))) return NextResponse.next();

  // Session fermée, ou que le serveur de connexion ne renouvelle plus : l'utilisateur n'est pas connecté
  const closed = !!req.auth?.sid && req.auth.sid === req.cookies.get(CLOSED_SESSION)?.value;
  const connected = !!req.auth?.user && !req.auth.error && !closed;
  if (WELCOME.includes(pathname)) return connected ? go("/dashboard") : NextResponse.next();

  if (!connected) {
    if (pathname.startsWith("/api/")) return NextResponse.json({ title: "Unauthorized", status: 401 }, { status: 401 });
    return go(`/login?callbackUrl=${encodeURIComponent(pathname + search)}`);
  }
  const page = PAGES.find(([prefix]) => under(pathname, prefix));
  return page && !page[1](req.auth?.roles ?? []) ? go("/unauthorized") : NextResponse.next();
});

export const config = {
  // Tout sauf les fichiers du site (scripts, polices, images, icône)
  matcher: ["/((?!_next/static|_next/image|.*\\.(?:svg|png|jpg|jpeg|gif|webp|ico|woff2)$).*)"],
};
