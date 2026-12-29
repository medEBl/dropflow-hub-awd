import "server-only";
import { NextResponse } from "next/server";
import { hasRole } from "@/lib/roles";
import { AccountError } from "./accounts";
import { getServerAuthContext, withAuthCookies } from "./keycloak-session";

/** Exécute une action sur les comptes et transforme les refus en réponses lisibles. */
export async function answer(run: () => Promise<unknown>): Promise<NextResponse> {
  try {
    return NextResponse.json(await run());
  } catch (error) {
    if (error instanceof AccountError) return NextResponse.json({ detail: error.message, status: error.status }, { status: error.status });
    console.error(error);
    return NextResponse.json({ title: "Unavailable", status: 503 }, { status: 503 });
  }
}

/** Même chose, réservé à certains rôles. `run` reçoit l'identifiant de l'utilisateur connecté. */
export async function answerFor(request: Request, roles: string[], run: (userId: string) => Promise<unknown>): Promise<NextResponse> {
  const { session, accessToken, setCookies } = await getServerAuthContext(request);
  if (!session?.user || !accessToken) return NextResponse.json({ status: 401 }, { status: 401 });
  if (!hasRole(session.roles ?? [], ...roles)) return NextResponse.json({ status: 403 }, { status: 403 });
  return withAuthCookies(await answer(() => run(session.user.id ?? "")), setCookies);
}
