import { auth } from "@/auth";
import { NextResponse } from "next/server";
import { EXCHANGE_ROLES } from "@/lib/m6";
import { PRODUCT_ROLES } from "@/lib/m1";
import { CALL_CENTER_ROLES, ORDER_ROLES } from "@/lib/m3";
import { can as canM7 } from "@/lib/m7";

/** Démonstration locale sans Keycloak : AUTH_DISABLED=true laisse tout passer. Jamais activé par défaut. */
const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

/** Rôles autorisés sur /integrations (M2) : ceux de l'API (ADMIN, MERCHANT, SUPPORT) et leurs noms dans le realm dropflow. */
const INTEGRATION_ROLES = ["ADMIN", "MERCHANT", "ECOMMERCANT", "SUPPORT", "AGENT_SUPPORT"];

const authMiddleware = auth((req) => {
  const { nextUrl } = req;
  const isLoggedIn = !!req.auth?.user;
  const userRoles = (req.auth?.roles as string[]) || [];

  const isLoginPage = nextUrl.pathname.startsWith("/login");
  const isAuthApi = nextUrl.pathname.startsWith("/api/auth");
  const isUnauthorizedPage = nextUrl.pathname.startsWith("/unauthorized");

  // Laisser passer les API d'authentification
  if (isAuthApi) {
    return NextResponse.next();
  }

  // 1. Rediriger l'utilisateur connecté s'il tente d'aller sur /login
  if (isLoggedIn && isLoginPage) {
    return NextResponse.redirect(new URL("/dashboard", nextUrl));
  }

  // 2. Relais M1 / M2 / M3 / M5 / M6 / M7 : réponse JSON 401 plutôt qu'une redirection HTML vers /login
  if (!isLoggedIn && ["/api/m1", "/api/m2", "/api/m3", "/api/m5", "/api/m6", "/api/m7"].some((prefix) => nextUrl.pathname.startsWith(prefix))) {
    return NextResponse.json({ title: "Non authentifié", detail: "Session expirée : reconnectez-vous.", status: 401 }, { status: 401 });
  }

  // 3. Rediriger vers /login si non authentifié et tentative d'accès à une page protégée
  if (!isLoggedIn && !isLoginPage && !isUnauthorizedPage) {
    const callbackUrl = encodeURIComponent(nextUrl.pathname + nextUrl.search);
    return NextResponse.redirect(new URL(`/login?callbackUrl=${callbackUrl}`, nextUrl));
  }

  // 4. Contrôle d'accès basé sur les rôles (RBAC)
  if (isLoggedIn) {
    // Route /admin réservée strictement au rôle ADMIN
    if (nextUrl.pathname.startsWith("/admin") && !userRoles.includes("ADMIN")) {
      return NextResponse.redirect(new URL("/unauthorized?required=ADMIN", nextUrl));
    }
    // Espace M2 (intégrations boutiques)
    if (nextUrl.pathname.startsWith("/integrations") && !userRoles.some((role) => INTEGRATION_ROLES.includes(role))) {
      return NextResponse.redirect(new URL("/unauthorized?required=MERCHANT", nextUrl));
    }
    // Espace M1 (produits et stock)
    if (nextUrl.pathname.startsWith("/products") && !userRoles.some((role) => PRODUCT_ROLES.includes(role))) {
      return NextResponse.redirect(new URL("/unauthorized?required=SUPPLIER", nextUrl));
    }
    // Espace M3 (commandes et call center)
    if (nextUrl.pathname.startsWith("/orders") && !userRoles.some((role) => ORDER_ROLES.includes(role))) {
      return NextResponse.redirect(new URL("/unauthorized?required=AGENT", nextUrl));
    }
    if (nextUrl.pathname.startsWith("/call-center") && !userRoles.some((role) => CALL_CENTER_ROLES.includes(role))) {
      return NextResponse.redirect(new URL("/unauthorized?required=AGENT", nextUrl));
    }
    // Espace M6 (échanges / SAV)
    if (nextUrl.pathname.startsWith("/exchanges") && !userRoles.some((role) => EXCHANGE_ROLES.includes(role))) {
      return NextResponse.redirect(new URL("/unauthorized?required=AGENT", nextUrl));
    }
    // Espace M7 (tickets de conseil, journal des événements)
    if (nextUrl.pathname.startsWith("/support") && !canM7.tickets(userRoles)) {
      return NextResponse.redirect(new URL("/unauthorized?required=SUPPORT", nextUrl));
    }
    if (nextUrl.pathname.startsWith("/events") && !canM7.events(userRoles)) {
      return NextResponse.redirect(new URL("/unauthorized?required=ADMIN", nextUrl));
    }
  }

  return NextResponse.next();
});

export default AUTH_DISABLED ? () => NextResponse.next() : authMiddleware;

export const config = {
  matcher: [
    /*
     * Match all request paths except:
     * - _next/static (fichiers statiques)
     * - _next/image (optimisation d'images)
     * - favicon.ico
     * - images et icônes
     */
    "/((?!_next/static|_next/image|favicon.ico|.*\\.(?:svg|png|jpg|jpeg|gif|webp)$).*)",
  ],
};
