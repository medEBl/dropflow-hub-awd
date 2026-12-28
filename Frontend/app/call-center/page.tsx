import { auth } from "@/auth";
import CallCenterClient from "@/components/m3/CallCenterClient";

export const metadata = { title: "Call center | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

/** ?order=97 : traiter directement cette commande (lien « Traiter dans le call center » de la fiche). */
export default async function CallCenterPage({ searchParams }: { searchParams: Promise<{ order?: string }> }) {
  const { order: requestedOrder } = await searchParams;
  const session = AUTH_DISABLED ? null : await auth();
  const roles = AUTH_DISABLED ? ["ADMIN"] : ((session?.roles as string[] | undefined) ?? []);
  const me = session?.user?.username ?? null;
  const order = requestedOrder && /^\d+$/.test(requestedOrder) ? requestedOrder : null;
  return <CallCenterClient roles={roles} me={me} initialOrderId={order} />;
}
