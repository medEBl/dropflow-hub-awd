import ExchangesClient from "@/components/m6/ExchangesClient";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Échanges" };

export default async function Page() {
  return <ExchangesClient user={await currentUser()} />;
}
