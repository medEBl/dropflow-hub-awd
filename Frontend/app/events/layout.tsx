import SupportShell from "@/components/m7/SupportShell";

export const dynamic = "force-dynamic";

export default function EventsLayout({ children }: { children: React.ReactNode }) {
  return <SupportShell home="/events">{children}</SupportShell>;
}
