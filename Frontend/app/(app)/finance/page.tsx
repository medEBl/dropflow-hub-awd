import FinanceClient from "@/components/m5/FinanceClient";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Finances" };

export default async function Page() {
  return <FinanceClient user={await currentUser()} />;
}
