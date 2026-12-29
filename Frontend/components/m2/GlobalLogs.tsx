"use client";

import { useState } from "react";
import Link from "next/link";
import { ChevronRight, History } from "lucide-react";
import { useLoad } from "@/components/ui/hooks";
import { dateTime, EmptyState, ErrorBanner, Live, PageHeader, SearchInput, Segments, Skeleton, timeAgo } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { logText, shops, type IntegrationLog, type LogType } from "@/lib/m2";
import type { CurrentUser } from "@/lib/roles";
import { LogBadge } from "./ui";

type Group = "ALL" | "OK" | "PROBLEM";
const PROBLEMS: LogType[] = ["SIGNATURE_REJECTED", "ORDER_REJECTED", "ORDER_QUARANTINED"];
const inGroup = (log: IntegrationLog, group: Group) => group === "ALL" || PROBLEMS.includes(log.type) === (group === "PROBLEM");

/** Tout ce qui s'est passé dans les boutiques reliées, du plus récent au plus ancien. */
export default function GlobalLogs(_: { user: CurrentUser }) {
  const [group, setGroup] = useState<Group>("ALL");
  const [query, setQuery] = useState("");
  const { data, error, reload } = useLoad(async () => {
    const [logs, list] = await Promise.all([shops.allLogs(), shops.list()]);
    return { logs, names: new Map(list.map((shop) => [shop.id, shop.name])) };
  }, { every: 5000 });
  const q = query.trim().toLowerCase();
  const visible = (data?.logs ?? []).filter((log) => inGroup(log, group) && (!q || `${logText(log)} ${data?.names.get(log.shopId ?? "") ?? ""}`.toLowerCase().includes(q)));
  const count = (id: Group) => data?.logs.filter((log) => inGroup(log, id)).length;
  const root = useEnter<HTMLDivElement>();
  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader icon={History} title="Historique des boutiques" description="Les commandes reçues, importées ou refusées, boutique par boutique." actions={<Live />} />
      <div className="df-toolbar">
        <SearchInput value={query} onChange={setQuery} placeholder="Commande ou boutique" />
        <Segments
          label="Type"
          value={group}
          onChange={setGroup}
          options={[
            { id: "ALL", label: "Tout", count: count("ALL") },
            { id: "OK", label: "Réussi", count: count("OK") },
            { id: "PROBLEM", label: "Problèmes", count: count("PROBLEM") },
          ]}
        />
      </div>
      {error && <ErrorBanner message={error} onRetry={reload} />}
      {!data && !error && <Skeleton className="h-96" />}
      {data && (
        <div className="df-card overflow-hidden">
          <LogList logs={visible} names={data.names} />
        </div>
      )}
    </div>
  );
}

export function LogList({ logs, names }: { logs: IntegrationLog[]; names?: Map<string, string> }) {
  if (logs.length === 0) return <EmptyState icon={History} title="Rien à afficher" hint="L'activité apparaîtra ici dès qu'une commande arrivera." />;
  return (
    <ol>
      {logs.map((log, i) => (
        <li key={`${log.createdAt}-${i}`} className="grid sm:grid-cols-[12rem_minmax(0,1fr)_auto] items-center gap-x-5 gap-y-2 px-5 py-4 border-b border-[var(--df-line)] last:border-b-0">
          <span>
            <LogBadge type={log.type} />
          </span>
          <span className="min-w-0 text-[0.9375rem] break-words">
            {logText(log)}
            {names && log.shopId && names.get(log.shopId) && (
              <Link href={`/integrations/shops/${log.shopId}`} className="df-small flex items-center gap-1 hover:text-[var(--df-text)] w-fit">
                {names.get(log.shopId)} <ChevronRight className="w-3.5 h-3.5" />
              </Link>
            )}
          </span>
          <time className="df-small" title={dateTime(log.createdAt)}>
            {timeAgo(log.createdAt)}
          </time>
        </li>
      ))}
    </ol>
  );
}
