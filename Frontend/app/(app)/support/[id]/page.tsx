import TicketDetail from "@/components/m7/TicketDetail";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Conversation" };

export default async function Page({ params }: { params: Promise<{ id: string }> }) {
  const [user, { id }] = await Promise.all([currentUser(), params]);
  return <TicketDetail user={user} id={decodeURIComponent(id)} />;
}
