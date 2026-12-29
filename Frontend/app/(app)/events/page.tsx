import EventsClient from "@/components/m7/EventsClient";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Activité" };

export default async function Page() {
  return <EventsClient user={await currentUser()} />;
}
