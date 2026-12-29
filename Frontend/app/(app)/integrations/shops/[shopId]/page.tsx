import ShopDetail from "@/components/m2/ShopDetail";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Boutique" };

export default async function Page({ params }: { params: Promise<{ shopId: string }> }) {
  const [user, { shopId }] = await Promise.all([currentUser(), params]);
  return <ShopDetail user={user} id={decodeURIComponent(shopId)} />;
}
