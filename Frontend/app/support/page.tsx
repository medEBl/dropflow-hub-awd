import { auth } from "@/auth";
import TicketsClient from "@/components/m7/TicketsClient";

export const metadata = { title: "Conseil marketing | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

export default async function SupportPage() {
  const roles = AUTH_DISABLED ? ["ADMIN"] : (((await auth())?.roles as string[] | undefined) ?? []);
  return <TicketsClient roles={roles} />;
}
