"use client";

import { useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import { CheckCircle2, Clock, Lock, MessageCircle, MessagesSquare, Plus } from "lucide-react";
import { useLoad } from "@/components/ui/hooks";
import { EmptyState, ErrorBanner, Live, PageHeader, plural, rowLink, SearchInput, StatCard, TableSkeleton, timeAgo } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { PersonName } from "@/components/ui/people";
import { can, PLATFORM_LABEL, TICKET_META, TICKET_STATUSES, tickets, type TicketStatus } from "@/lib/m7";
import type { CurrentUser } from "@/lib/roles";
import CreateTicketDialog from "./CreateTicketDialog";
import { TicketStatusBadge } from "./ui";

const ICON: Record<TicketStatus, typeof Clock> = { OPEN: Clock, ANSWERED: CheckCircle2, CLOSED: Lock };

/** Demandes de conseil : un compteur par statut (un clic filtre), recherche, puis la liste. */
export default function TicketsClient({ user }: { user: CurrentUser }) {
  const router = useRouter();
  const staff = can.reply(user.roles);
  const { data, error, reload } = useLoad(tickets.list, { every: 10000 });
  const [status, setStatus] = useState<TicketStatus | null>(null);
  const [query, setQuery] = useState("");
  const [creating, setCreating] = useState(false);
  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    return (data ?? []).filter((t) => (!status || t.status === status) && (!q || `${t.subject} ${t.message} ${t.createdBy}`.toLowerCase().includes(q)));
  }, [data, status, query]);
  const root = useEnter<HTMLDivElement>();
  const create = (
    <button type="button" onClick={() => setCreating(true)} className="df-btn is--primary">
      <Plus className="df-btn__icon" /> Demander conseil
    </button>
  );
  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader
        icon={MessageCircle}
        title={staff ? "Demandes de conseil" : "Conseil"}
        description={staff ? "Les vendeurs vous parlent de leurs publicités. Aidez-les à mieux vendre." : "Votre publicité ne vend pas assez ? Un conseiller vous répond ici."}
        actions={can.create(user.roles) ? create : undefined}
      />
      <div className="df-stats">
        {TICKET_STATUSES.map((s) => (
          <StatCard
            key={s}
            label={TICKET_META[s].label}
            value={data && data.filter((t) => t.status === s).length}
            icon={ICON[s]}
            color={TICKET_META[s].color}
            active={status === s}
            onClick={() => setStatus(status === s ? null : s)}
          />
        ))}
      </div>
      {error && <ErrorBanner message={error} onRetry={reload} />}
      <section className="flex flex-col gap-4">
        <div className="df-toolbar">
          <SearchInput value={query} onChange={setQuery} placeholder="Sujet ou message" />
          <Live />
        </div>
        <div className="df-card overflow-hidden">
          {data && visible.length === 0 ? (
            <EmptyState
              icon={MessagesSquare}
              title={data.length ? "Aucune demande ne correspond" : "Aucune demande pour l'instant"}
              hint={data.length ? "Changez la recherche ou le statut." : staff ? "Les questions des vendeurs arriveront ici." : "Posez votre première question, c'est gratuit."}
              action={!data.length && can.create(user.roles) ? create : undefined}
            />
          ) : (
            <div className="overflow-x-auto">
              <table className="df-table">
                <thead>
                  <tr>
                    <th>Sujet</th>
                    <th>Publicité</th>
                    <th>Statut</th>
                    {staff && <th>Vendeur</th>}
                    <th>Dernier message</th>
                  </tr>
                </thead>
                <tbody>
                  {!data && !error && <TableSkeleton columns={staff ? 5 : 4} />}
                  {visible.map((t) => (
                    <tr key={t.id} {...rowLink(() => router.push(`/support/${t.id}`))}>
                      <td className="max-w-[24rem]">
                        <b className="block truncate">{t.subject}</b>
                        <p className="df-small">{t.replies.length ? plural(t.replies.length, "réponse") : "Pas encore de réponse"}</p>
                      </td>
                      <td data-label="Publicité">{PLATFORM_LABEL[t.platform]}</td>
                      <td data-label="Statut">
                        <TicketStatusBadge status={t.status} />
                      </td>
                      {staff && (
                        <td data-label="Vendeur">
                          <PersonName id={t.merchantId} />
                        </td>
                      )}
                      <td data-label="Dernier message" className="text-[var(--df-muted)]">{timeAgo(t.replies.at(-1)?.repliedAt ?? t.createdAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </section>
      {creating && <CreateTicketDialog chooseMerchant={can.chooseMerchant(user.roles)} onClose={() => setCreating(false)} onCreated={(t) => router.push(`/support/${t.id}`)} />}
    </div>
  );
}
