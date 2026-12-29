import GlobalLogs from "@/components/m2/GlobalLogs";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Historique des boutiques" };

export default async function Page() {
  return <GlobalLogs user={await currentUser()} />;
}
