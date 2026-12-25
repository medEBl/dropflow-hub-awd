import { auth } from "@/auth";
import ProductDetail from "@/components/m1/ProductDetail";

export const metadata = { title: "Produit | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

export default async function ProductPage({ params }: { params: { id: string } }) {
  const roles = AUTH_DISABLED ? ["ADMIN"] : (((await auth())?.roles as string[] | undefined) ?? []);
  return <ProductDetail id={decodeURIComponent(params.id)} roles={roles} />;
}
