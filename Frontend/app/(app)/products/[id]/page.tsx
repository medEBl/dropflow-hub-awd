import ProductDetail from "@/components/m1/ProductDetail";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Fiche produit" };

export default async function Page({ params }: { params: Promise<{ id: string }> }) {
  const [user, { id }] = await Promise.all([currentUser(), params]);
  return <ProductDetail user={user} id={decodeURIComponent(id)} />;
}
