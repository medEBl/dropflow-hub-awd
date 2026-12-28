import { auth } from "@/auth";
import ExchangeDetail from "@/components/m6/ExchangeDetail";

export const metadata = { title: "Demande d'échange | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

export default async function ExchangePage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const roles = AUTH_DISABLED ? ["ADMIN"] : (((await auth())?.roles as string[] | undefined) ?? []);
  return <ExchangeDetail id={id} roles={roles} />;
}
