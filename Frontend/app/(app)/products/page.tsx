import ProductsClient from "@/components/m1/ProductsClient";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Produits" };

export default async function Page() {
  return <ProductsClient user={await currentUser()} />;
}
