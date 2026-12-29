import TicketsClient from "@/components/m7/TicketsClient";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Conseil" };

export default async function Page() {
  return <TicketsClient user={await currentUser()} />;
}
