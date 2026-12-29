import NextAuth from "next-auth";
import Keycloak from "next-auth/providers/keycloak";
import type { NextAuthConfig } from "next-auth";
import type { JWT } from "next-auth/jwt";

/** Rôles internes de Keycloak, sans intérêt pour le site. */
const INTERNAL_ROLES = ["default-roles-dropflow", "offline_access", "uma_authorization"];

/** Ce que le site lit dans le jeton d'accès : nom d'utilisateur, rôles, numéro de vendeur ou de fournisseur. */
function readIdentity(accessToken: string | undefined): Partial<JWT> {
  try {
    const payload = JSON.parse(Buffer.from(accessToken!.split(".")[1], "base64").toString("utf-8"));
    const text = (value: unknown) => (typeof value === "string" && value ? value : undefined);
    const roles: unknown = payload.realm_access?.roles ?? payload.roles;
    return {
      // Numéro du compte : Auth.js met à la place un numéro tiré au hasard
      ...(text(payload.sub) && { sub: payload.sub }),
      sid: text(payload.sid),
      merchantId: text(payload.merchant_id),
      supplierId: text(payload.supplier_id),
      ...(text(payload.preferred_username) && { preferredUsername: payload.preferred_username }),
      ...(Array.isArray(roles) && { roles: roles.filter((role) => !INTERNAL_ROLES.includes(role)) }),
    };
  } catch {
    return {};
  }
}

async function refreshAccessToken(token: JWT): Promise<JWT> {
  try {
    const issuer = process.env.AUTH_KEYCLOAK_ISSUER;
    if (!issuer || !token.refreshToken) throw new Error("Missing issuer or refresh token");
    const response = await fetch(`${issuer}/protocol/openid-connect/token`, {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({
        client_id: process.env.AUTH_KEYCLOAK_ID || "",
        client_secret: process.env.AUTH_KEYCLOAK_SECRET || "",
        grant_type: "refresh_token",
        refresh_token: token.refreshToken,
      }),
    });
    const fresh = await response.json();
    if (!response.ok) throw fresh;
    return {
      ...token,
      ...readIdentity(fresh.access_token),
      accessToken: fresh.access_token,
      refreshToken: fresh.refresh_token ?? token.refreshToken,
      idToken: fresh.id_token ?? token.idToken,
      expiresAt: Math.floor(Date.now() / 1000) + (fresh.expires_in ?? 300),
      error: undefined,
    };
  } catch {
    return { ...token, error: "RefreshTokenError" };
  }
}

export const authConfig: NextAuthConfig = {
  trustHost: true,
  providers: [
    Keycloak({
      clientId: process.env.AUTH_KEYCLOAK_ID,
      clientSecret: process.env.AUTH_KEYCLOAK_SECRET,
      issuer: process.env.AUTH_KEYCLOAK_ISSUER,
      authorization: { params: { scope: "openid email profile roles" } },
    }),
  ],
  pages: { signIn: "/login", error: "/login" },
  session: { strategy: "jwt", maxAge: 30 * 24 * 60 * 60 },
  callbacks: {
    async jwt({ token, account }) {
      // Connexion : les jetons restent dans le cookie chiffré, jamais dans la session envoyée au navigateur
      if (account) {
        return {
          ...token,
          roles: [],
          ...readIdentity(account.access_token),
          accessToken: account.access_token,
          refreshToken: account.refresh_token,
          idToken: account.id_token,
          expiresAt: account.expires_at ?? Math.floor(Date.now() / 1000) + 300,
        };
      }
      // Jeton encore valable (marge de 10 s), sinon il est renouvelé
      if (token.expiresAt && Date.now() < (token.expiresAt - 10) * 1000) return token;
      return refreshAccessToken(token);
    },

    async session({ session, token }) {
      session.roles = token.roles || [];
      session.error = token.error;
      session.sid = token.sid;
      if (session.user) {
        if (typeof token.sub === "string") session.user.id = token.sub;
        session.user.username = token.preferredUsername;
        session.user.merchantId = token.merchantId;
        session.user.supplierId = token.supplierId;
        session.user.roles = token.roles || [];
      }
      return session;
    },
  },
};

export const { handlers, signIn, signOut, auth } = NextAuth(authConfig);
