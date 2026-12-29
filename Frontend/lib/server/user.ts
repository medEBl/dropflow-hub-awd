import "server-only";
import { redirect } from "next/navigation";
import { auth } from "@/auth";
import type { CurrentUser } from "@/lib/roles";

/** Utilisateur connecté, pour les pages. Sans connexion : retour à la page de connexion. */
export async function currentUser(): Promise<CurrentUser> {
  const session = await auth();
  if (!session?.user) redirect("/login");
  const { user, roles } = session;
  const id = user.id ?? "";
  return {
    id,
    name: user.name || user.username || user.email || "Mon compte",
    email: user.email ?? "",
    username: user.username ?? "",
    roles: roles ?? [],
    merchantId: user.merchantId || id,
    supplierId: user.supplierId || id,
  };
}
