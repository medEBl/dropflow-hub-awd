import CallCenterClient from "@/components/m3/CallCenterClient";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Confirmation des commandes" };

/** ?order=97 : traiter directement cette commande (bouton « Appeler le client » de la fiche commande). */
export default async function Page({ searchParams }: { searchParams: Promise<{ order?: string }> }) {
  const [user, { order }] = await Promise.all([currentUser(), searchParams]);
  return <CallCenterClient user={user} initialOrderId={order && /^\d+$/.test(order) ? order : null} />;
}
