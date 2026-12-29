import { Pill } from "@/components/ui/kit";
import { STATUS_META, type ExchangeStatus } from "@/lib/m6";

export const ExchangeStatusBadge = ({ status }: { status: ExchangeStatus }) => <Pill meta={STATUS_META[status]} live={status === "PENDING_VERIFICATION"} />;
