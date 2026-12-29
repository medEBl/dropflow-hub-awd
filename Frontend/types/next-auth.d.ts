import { DefaultSession } from "next-auth";
import "next-auth/jwt";

declare module "next-auth" {
  interface Session {
    user: {
      id?: string;
      username?: string;
      merchantId?: string;
      supplierId?: string;
      roles: string[];
    } & DefaultSession["user"];
    roles: string[];
    /** Numéro de cette session sur le serveur de connexion. */
    sid?: string;
    error?: "RefreshTokenError" | string;
  }

  interface User {
    roles?: string[];
  }
}

declare module "next-auth/jwt" {
  interface JWT {
    accessToken?: string;
    refreshToken?: string;
    /** Sert seulement à fermer la session au moment de la déconnexion. */
    idToken?: string;
    expiresAt?: number;
    sid?: string;
    preferredUsername?: string;
    merchantId?: string;
    supplierId?: string;
    roles: string[];
    error?: "RefreshTokenError" | string;
  }
}
