"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { ScrollText } from "lucide-react";
import { M2Error, m2, type IntegrationLog, type LogType } from "@/lib/m2";
import { useEnter, useFlipPill } from "./motion";
import { ArrowChip, EmptyState, ErrorBanner, LogBadge, PageHeader, SearchInput, Skeleton, dateTime, timeAgo } from "./ui";

type Group = "ALL" | "OK" | "ERR" | "WARN";
const GROUPS: { id: Group; label: string; types: LogType[] | null }[] = [
  { id: "ALL", label: "Tout", types: null },
  { id: "OK", label: "Succès", types: ["SHOP_CONNECTED", "WEBHOOK_RECEIVED", "ORDER_IMPORTED", "SYNC_REQUESTED"] },
  { id: "ERR", label: "Erreurs", types: ["SIGNATURE_REJECTED", "ORDER_REJECTED"] },
  { id: "WARN", label: "À surveiller", types: ["ORDER_QUARANTINED", "WEBHOOK_DUPLICATE"] },
];

/** Journal d'intégration de toutes les boutiques (100 dernières entrées). */
export default function GlobalLogs() {
  const [logs, setLogs] = useState<IntegrationLog[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [group, setGroup] = useState<Group>("ALL");
  const [query, setQuery] = useState("");

  const load = useCallback(async () => {
    try {
      setLogs(await m2<IntegrationLog[]>("integrations/logs"));
      setError(null);
    } catch (e) {
      setError(e instanceof M2Error ? e.message : "Erreur inattendue");
    }
  }, []);

  useEffect(() => {
    load();
    const timer = setInterval(load, 3000);
    return () => clearInterval(timer);
  }, [load]);

  const visible = useMemo(() => {
    const types = GROUPS.find((g) => g.id === group)!.types;
    const q = query.trim().toLowerCase();
    return (logs ?? []).filter((l) => (!types || types.includes(l.type)) && (!q || (l.message ?? "").toLowerCase().includes(q)));
  }, [logs, group, query]);

  const root = useEnter<HTMLDivElement>();
  const groups = useFlipPill<HTMLDivElement>([group, logs === null]);

  return (
    <div ref={root} className="flex flex-col gap-[3em]">
      <PageHeader
        eyebrow="Traçabilité"
        title="Journal d'intégration"
        description="Tous les échanges avec les boutiques : webhooks reçus, signatures refusées, imports, quarantaines. Actualisé toutes les 3 secondes."
      />

      <div data-reveal className="flex flex-col sm:flex-row sm:items-center justify-between gap-[0.75em] pb-[1.25em] border-b border-[var(--df-line)]">
        <div ref={groups} className="df-seg is--light w-fit" role="tablist" aria-label="Type d'événement">
          <span data-flip-bg className="df-seg__bg" />
          {GROUPS.map(({ id, label, types }) => {
            const n = (logs ?? []).filter((l) => !types || types.includes(l.type)).length;
            return (
              <button
                key={id}
                role="tab"
                aria-selected={group === id}
                data-flip-item
                data-flip-active={group === id ? "" : undefined}
                onClick={() => setGroup(id)}
                className="df-seg__item"
              >
                <span className="df-seg__label">
                  {label}
                  <span className="df-seg__count">{n}</span>
                </span>
              </button>
            );
          })}
        </div>
        <SearchInput value={query} onChange={setQuery} placeholder="Rechercher dans les messages…" />
      </div>

      {error && <ErrorBanner message={error} onRetry={load} />}
      {!logs && !error && <Skeleton className="h-[24em]" />}
      {logs && <Timeline logs={visible} showShop />}
    </div>
  );
}

/** Journal en liste horodatée (réutilisé dans la fiche boutique). */
export function Timeline({ logs, showShop = false }: { logs: IntegrationLog[]; showShop?: boolean }) {
  if (logs.length === 0) {
    return (
      <div className="df-card">
        <EmptyState icon={ScrollText} title="Journal vide" hint="Les événements apparaîtront ici dès qu'une boutique enverra un webhook." />
      </div>
    );
  }
  return (
    <ol className="df-card overflow-hidden">
      {logs.map((log, i) => (
        <li
          key={`${log.createdAt}-${i}`}
          data-reveal
          className="grid grid-cols-1 sm:grid-cols-[3.5em_13em_1fr_auto] items-center gap-x-[1.25em] gap-y-[0.5em] px-[1.5em] py-[1.125em] border-b border-[var(--df-line)] last:border-b-0 transition-colors hover:bg-[var(--df-raised)]"
        >
          <span className="hidden sm:block df-mono text-[0.75em] text-[var(--df-muted)]">{String(i + 1).padStart(3, "0")}</span>
          <div>
            <LogBadge type={log.type} />
          </div>
          <p className="min-w-0 text-[0.9375em] leading-[1.45] break-words">{log.message}</p>
          <div className="flex items-center gap-[0.75em] shrink-0">
            <time className="df-mono text-[0.75em] text-[var(--df-muted)] whitespace-nowrap" title={dateTime(log.createdAt)}>
              {timeAgo(log.createdAt)}
            </time>
            {showShop && log.shopId && (
              <Link href={`/integrations/shops/${log.shopId}`} className="text-[0.875em]" title="Ouvrir la boutique" aria-label="Ouvrir la boutique">
                <ArrowChip />
              </Link>
            )}
          </div>
        </li>
      ))}
    </ol>
  );
}
