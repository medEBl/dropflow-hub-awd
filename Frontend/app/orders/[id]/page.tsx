import { auth } from "@/auth";
import OrderDetail from "@/components/m3/OrderDetail";

export const metadata = { title: "Commande | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

export default async function OrderPage({ params }: { params: { id: string } }) {
  const roles = AUTH_DISABLED ? ["ADMIN"] : (((await auth())?.roles as string[] | undefined) ?? []);
  return <OrderDetail id={params.id} roles={roles} />;
}
