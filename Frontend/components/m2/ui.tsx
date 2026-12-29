import { Pill } from "@/components/ui/kit";
import { initials } from "@/components/shell/AppShell";
import { LOG_META, PLATFORM_LABEL, STATUS_META, STATUSES, type LogType, type OrderStatus, type Platform } from "@/lib/m2";

export const StatusBadge = ({ status }: { status: OrderStatus }) => <Pill meta={STATUS_META[status]} live={status === "RECEIVED"} />;
export const LogBadge = ({ type }: { type: LogType }) => <Pill meta={LOG_META[type] ?? { label: "Mise à jour", pill: "is--neutral" }} />;
export const PlatformBadge = ({ platform }: { platform: Platform }) => <Pill meta={{ label: PLATFORM_LABEL[platform], pill: platform === "SHOPIFY" ? "is--shopify" : "is--woo" }} />;
export const ShopAvatar = ({ name, platform }: { name: string; platform: Platform }) => (
  <span className="df-avatar" data-platform={platform === "SHOPIFY" ? "shopify" : "woo"} aria-hidden>
    {initials(name)}
  </span>
);

export type Counts = Record<OrderStatus, number>;
export function countByStatus(orders: { status: OrderStatus }[]): Counts {
  const counts: Counts = { RECEIVED: 0, IMPORTED: 0, REJECTED: 0, QUARANTINED: 0 };
  orders.forEach((o) => (counts[o.status] += 1));
  return counts;
}

/** Répartition des commandes par statut : une barre et sa légende. */
export function StatusBar({ counts, legend = true }: { counts: Counts; legend?: boolean }) {
  const total = STATUSES.reduce((sum, s) => sum + counts[s], 0);
  return (
    <div className="flex flex-col gap-3">
      <div className="df-bar" role="img" aria-label={STATUSES.map((s) => `${STATUS_META[s].label} ${counts[s]}`).join(", ")}>
        {STATUSES.filter((s) => counts[s] > 0).map((s) => (
          <span key={s} style={{ width: `${(counts[s] / total) * 100}%`, "--c": STATUS_META[s].color } as React.CSSProperties} />
        ))}
      </div>
      {legend && (
        <div className="flex flex-wrap gap-x-4 gap-y-1.5">
          {STATUSES.map((s) => (
            <span key={s} className="df-small flex items-center gap-1.5">
              <i className="w-2 h-2 rounded-full" style={{ background: STATUS_META[s].color }} /> {STATUS_META[s].label} <b className="text-[var(--df-text)]">{counts[s]}</b>
            </span>
          ))}
        </div>
      )}
    </div>
  );
}
