"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import { MessagesSquare, Plus } from "lucide-react";
import { RollLabel, useEnter } from "@/components/m2/motion";
import { ArrowChip, EmptyState, ErrorBanner, PageHeader, SearchInput, Skeleton, timeAgo } from "@/components/m2/ui";
import { can, PLATFORM_LABEL, TICKET_META, TICKET_STATUSES, tickets, type Ticket, type TicketStatus } from "@/lib/m7";
import CreateTicketDialog from "./CreateTicketDialog";
import { TicketStatusBadge } from "./ui";

/** Liste des tickets de conseil : compteurs qui servent de filtre, recherche, création. */
export default function TicketsClient({ roles }: { roles: string[] }) {
  const router = useRouter();
  const [items, setItems] = useState<Ticket[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [filter, setFilter] = useState<TicketStatus | null>(null);
  const [query, setQuery] = useState("");
  const [creating, setCreating] = useState(false);
  const staff = can.reply(roles);

  const load = useCallback(async () => {
    try {
      setItems(await tickets.list());
      setError(null);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Erreur inattendue");
    }
  }, []);

  useEffect(() => {
    load();
    const timer = setInterval(load, 10000);
    return () => clearInterval(timer);
  }, [load]);

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    return (items ?? []).filter(
      (t) => (!filter || t.status === filter) && (!q || [t.subject, t.message, t.merchantId, t.createdBy].some((v) => v.toLowerCase().includes(q)))
    );
  }, [items, filter, query]);

  const root = useEnter<HTMLDivElement>();

  return (
    <div ref={root} className="flex flex-col gap-[3em]">
      <PageHeader
        eyebrow="M7 · Conseil marketing"
        title={staff ? "Tickets des marchands" : "Vos demandes de conseil"}
        description={
          staff
            ? "Les marchands décrivent une campagne publicitaire qui ne marche pas. Ouvrez un ticket pour leur répondre."
            : "Une publicité Facebook, Instagram ou TikTok ne vend pas assez ? Décrivez-la : un conseiller vous répond ici."
        }
        actions={
          can.create(roles) ? (
            <button onClick={() => setCreating(true)} className="df-btn is--primary" data-magnetic>
              <Plus className="df-btn__icon" />
              <RollLabel>Demander conseil</RollLabel>
            </button>
          ) : undefined
        }
      />

      <div className="grid grid-cols-3 gap-[0.75em]">
        {TICKET_STATUSES.map((status) => (
          <button
            key={status}
            data-reveal
            onClick={() => setFilter(filter === status ? null : status)}
            className="df-card is--link p-[1.25em] !flex flex-col items-start gap-[1em] text-left"
            aria-pressed={filter === status}
            style={filter === status ? { outline: `2px solid ${TICKET_META[status].color}` } : undefined}
          >
            <TicketStatusBadge status={status} />
            <span className="df-h-l df-mono">{items === null ? "–" : items.filter((t) => t.status === status).length}</span>
          </button>
        ))}
      </div>

      {error && <ErrorBanner message={error} onRetry={load} />}

      <div className="flex flex-col gap-[1.25em]">
        <div data-reveal className="flex flex-col sm:flex-row sm:items-center justify-between gap-[1em] pb-[1.25em] border-b border-[var(--df-line)]">
          <span className="df-small">
            {filter ? `Statut : ${TICKET_META[filter].label}` : "Tous les tickets"} · {visible.length}
          </span>
          <SearchInput value={query} onChange={setQuery} placeholder={staff ? "Sujet, message, marchand…" : "Sujet, message…"} />
        </div>

        {items === null && !error && <Skeleton className="h-[20em]" />}

        {items !== null && visible.length === 0 && (
          <div className="df-card">
            <EmptyState
              icon={MessagesSquare}
              title={items.length === 0 ? "Aucun ticket pour l'instant" : "Aucun ticket ne correspond"}
              hint={items.length > 0 ? "Changez le statut ou la recherche." : staff ? "Les demandes des marchands arriveront ici." : "Décrivez votre première campagne pour recevoir un conseil."}
            />
          </div>
        )}

        {visible.length > 0 && (
          <div data-reveal className="df-card overflow-x-auto">
            <table className="df-table">
              <thead>
                <tr>
                  <th>Statut</th>
                  <th>Sujet</th>
                  <th>Publicité</th>
                  {staff && <th>Marchand</th>}
                  <th>Réponses</th>
                  <th>Ouvert</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {visible.map((t) => (
                  <tr
                    key={t.id}
                    className="is--click"
                    tabIndex={0}
                    onClick={() => router.push(`/support/${t.id}`)}
                    onKeyDown={(ev) => ev.key === "Enter" && router.push(`/support/${t.id}`)}
                  >
                    <td>
                      <TicketStatusBadge status={t.status} />
                    </td>
                    <td>{t.subject}</td>
                    <td>{PLATFORM_LABEL[t.platform]}</td>
                    {staff && <td className="df-mono">{t.merchantId}</td>}
                    <td className="df-mono">{t.replies.length}</td>
                    <td className="df-small">{timeAgo(t.createdAt)}</td>
                    <td>
                      <span className="df-table__go inline-block">
                        <ArrowChip />
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {creating && (
        <CreateTicketDialog
          chooseMerchant={can.chooseMerchant(roles)}
          onClose={() => setCreating(false)}
          onCreated={(created) => {
            setCreating(false);
            router.push(`/support/${created.id}`);
          }}
        />
      )}
    </div>
  );
}
