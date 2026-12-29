import OrdersClient from "@/components/m3/OrdersClient";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Commandes" };

export default async function Page() {
  return <OrdersClient user={await currentUser()} />;
}
