import { auth } from "@/auth";
import OrdersClient from "@/components/m3/OrdersClient";

export const metadata = { title: "Commandes | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

export default async function OrdersPage() {
  const roles = AUTH_DISABLED ? ["ADMIN"] : (((await auth())?.roles as string[] | undefined) ?? []);
  return <OrdersClient roles={roles} />;
}
