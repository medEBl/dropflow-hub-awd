import OrderDetail from "@/components/m3/OrderDetail";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Commande" };

export default async function Page({ params }: { params: Promise<{ id: string }> }) {
  const [user, { id }] = await Promise.all([currentUser(), params]);
  return <OrderDetail user={user} id={decodeURIComponent(id)} />;
}
