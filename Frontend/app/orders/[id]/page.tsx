import { auth } from "@/auth";
import OrderDetail from "@/components/m3/OrderDetail";

export const metadata = { title: "Commande | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

export default async function OrderPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const roles = AUTH_DISABLED ? ["ADMIN"] : (((await auth())?.roles as string[] | undefined) ?? []);
  return <OrderDetail id={id} roles={roles} />;
}
