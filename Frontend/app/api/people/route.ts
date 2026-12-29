import type { Person } from "@/components/ui/people";
import { listAccounts } from "@/lib/server/accounts";
import { answerFor } from "@/lib/server/reply";

let cache: { at: number; people: Person[] } | null = null;

/** Noms des comptes, pour que l'équipe voie des noms au lieu de numéros et d'identifiants. */
export function GET(request: Request) {
  return answerFor(request, ["ADMIN", "AGENT", "LOGISTICS", "SUPPORT", "FINANCE_AGENT"], async () => {
    if (!cache || Date.now() - cache.at > 30_000) {
      const accounts = await listAccounts();
      cache = {
        at: Date.now(),
        people: accounts.flatMap((a) => [
          { id: a.username, name: a.name, kind: "user" as const },
          ...(a.number ? [{ id: a.number, name: a.company ?? a.name, kind: a.role === "SUPPLIER" ? ("supplier" as const) : ("seller" as const) }] : []),
        ]),
      };
    }
    return cache.people;
  });
}
