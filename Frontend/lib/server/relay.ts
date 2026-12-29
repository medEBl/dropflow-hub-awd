import { NextRequest, NextResponse } from "next/server";
import { getServerAuthContext, withAuthCookies } from "@/lib/server/keycloak-session";

/** Adresse commune des services (Gateway). Un service lancé seul se règle avec M1_API_URL … M7_API_URL. */
export const gateway = () => process.env.GATEWAY_URL || process.env.NEXT_PUBLIC_GATEWAY_URL || "http://localhost:8080";

interface RelayOptions {
  /** Adresse directe du service, sinon la Gateway. */
  target?: string;
  /** Seuls ces chemins sont relayés. */
  allowed: RegExp;
  /** En-têtes de la requête à transmettre en plus du corps. */
  forward?: string[];
  /** Rôles exigés pour ce chemin et cette méthode ; undefined : chemin refusé. Le service revérifie toujours. */
  roles?: (method: string, path: string) => string[] | undefined;
}

const problem = (status: number, title: string) => NextResponse.json({ title, status }, { status });

/**
 * Relais du site vers un service. Le jeton de connexion est ajouté ici, côté serveur : il n'est jamais visible
 * dans le navigateur.
 */
export function createRelay({ target, allowed, forward = [], roles }: RelayOptions) {
  return async function relay(req: NextRequest, { params }: { params: Promise<{ path: string[] }> }) {
    const path = (await params).path.join("/");
    if (!allowed.test(path)) return problem(404, "Not found");

    const { session, accessToken, setCookies } = await getServerAuthContext(req);
    const reply = (res: NextResponse) => withAuthCookies(res, setCookies);
    if (!session?.user || !accessToken) return reply(problem(401, "Unauthorized"));

    if (roles) {
      const required = roles(req.method, path);
      if (!required) return reply(problem(404, "Not found"));
      if (!session.roles?.some((role) => required.includes(role))) return reply(problem(403, "Forbidden"));
    }

    const headers = new Headers({ "Content-Type": "application/json", Authorization: `Bearer ${accessToken}` });
    for (const name of forward) {
      const value = req.headers.get(name);
      if (value) headers.set(name, value);
    }

    try {
      const upstream = await fetch(`${target || gateway()}/api/${path}${req.nextUrl.search}`, {
        method: req.method,
        headers,
        body: req.method === "GET" || req.method === "HEAD" ? undefined : await req.text(),
        cache: "no-store",
      });
      return reply(
        new NextResponse(upstream.status === 204 ? null : await upstream.text(), {
          status: upstream.status,
          headers: { "Content-Type": upstream.headers.get("content-type") ?? "application/json" },
        })
      );
    } catch {
      return reply(problem(502, "Bad gateway"));
    }
  };
}
