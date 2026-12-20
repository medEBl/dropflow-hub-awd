import M3Shell from "@/components/m3/M3Shell";
import "../integrations/flow.css";
import "./m3.css";

export const dynamic = "force-dynamic";

/** M3 — Commandes : coque commune de l'espace M3 (voir components/m3/M3Shell). */
export default function OrdersLayout({ children }: { children: React.ReactNode }) {
  return <M3Shell callbackUrl="/orders">{children}</M3Shell>;
}
