"use client";

import { useEffect, useState } from "react";
import { Activity, AlertTriangle, Boxes, Coins, RefreshCcw, ScrollText, ShoppingBag, Store, Truck } from "lucide-react";
import { useLoad } from "@/components/ui/hooks";
import { dateTime, EmptyState, ErrorBanner, Live, PageHeader, plural, SearchInput, Skeleton, StatCard, timeAgo } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { PersonName } from "@/components/ui/people";
import { eventLabel, events, eventSummary, SOURCE_LABEL, type EventSource, type SystemEvent } from "@/lib/m7";
import type { CurrentUser } from "@/lib/roles";

const PAGE = 50;
const MAX = 200;
const SOURCES = Object.keys(SOURCE_LABEL) as EventSource[];
export const SOURCE_ICON: Record<EventSource, typeof Truck> = { M1: Boxes, M2: Store, M3: ShoppingBag, M4: Truck, M5: Coins, M6: RefreshCcw };

/** Tout ce qui se passe sur la plateforme, en direct : filtrer par domaine, retrouver l'histoire d'une commande. */
export default function EventsClient(_: { user: CurrentUser }) {
  const [source, setSource] = useState<EventSource | undefined>();
  const [warnings, setWarnings] = useState(false);
  const [typed, setTyped] = useState("");
  const [orderId, setOrderId] = useState("");
  const [size, setSize] = useState(PAGE);
  useEffect(() => {
    const timer = setTimeout(() => setOrderId(typed.trim().replace(/^#/, "")), 300);
    return () => clearTimeout(timer);
  }, [typed]);
  const stats = useLoad(events.stats, { every: 5000 });
  const { data, error, reload } = useLoad(() => events.list({ source, level: warnings ? "WARNING" : undefined, orderId: orderId || undefined, size }), {
    key: [source, warnings, orderId, size].join("|"),
    every: 5000,
  });
  const filtered = !!source || warnings || !!orderId;
  const root = useEnter<HTMLDivElement>();
  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader icon={Activity} title="Activité" description="Tout ce qui se passe sur la plateforme, au moment où ça se passe." actions={<Live />} />
      <div className="df-stats">
        {SOURCES.map((s) => {
          const line = stats.data?.services.find((x) => x.source === s);
          return (
            <StatCard
              key={s}
              label={SOURCE_LABEL[s]}
              value={stats.data ? (line?.total ?? 0) : null}
              icon={SOURCE_ICON[s]}
              hint={line?.warnings ? `${line.warnings} à surveiller` : line?.lastEventAt ? timeAgo(line.lastEventAt) : "Rien pour l'instant"}
              color={line?.warnings ? "var(--df-amber)" : undefined}
              active={source === s}
              onClick={() => setSource(source === s ? undefined : s)}
            />
          );
        })}
      </div>
      {error && <ErrorBanner message={error} onRetry={reload} />}
      <section className="flex flex-col gap-4">
        <div className="df-toolbar">
          <SearchInput value={typed} onChange={setTyped} placeholder="N° de commande" />
          <label className="df-check">
            <input type="checkbox" checked={warnings} onChange={(e) => setWarnings(e.target.checked)} /> À surveiller seulement
          </label>
        </div>
        {!data && !error && <Skeleton className="h-96" />}
        {data && (
          <div className="df-card overflow-hidden">
            {data.items.length === 0 ? (
              <EmptyState icon={ScrollText} title={filtered ? "Rien ne correspond" : "Aucune activité"} hint={filtered ? "Changez les filtres." : "La première commande apparaîtra ici."} />
            ) : (
              <EventList items={data.items} />
            )}
          </div>
        )}
        {data && data.items.length < data.total && size < MAX && (
          <button type="button" onClick={() => setSize(Math.min(size + PAGE, MAX))} className="df-btn self-center">
            Voir plus ({plural(data.total - data.items.length, "restant")})
          </button>
        )}
      </section>
    </div>
  );
}

export function EventList({ items }: { items: SystemEvent[] }) {
  return (
    <ol>
      {items.map((e) => {
        const warning = e.level === "WARNING";
        const Icon = warning ? AlertTriangle : (SOURCE_ICON[e.source] ?? Activity);
        const color = warning ? "var(--df-amber)" : "var(--df-accent)";
        const summary = eventSummary(e);
        return (
          <li key={e.id} className="grid grid-cols-[auto_minmax(0,1fr)_auto] items-center gap-4 px-5 py-4 border-b border-[var(--df-line)] last:border-b-0">
            <span className="grid place-items-center w-10 h-10 rounded-xl" style={{ color, background: `color-mix(in srgb, ${color} 13%, transparent)` }}>
              <Icon className="w-5 h-5" />
            </span>
            <span className="min-w-0">
              <b className="block text-[0.9375rem]">{eventLabel(e.eventType)}</b>
              <span className="df-small block truncate">
                {e.merchantId && (
                  <>
                    <PersonName id={e.merchantId} />
                    {summary && ", "}
                  </>
                )}
                {summary}
              </span>
            </span>
            <time className="df-small whitespace-nowrap" title={dateTime(e.occurredAt)}>
              {timeAgo(e.occurredAt)}
            </time>
          </li>
        );
      })}
    </ol>
  );
}
