import { auth } from "@/auth";
import ExchangesClient from "@/components/m6/ExchangesClient";

export const metadata = { title: "Échanges | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

export default async function ExchangesPage() {
  const roles = AUTH_DISABLED ? ["ADMIN"] : (((await auth())?.roles as string[] | undefined) ?? []);
  return <ExchangesClient roles={roles} />;
}
