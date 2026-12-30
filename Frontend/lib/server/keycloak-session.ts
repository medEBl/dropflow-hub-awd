import "server-only";
import { Auth } from "@auth/core";
import type { Session } from "next-auth";
import type { NextResponse } from "next/server";
import { authConfig } from "@/auth";
import { siteUrl } from "@/lib/server/site-url";

export interface ServerAuthContext {
  session: Session | null;
  accessToken?: string;
  idToken?: string;
  setCookies: string[];
}

export async function getServerAuthContext(request: Request): Promise<ServerAuthContext> {
  let accessToken: string | undefined;
  let idToken: string | undefined;
  const callbacks = authConfig.callbacks ?? {};
  const sessionCallback = callbacks.session;
  if (!sessionCallback) {
    throw new Error("Auth.js session callback is not configured");
  }
  const headers = new Headers();
  const cookie = request.headers.get("cookie");
  if (cookie) headers.set("cookie", cookie);

  for (const name of ["host", "x-forwarded-host", "x-forwarded-proto"]) {
    const value = request.headers.get(name);
    if (value) headers.set(name, value);
  }

  const sessionRequest = new Request(new URL("/api/auth/session", siteUrl(request)), {
    method: "GET",
    headers,
  });
  const response = await Auth(sessionRequest, {
    ...authConfig,
    callbacks: {
      ...callbacks,
      async session(params) {
        if ("token" in params) {
          accessToken = params.token.error !== "RefreshTokenError"
            && typeof params.token.accessToken === "string"
            ? params.token.accessToken
            : undefined;
          idToken = params.token.idToken as string | undefined;
        }
        return sessionCallback(params);
      },
    },
  });

  return {
    session: await response.json() as Session | null,
    accessToken,
    idToken,
    setCookies: response.headers.getSetCookie(),
  };
}

export function withAuthCookies<T extends NextResponse>(response: T, cookies: string[]): T {
  for (const cookie of cookies) {
    response.headers.append("set-cookie", cookie);
  }
  return response;
}
