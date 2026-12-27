import M3Shell from "@/components/m3/M3Shell";
import "../integrations/flow.css";
import "../orders/m3.css";

export const dynamic = "force-dynamic";

/** M3 — Call center : même coque que l'espace Commandes (voir components/m3/M3Shell). */
export default function CallCenterLayout({ children }: { children: React.ReactNode }) {
  return <M3Shell callbackUrl="/call-center">{children}</M3Shell>;
}
