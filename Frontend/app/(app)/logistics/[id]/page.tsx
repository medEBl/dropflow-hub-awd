import ParcelDetail from "@/components/m4/ParcelDetail";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Colis" };

export default async function Page({ params }: { params: Promise<{ id: string }> }) {
  const [user, { id }] = await Promise.all([currentUser(), params]);
  return <ParcelDetail user={user} id={decodeURIComponent(id)} />;
}
