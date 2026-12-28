import { auth } from "@/auth";
import ProductDetail from "@/components/m1/ProductDetail";

export const metadata = { title: "Produit | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

export default async function ProductPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const roles = AUTH_DISABLED ? ["ADMIN"] : (((await auth())?.roles as string[] | undefined) ?? []);
  return <ProductDetail id={decodeURIComponent(id)} roles={roles} />;
}
