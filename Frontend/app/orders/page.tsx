import { auth } from "@/auth";
import OrdersClient from "@/components/m3/OrdersClient";
import { can } from "@/lib/m3";

export const metadata = { title: "Commandes | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

export default async function OrdersPage() {
  const session = AUTH_DISABLED ? null : await auth();
  const roles = AUTH_DISABLED ? ["ADMIN"] : ((session?.roles as string[] | undefined) ?? []);
  // Même règle que M3 (CurrentUser.merchantScope) : claim merchant_id, sinon sub
  const ownMerchantId = can.allMerchants(roles) ? undefined : session?.user?.merchantId || session?.user?.id;
  return <OrdersClient roles={roles} ownMerchantId={ownMerchantId} />;
}
