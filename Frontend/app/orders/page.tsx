import { auth } from "@/auth";
import OrdersClient from "@/components/m3/OrdersClient";
import { can } from "@/lib/m3";
import { merchantIdFromToken } from "@/lib/m3-server";

export const metadata = { title: "Commandes | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

export default async function OrdersPage() {
  const session = AUTH_DISABLED ? null : await auth();
  const roles = AUTH_DISABLED ? ["ADMIN"] : ((session?.roles as string[] | undefined) ?? []);
  const ownMerchantId = can.allMerchants(roles) ? undefined : merchantIdFromToken(session?.accessToken);
  return <OrdersClient roles={roles} ownMerchantId={ownMerchantId} />;
}
