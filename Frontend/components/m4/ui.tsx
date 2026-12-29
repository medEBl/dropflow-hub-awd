import { Pill } from "@/components/ui/kit";
import { STATUS_META, type Parcel, type ParcelStatus } from "@/lib/m4";

export const ParcelStatusBadge = ({ status }: { status: ParcelStatus }) => <Pill meta={STATUS_META[status]} live={status === "IN_TRANSIT"} />;

/** « Commande #12 » ou « Échange #3 » : d'où vient le colis. */
export const origin = (p: Parcel) => (p.type === "ORDER" ? `Commande #${p.orderId}` : `Échange #${p.exchangeId}`);
