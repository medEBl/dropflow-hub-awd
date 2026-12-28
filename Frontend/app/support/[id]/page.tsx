import { auth } from "@/auth";
import TicketDetail from "@/components/m7/TicketDetail";

export const metadata = { title: "Ticket | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

export default async function TicketPage({ params }: { params: Promise<{ id: string }> }) {
  const roles = AUTH_DISABLED ? ["ADMIN"] : (((await auth())?.roles as string[] | undefined) ?? []);
  return <TicketDetail id={(await params).id} roles={roles} />;
}
