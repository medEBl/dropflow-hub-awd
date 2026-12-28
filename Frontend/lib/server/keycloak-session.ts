import "server-only";
import { Auth } from "@auth/core";
import { headers } from "next/headers";
import type { Session } from "next-auth";
import type { NextResponse } from "next/server";
import { authConfig } from "@/auth";

export interface ServerAuthContext {
  session: Session | null;
  accessToken?: string;
  setCookies: string[];
}

export async function getServerAuthContext(request: Request): Promise<ServerAuthContext> {
  let accessToken: string | undefined;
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

  const sessionRequest = new Request(new URL("/api/auth/session", request.url), {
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
        }
        return sessionCallback(params);
      },
    },
  });

  return {
    session: await response.json() as Session | null,
    accessToken,
    setCookies: response.headers.getSetCookie(),
  };
}

export async function getServerAuthContextFromHeaders(): Promise<ServerAuthContext> {
  const incomingHeaders = await headers();
  const host = incomingHeaders.get("x-forwarded-host") ?? incomingHeaders.get("host") ?? "localhost";
  const protocol = incomingHeaders.get("x-forwarded-proto") ?? "http";
  const requestHeaders = new Headers();
  const cookie = incomingHeaders.get("cookie");
  if (cookie) requestHeaders.set("cookie", cookie);

  return getServerAuthContext(new Request(`${protocol}://${host}/`, { headers: requestHeaders }));
}

export function withAuthCookies<T extends NextResponse>(response: T, cookies: string[]): T {
  for (const cookie of cookies) {
    response.headers.append("set-cookie", cookie);
  }
  return response;
}
