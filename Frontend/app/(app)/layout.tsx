import AppShell from "@/components/shell/AppShell";
import { currentUser } from "@/lib/server/user";

/** Espace connecté : le même menu et la même barre pour toutes les pages. */
export default async function AppLayout({ children }: { children: React.ReactNode }) {
  return <AppShell user={await currentUser()}>{children}</AppShell>;
}
