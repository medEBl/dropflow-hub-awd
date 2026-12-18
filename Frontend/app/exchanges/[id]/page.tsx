import { auth } from "@/auth";
import ExchangeDetail from "@/components/m6/ExchangeDetail";

export const metadata = { title: "Demande d'échange | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

export default async function ExchangePage({ params }: { params: { id: string } }) {
  const roles = AUTH_DISABLED ? ["ADMIN"] : (((await auth())?.roles as string[] | undefined) ?? []);
  return <ExchangeDetail id={params.id} roles={roles} />;
}
