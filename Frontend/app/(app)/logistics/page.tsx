import LogisticsClient from "@/components/m4/LogisticsClient";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Livraisons" };

export default async function Page() {
  return <LogisticsClient user={await currentUser()} />;
}
