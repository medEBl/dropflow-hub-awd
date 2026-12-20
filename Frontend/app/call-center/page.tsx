import { auth } from "@/auth";
import CallCenterClient from "@/components/m3/CallCenterClient";
import { usernameFromToken } from "@/lib/m3-server";

export const metadata = { title: "Call center | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

/** ?order=97 : traiter directement cette commande (lien « Traiter dans le call center » de la fiche). */
export default async function CallCenterPage({ searchParams }: { searchParams: { order?: string } }) {
  const session = AUTH_DISABLED ? null : await auth();
  const roles = AUTH_DISABLED ? ["ADMIN"] : ((session?.roles as string[] | undefined) ?? []);
  const me = usernameFromToken(session?.accessToken) ?? null;
  const order = searchParams.order && /^\d+$/.test(searchParams.order) ? searchParams.order : null;
  return <CallCenterClient roles={roles} me={me} initialOrderId={order} />;
}
