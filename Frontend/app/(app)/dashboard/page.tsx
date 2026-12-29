import Dashboard from "@/components/dashboard/Dashboard";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Tableau de bord" };

export default async function Page() {
  return <Dashboard user={await currentUser()} />;
}
