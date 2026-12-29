import { Pill } from "@/components/ui/kit";
import { TICKET_META, type TicketStatus } from "@/lib/m7";

export const TicketStatusBadge = ({ status }: { status: TicketStatus }) => <Pill meta={TICKET_META[status]} live={status === "OPEN"} />;
