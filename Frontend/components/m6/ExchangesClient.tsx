"use client";

import { useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import { Ban, CheckCircle2, ClipboardCheck, Clock, Plus, RefreshCcw, XCircle } from "lucide-react";
import { ItemName, useProducts } from "@/components/m1/catalog";
import { useLoad } from "@/components/ui/hooks";
import { EmptyState, ErrorBanner, Live, PageHeader, rowLink, SearchInput, StatCard, TableSkeleton, timeAgo } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { PersonName } from "@/components/ui/people";
import { can, exchanges, REASON_LABEL, STATUS_META, STATUSES, type ExchangeStatus } from "@/lib/m6";
import { hasRole, type CurrentUser } from "@/lib/roles";
import CreateExchangeDialog from "./CreateExchangeDialog";
import { ExchangeStatusBadge } from "./ui";

const ICON: Record<ExchangeStatus, typeof Clock> = { PENDING_VERIFICATION: Clock, INSPECTED: ClipboardCheck, APPROVED: CheckCircle2, REJECTED: XCircle, CANCELLED: Ban };

/** Demandes d'échange : un compteur par statut (un clic filtre), recherche, puis la liste. */
export default function ExchangesClient({ user }: { user: CurrentUser }) {
  const router = useRouter();
  const seller = hasRole(user.roles, "MERCHANT");
  const { data, error, reload } = useLoad(() => exchanges.list(), { every: 10000 });
  const [status, setStatus] = useState<ExchangeStatus | "ALL">("ALL");
  const [query, setQuery] = useState("");
  const [creating, setCreating] = useState(false);
  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    return (data ?? []).filter((e) => (status === "ALL" || e.status === status) && (!q || [String(e.id), e.orderId, e.returnedSku, e.requestedBy].some((v) => v?.toLowerCase().includes(q))));
  }, [data, status, query]);
  const known = useProducts(visible.map((e) => e.productId));
  const root = useEnter<HTMLDivElement>();
  const create = (
    <button type="button" onClick={() => setCreating(true)} className="df-btn is--primary">
      <Plus className="df-btn__icon" /> Demander un échange
    </button>
  );

  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader
        icon={RefreshCcw}
        title="Échanges"
        description="Mauvaise taille ou article abîmé ? L'article est contrôlé au retour, puis remplacé."
        actions={can.create(user.roles) ? create : undefined}
      />
      <div className="df-stats">
        {STATUSES.map((s) => (
          <StatCard
            key={s}
            label={STATUS_META[s].label}
            value={data && data.filter((e) => e.status === s).length}
            icon={ICON[s]}
            color={STATUS_META[s].color}
            active={status === s}
            onClick={() => setStatus(status === s ? "ALL" : s)}
          />
        ))}
      </div>
      {error && <ErrorBanner message={error} onRetry={reload} />}
      <section className="flex flex-col gap-4">
        <div className="df-toolbar">
          <SearchInput value={query} onChange={setQuery} placeholder="Commande, article, demandeur" />
          <Live />
        </div>
        <div className="df-card overflow-hidden">
          {data && visible.length === 0 ? (
            <EmptyState
              icon={RefreshCcw}
              title={data.length ? "Aucune demande ne correspond" : "Aucune demande d'échange"}
              hint={data.length ? "Changez la recherche ou le statut." : "Quand un client veut changer un article livré, la demande apparaît ici."}
              action={!data.length && can.create(user.roles) ? create : undefined}
            />
          ) : (
            <div className="overflow-x-auto">
              <table className="df-table">
                <thead>
                  <tr>
                    <th>Demande</th>
                    <th>Article retourné</th>
                    <th>Raison</th>
                    <th>Statut</th>
                    {!seller && <th>Vendeur</th>}
                    <th>Ouverte</th>
                  </tr>
                </thead>
                <tbody>
                  {!data && !error && <TableSkeleton columns={seller ? 5 : 6} />}
                  {visible.map((e) => (
                    <tr key={e.id} {...rowLink(() => router.push(`/exchanges/${e.id}`))}>
                      <td>
                        <b>#{e.id}</b>
                        <p className="df-small">Commande #{e.orderId}</p>
                      </td>
                      <td data-label="Article retourné" className="max-w-[18rem]">
                        <ItemName product={known.get(e.productId)} sku={e.returnedSku} fallback={e.productId} />
                      </td>
                      <td data-label="Raison">{REASON_LABEL[e.reason]}</td>
                      <td data-label="Statut">
                        <ExchangeStatusBadge status={e.status} />
                      </td>
                      {!seller && (
                        <td data-label="Vendeur">
                          <PersonName id={e.merchantId} />
                        </td>
                      )}
                      <td data-label="Ouverte" className="text-[var(--df-muted)]">{timeAgo(e.createdAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </section>
      {creating && <CreateExchangeDialog user={user} onClose={() => setCreating(false)} onCreated={(e) => router.push(`/exchanges/${e.id}`)} />}
    </div>
  );
}
