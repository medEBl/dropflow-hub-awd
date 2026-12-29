import { Pill } from "@/components/ui/kit";
import { STATUS_META, type Order, type OrderStatus } from "@/lib/m3";

export const OrderStatusBadge = ({ status }: { status: OrderStatus }) => <Pill meta={STATUS_META[status]} live={status === "PENDING_CALL"} />;

const SOURCE: Record<string, string> = { SHOPIFY: "Shopify", WOOCOMMERCE: "WooCommerce", MANUAL: "Saisie à la main" };
export const sourceLabel = (source: string) => SOURCE[source] ?? "Boutique en ligne";

export const noAnswers = (o: Order) => o.attempts.filter((a) => a.outcome === "NO_ANSWER").length;
export const articles = (o: Order) => o.items.reduce((sum, i) => sum + i.quantity, 0);
