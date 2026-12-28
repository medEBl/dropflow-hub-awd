import assert from "node:assert/strict";
import { test } from "node:test";
import { Auth } from "@auth/core";
import { encode } from "@auth/core/jwt";
import type { JWT } from "next-auth/jwt";

const TEST_SECRET = "test-only-authjs-secret-with-adequate-length";

async function invokeJwtCallback(token: JWT): Promise<JWT> {
  const { authConfig } = await import("../auth");
  const callback = authConfig.callbacks?.jwt;
  assert.ok(callback);
  const result = await callback({
    token,
    account: null,
    profile: undefined,
    trigger: "update",
    session: undefined,
  } as Parameters<typeof callback>[0]);
  assert.ok(result);
  return result;
}

test("refreshes an expired Keycloak access token server-side", async () => {
  const previousIssuer = process.env.AUTH_KEYCLOAK_ISSUER;
  const previousClientId = process.env.AUTH_KEYCLOAK_ID;
  const previousClientSecret = process.env.AUTH_KEYCLOAK_SECRET;
  const originalFetch = globalThis.fetch;
  process.env.AUTH_KEYCLOAK_ISSUER = "https://keycloak.test/realms/dropflow";
  process.env.AUTH_KEYCLOAK_ID = "frontend-test-client";
  process.env.AUTH_KEYCLOAK_SECRET = "test-only-client-secret";
  let requestBody = "";
  globalThis.fetch = (async (_input: RequestInfo | URL, init?: RequestInit) => {
    requestBody = String(init?.body ?? "");
    return new Response(JSON.stringify({
      access_token: "refreshed-access-token",
      refresh_token: "rotated-refresh-token",
      expires_in: 240,
    }), { status: 200, headers: { "Content-Type": "application/json" } });
  }) as typeof fetch;

  try {
    const refreshed = await invokeJwtCallback({
      sub: "test-subject",
      accessToken: "expired-access-token",
      refreshToken: "test-refresh-token",
      expiresAt: Math.floor(Date.now() / 1000) - 30,
      roles: ["MERCHANT"],
    } as JWT);

    assert.ok(refreshed.accessToken === "refreshed-access-token", "the access token should be refreshed");
    assert.ok(refreshed.refreshToken === "rotated-refresh-token", "the rotated refresh token should be retained");
    assert.equal(refreshed.error, undefined);
    assert.match(requestBody, /grant_type=refresh_token/);
  } finally {
    globalThis.fetch = originalFetch;
    if (previousIssuer === undefined) delete process.env.AUTH_KEYCLOAK_ISSUER;
    else process.env.AUTH_KEYCLOAK_ISSUER = previousIssuer;
    if (previousClientId === undefined) delete process.env.AUTH_KEYCLOAK_ID;
    else process.env.AUTH_KEYCLOAK_ID = previousClientId;
    if (previousClientSecret === undefined) delete process.env.AUTH_KEYCLOAK_SECRET;
    else process.env.AUTH_KEYCLOAK_SECRET = previousClientSecret;
  }
});

test("marks a rejected refresh and omits tokens from the public Auth.js session response", async () => {
  const previousIssuer = process.env.AUTH_KEYCLOAK_ISSUER;
  const previousClientId = process.env.AUTH_KEYCLOAK_ID;
  const previousClientSecret = process.env.AUTH_KEYCLOAK_SECRET;
  const originalFetch = globalThis.fetch;
  process.env.AUTH_KEYCLOAK_ISSUER = "https://keycloak.test/realms/dropflow";
  process.env.AUTH_KEYCLOAK_ID = "frontend-test-client";
  process.env.AUTH_KEYCLOAK_SECRET = "test-only-client-secret";
  globalThis.fetch = (async () => new Response(
    JSON.stringify({ error: "invalid_grant" }),
    { status: 400, headers: { "Content-Type": "application/json" } }
  )) as typeof fetch;

  try {
    const failedRefresh = await invokeJwtCallback({
      sub: "test-subject",
      name: "Test User",
      email: "test@example.invalid",
      accessToken: "expired-access-token",
      refreshToken: "expired-refresh-token",
      expiresAt: Math.floor(Date.now() / 1000) - 30,
      roles: ["MERCHANT"],
    } as JWT);

    assert.equal(failedRefresh.error, "RefreshTokenError");

    const cookieName = "authjs.session-token";
    const encodedSession = await encode({
      token: failedRefresh,
      secret: TEST_SECRET,
      salt: cookieName,
      maxAge: 60,
    });
    const { authConfig } = await import("../auth");
    const response = await Auth(
      new Request("http://localhost/api/auth/session", {
        headers: { cookie: `${cookieName}=${encodeURIComponent(encodedSession)}` },
      }),
      { ...authConfig, secret: TEST_SECRET }
    );

    assert.equal(response.status, 200);
    const responseBody = await response.text();
    assert.ok(
      !responseBody.includes("expired-access-token") && !responseBody.includes("expired-refresh-token"),
      "the public session response must not include either token"
    );
    const session = JSON.parse(responseBody) as Record<string, unknown>;
    assert.ok(!("accessToken" in session), "the public session must omit accessToken");
    assert.ok(!("refreshToken" in session), "the public session must omit refreshToken");
    assert.equal((session.user as Record<string, unknown>).id, "test-subject");
    assert.equal(session.error, "RefreshTokenError");
  } finally {
    globalThis.fetch = originalFetch;
    if (previousIssuer === undefined) delete process.env.AUTH_KEYCLOAK_ISSUER;
    else process.env.AUTH_KEYCLOAK_ISSUER = previousIssuer;
    if (previousClientId === undefined) delete process.env.AUTH_KEYCLOAK_ID;
    else process.env.AUTH_KEYCLOAK_ID = previousClientId;
    if (previousClientSecret === undefined) delete process.env.AUTH_KEYCLOAK_SECRET;
    else process.env.AUTH_KEYCLOAK_SECRET = previousClientSecret;
  }
});

test("starts Keycloak authorization and clears the Auth.js session on sign-out", async () => {
  const previousIssuer = process.env.AUTH_KEYCLOAK_ISSUER;
  const previousClientId = process.env.AUTH_KEYCLOAK_ID;
  const previousClientSecret = process.env.AUTH_KEYCLOAK_SECRET;
  const originalFetch = globalThis.fetch;
  process.env.AUTH_KEYCLOAK_ISSUER = "https://keycloak.test/realms/dropflow";
  process.env.AUTH_KEYCLOAK_ID = "frontend-test-client";
  process.env.AUTH_KEYCLOAK_SECRET = "test-only-client-secret";
  globalThis.fetch = (async () => new Response(JSON.stringify({
    issuer: "https://keycloak.test/realms/dropflow",
    authorization_endpoint: "https://keycloak.test/realms/dropflow/protocol/openid-connect/auth",
    token_endpoint: "https://keycloak.test/realms/dropflow/protocol/openid-connect/token",
    userinfo_endpoint: "https://keycloak.test/realms/dropflow/protocol/openid-connect/userinfo",
    jwks_uri: "https://keycloak.test/realms/dropflow/protocol/openid-connect/certs",
  }), { status: 200, headers: { "Content-Type": "application/json" } })) as typeof fetch;

  try {
    const { authConfig } = await import("../auth");
    const csrfResponse = await Auth(
      new Request("http://localhost/api/auth/csrf"),
      { ...authConfig, secret: TEST_SECRET }
    );
    const csrf = await csrfResponse.json() as { csrfToken: string };
    const csrfCookie = csrfResponse.headers.get("set-cookie")?.split(";")[0];
    assert.ok(csrfCookie);

    const signInResponse = await Auth(
      new Request("http://localhost/api/auth/signin/keycloak", {
        method: "POST",
        headers: {
          cookie: csrfCookie,
          "content-type": "application/x-www-form-urlencoded",
        },
        body: new URLSearchParams({ csrfToken: csrf.csrfToken, callbackUrl: "http://localhost/dashboard" }),
      }),
      { ...authConfig, secret: TEST_SECRET }
    );
    const authorizationUrl = signInResponse.headers.get("location");
    assert.equal(signInResponse.status, 302);
    assert.ok(authorizationUrl?.startsWith(
      "https://keycloak.test/realms/dropflow/protocol/openid-connect/auth"
    ));

    const cookieName = "authjs.session-token";
    const encodedSession = await encode({
      token: { sub: "test-subject", accessToken: "private-token", roles: [] },
      secret: TEST_SECRET,
      salt: cookieName,
      maxAge: 60,
    });
    const signOutResponse = await Auth(
      new Request("http://localhost/api/auth/signout", {
        method: "POST",
        headers: {
          cookie: `${csrfCookie}; ${cookieName}=${encodeURIComponent(encodedSession)}`,
          "content-type": "application/x-www-form-urlencoded",
        },
        body: new URLSearchParams({ csrfToken: csrf.csrfToken }),
      }),
      { ...authConfig, secret: TEST_SECRET }
    );

    assert.equal(signOutResponse.status, 302);
    assert.ok(
      signOutResponse.headers.getSetCookie().some((cookie) =>
        cookie.startsWith(`${cookieName}=`) && /Max-Age=0|Expires=Thu, 01 Jan 1970/i.test(cookie)
      ),
      "sign-out should clear the session cookie"
    );
  } finally {
    globalThis.fetch = originalFetch;
    if (previousIssuer === undefined) delete process.env.AUTH_KEYCLOAK_ISSUER;
    else process.env.AUTH_KEYCLOAK_ISSUER = previousIssuer;
    if (previousClientId === undefined) delete process.env.AUTH_KEYCLOAK_ID;
    else process.env.AUTH_KEYCLOAK_ID = previousClientId;
    if (previousClientSecret === undefined) delete process.env.AUTH_KEYCLOAK_SECRET;
    else process.env.AUTH_KEYCLOAK_SECRET = previousClientSecret;
  }
});
