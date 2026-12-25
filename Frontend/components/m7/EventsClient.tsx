"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { ChevronDown, Loader2, ScrollText } from "lucide-react";
import { RollLabel, useEnter } from "@/components/m2/motion";
import { dateTime, EmptyState, ErrorBanner, PageHeader, SearchInput, Skeleton, timeAgo } from "@/components/m2/ui";
import { eventLabel, events, eventSummary, SOURCE_LABEL, type EventPage, type EventSource, type EventStats, type SystemEvent } from "@/lib/m7";
import { LevelBadge } from "./ui";

const PAGE = 50;

/** Journal d'audit de l'administrateur : chiffres par microservice (qui servent de filtre), puis les événements. */
export default function EventsClient() {
  const [stats, setStats] = useState<EventStats | null>(null);
  const [data, setData] = useState<EventPage | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [source, setSource] = useState<EventSource | undefined>();
  const [warningsOnly, setWarningsOnly] = useState(false);
  const [orderId, setOrderId] = useState("");
  const [size, setSize] = useState(PAGE);
  /** Une réponse lente d'un ancien filtre ne doit pas remplacer la plus récente. */
  const last = useRef(0);

  const load = useCallback(async () => {
    const call = ++last.current;
    try {
      const [nextStats, nextData] = await Promise.all([
        events.stats(),
        events.list({ source, level: warningsOnly ? "WARNING" : undefined, orderId: orderId.trim() || undefined, size }),
      ]);
      if (call !== last.current) return;
      setStats(nextStats);
      setData(nextData);
      setError(null);
    } catch (e) {
      if (call === last.current) setError(e instanceof Error ? e.message : "Erreur inattendue");
    }
  }, [source, warningsOnly, orderId, size]);

  useEffect(() => {
    const first = setTimeout(load, 250); // laisse finir la saisie du numéro de commande
    const timer = setInterval(load, 5000);
    return () => {
      clearTimeout(first);
      clearInterval(timer);
    };
  }, [load]);

  const filtered = !!source || warningsOnly || !!orderId.trim();
  const root = useEnter<HTMLDivElement>();

  return (
    <div ref={root} className="flex flex-col gap-[3em]">
      <PageHeader
        eyebrow="M7 · Administration"
        title="Journal central"
        description="Tout ce que les six services annoncent sur RabbitMQ, au même endroit. Tapez un numéro de commande pour revoir son histoire. Actualisé toutes les 5 secondes."
      />

      {error && <ErrorBanner message={error} onRetry={load} />}

      <div className="grid grid-cols-2 md:grid-cols-3 lg:grid-cols-6 gap-[0.75em]">
        {(stats?.services ?? (Object.keys(SOURCE_LABEL) as EventSource[]).map((s) => ({ source: s, total: null, warnings: 0, lastEventAt: null }))).map((s) => (
          <button
            key={s.source}
            data-reveal
            onClick={() => setSource(source === s.source ? undefined : s.source)}
            aria-pressed={source === s.source}
            className="df-card is--link p-[1.25em] !flex flex-col items-start gap-[0.75em] text-left"
            style={source === s.source ? { outline: "2px solid var(--df-accent)" } : undefined}
          >
            <span className="df-eyebrow">
              {s.source} · {SOURCE_LABEL[s.source]}
            </span>
            <span className="df-h-l df-mono">{s.total ?? "–"}</span>
            <span className="df-small">{s.lastEventAt ? timeAgo(s.lastEventAt) : s.total === null ? "" : "Rien reçu"}</span>
            {s.warnings > 0 && <span className="df-pill is--quarantined w-fit">{s.warnings} à surveiller</span>}
          </button>
        ))}
      </div>

      <div className="flex flex-col gap-[1.25em]">
        <div data-reveal className="flex flex-col sm:flex-row sm:items-center justify-between gap-[1em] pb-[1.25em] border-b border-[var(--df-line)]">
          <div className="flex flex-wrap items-center gap-[1.25em]">
            <span className="df-small">
              {data ? data.total : "–"} événement{data && data.total > 1 ? "s" : ""}
              {source && ` · ${source}`}
            </span>
            <label className="m6-check">
              <input type="checkbox" checked={warningsOnly} onChange={(e) => setWarningsOnly(e.target.checked)} />
              À surveiller seulement
            </label>
          </div>
          <SearchInput value={orderId} onChange={setOrderId} placeholder="Numéro de commande" />
        </div>

        {!data && !error && <Skeleton className="h-[20em]" />}

        {data && data.items.length === 0 && (
          <div className="df-card">
            <EmptyState
              icon={ScrollText}
              title={filtered ? "Aucun événement ne correspond" : "Journal vide"}
              hint={filtered ? "Changez les filtres." : "Confirmez une commande ou créez un échange : l'événement apparaîtra ici."}
            />
          </div>
        )}

        {data && data.items.length > 0 && (
          <ol className="df-card overflow-hidden">
            {data.items.map((e) => (
              <EventLine key={e.id} event={e} />
            ))}
          </ol>
        )}

        {data && data.items.length < data.total && size < 200 && (
          <button onClick={() => setSize(Math.min(size + PAGE, 200))} className="df-btn is--ghost self-center">
            {data.size !== size && <Loader2 className="df-btn__icon animate-spin" />}
            <RollLabel>Voir plus</RollLabel>
          </button>
        )}
      </div>
    </div>
  );
}

/** Une ligne ; un clic montre le message complet tel que le service l'a envoyé. */
function EventLine({ event }: { event: SystemEvent }) {
  return (
    <li className="border-b border-[var(--df-line)] last:border-b-0">
      <details className="group">
        <summary className="grid grid-cols-[auto_1fr_auto] md:grid-cols-[2.5em_16em_1fr_auto_auto] items-center gap-x-[1.25em] gap-y-[0.5em] px-[1.5em] py-[1.125em] cursor-pointer list-none [&::-webkit-details-marker]:hidden hover:bg-[var(--df-raised)]">
          <span className="df-mono font-semibold">{event.source}</span>
          <span className="min-w-0 break-words md:contents">
            <span className="block font-semibold">{eventLabel(event.eventType)}</span>
            <span className="block df-small min-w-0 md:truncate">{eventSummary(event)}</span>
          </span>
          <span className="hidden md:block">{event.level === "WARNING" && <LevelBadge level={event.level} />}</span>
          <span className="flex items-center gap-[0.75em]">
            <time className="df-mono text-[0.75em] text-[var(--df-muted)] whitespace-nowrap" title={dateTime(event.occurredAt)}>
              {timeAgo(event.occurredAt)}
            </time>
            <ChevronDown className="w-[1em] h-[1em] transition-transform group-open:rotate-180" />
          </span>
        </summary>
        <div className="px-[1.5em] pb-[1.5em] flex flex-col gap-[0.75em]">
          <span className="df-small df-mono break-all">
            {event.routingKey} · {event.eventType} · {event.id}
          </span>
          <pre className="df-mono text-[0.8125em] leading-[1.6] p-[1.25em] rounded-[0.5em] bg-[var(--df-raised)] overflow-x-auto">{JSON.stringify(event.payload, null, 2)}</pre>
        </div>
      </details>
    </li>
  );
}
