import EventsClient from "@/components/m7/EventsClient";

export const metadata = { title: "Journal des événements | DropFlow Hub" };

/** Réservé à ADMIN (middleware.ts, et de toute façon refusé par M7). */
export default function EventsPage() {
  return <EventsClient />;
}
