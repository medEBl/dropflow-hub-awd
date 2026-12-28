import { auth } from "@/auth";
import ProductsClient from "@/components/m1/ProductsClient";

export const metadata = { title: "Produits & Stock | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

export default async function ProductsPage() {
  const session = AUTH_DISABLED ? null : await auth();
  const roles = AUTH_DISABLED ? ["ADMIN"] : ((session?.roles as string[] | undefined) ?? []);
  return <ProductsClient roles={roles} userId={session?.user?.id} />;
}
