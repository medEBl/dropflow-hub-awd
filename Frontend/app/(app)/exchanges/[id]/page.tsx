import ExchangeDetail from "@/components/m6/ExchangeDetail";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Échange" };

export default async function Page({ params }: { params: Promise<{ id: string }> }) {
  const [user, { id }] = await Promise.all([currentUser(), params]);
  return <ExchangeDetail user={user} id={decodeURIComponent(id)} />;
}
