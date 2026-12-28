"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import { PackageOpen, Plus } from "lucide-react";
import { RollLabel, useEnter, useFlipPill } from "@/components/m2/motion";
import { ArrowChip, EmptyState, ErrorBanner, PageHeader, SearchInput, Skeleton, timeAgo } from "@/components/m2/ui";
import { can, exchanges, REASON_LABEL, STATUS_META, STATUSES, type Exchange, type ExchangeStatus } from "@/lib/m6";
import CreateExchangeDialog from "./CreateExchangeDialog";
import { ExchangeStatusBadge, VerificationBadge } from "./ui";

type Filter = ExchangeStatus | "ALL";

/** Liste des demandes d'échange : compteurs par statut, filtre, recherche, création. */
export default function ExchangesClient({ roles }: { roles: string[] }) {
  const router = useRouter();
  const [items, setItems] = useState<Exchange[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [filter, setFilter] = useState<Filter>("ALL");
  const [query, setQuery] = useState("");
  const [creating, setCreating] = useState(false);

  const load = useCallback(async () => {
    try {
      setItems(await exchanges.list());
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

  const counts = useMemo(() => {
    const c = Object.fromEntries(STATUSES.map((s) => [s, 0])) as Record<ExchangeStatus, number>;
    items?.forEach((e) => (c[e.status] += 1));
    return c;
  }, [items]);

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    return (items ?? []).filter(
      (e) =>
        (filter === "ALL" || e.status === filter) &&
        (!q || [e.orderId, e.productId, e.merchantId, e.requestedBy, String(e.id)].some((v) => v.toLowerCase().includes(q)))
    );
  }, [items, filter, query]);

  const root = useEnter<HTMLDivElement>();
  const pills = useFlipPill<HTMLDivElement>([filter, items === null]);

  return (
    <div ref={root} className="flex flex-col gap-[3em]">
      <PageHeader
        eyebrow="M6 · Service après-vente"
        title="Demandes d'échange"
        description="Un client a reçu la mauvaise taille ou un article abîmé : on ouvre une demande, la logistique inspecte le retour, un administrateur décide. Chaque étape est vérifiée par M6 et annoncée sur RabbitMQ."
        actions={
          can.create(roles) ? (
            <button onClick={() => setCreating(true)} className="df-btn is--primary" data-magnetic>
              <Plus className="df-btn__icon" />
              <RollLabel>Nouvelle demande</RollLabel>
            </button>
          ) : undefined
        }
      />

      <div className="grid grid-cols-2 md:grid-cols-5 gap-[0.75em]">
        {STATUSES.map((status) => (
          <button
            key={status}
            data-reveal
            onClick={() => setFilter(filter === status ? "ALL" : status)}
            className="df-card is--link p-[1.25em] flex flex-col gap-[1em] text-left"
            aria-pressed={filter === status}
            style={filter === status ? { outline: `2px solid ${STATUS_META[status].color}` } : undefined}
          >
            <ExchangeStatusBadge status={status} />
            <span className="df-h-l df-mono">{items === null ? "–" : counts[status]}</span>
          </button>
        ))}
      </div>

      {error && <ErrorBanner message={error} onRetry={load} />}

      <div className="flex flex-col gap-[1.25em]">
        <div data-reveal className="flex flex-col lg:flex-row lg:items-end justify-between gap-[1em] pb-[1.25em] border-b border-[var(--df-line)]">
          <div ref={pills} className="df-seg is--light overflow-x-auto" role="tablist" aria-label="Statut">
            <span data-flip-bg className="df-seg__bg" />
            {(["ALL", ...STATUSES] as Filter[]).map((s) => (
              <button
                key={s}
                role="tab"
                aria-selected={filter === s}
                data-flip-item
                data-flip-active={filter === s ? "" : undefined}
                onClick={() => setFilter(s)}
                className="df-seg__item"
              >
                <span className="df-seg__label">
                  {s === "ALL" ? "Toutes" : STATUS_META[s].label}
                  <span className="df-seg__count">{s === "ALL" ? items?.length ?? 0 : counts[s]}</span>
                </span>
              </button>
            ))}
          </div>
          <SearchInput value={query} onChange={setQuery} placeholder="Commande, produit, demandeur…" />
        </div>

        {items === null && !error && <Skeleton className="h-[20em]" />}

        {items !== null && visible.length === 0 && (
          <div className="df-card">
            <EmptyState
              icon={PackageOpen}
              title={items.length === 0 ? "Aucune demande pour l'instant" : "Aucune demande ne correspond"}
              hint={items.length === 0 ? "Ouvrez une demande pour une commande livrée." : "Changez le filtre ou la recherche."}
            />
          </div>
        )}

        {visible.length > 0 && (
          <div data-reveal className="df-card overflow-x-auto">
            <table className="df-table">
              <thead>
                <tr>
                  <th>#</th>
                  <th>Statut</th>
                  <th>Commande</th>
                  <th>Produit</th>
                  <th>Motif</th>
                  <th>Demandeur</th>
                  <th>Ouverte</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {visible.map((e) => (
                  <tr
                    key={e.id}
                    className="is--click"
                    tabIndex={0}
                    onClick={() => router.push(`/exchanges/${e.id}`)}
                    onKeyDown={(ev) => ev.key === "Enter" && router.push(`/exchanges/${e.id}`)}
                  >
                    <td className="df-mono">{e.id}</td>
                    <td>
                      <div className="flex items-center gap-[0.5em]">
                        <ExchangeStatusBadge status={e.status} />
                        {e.orderVerification === "UNVERIFIED" && <VerificationBadge value="UNVERIFIED" />}
                      </div>
                    </td>
                    <td className="df-mono">{e.orderId}</td>
                    <td className="df-mono">
                      {e.productId} <span className="df-small">×{e.quantity}</span>
                    </td>
                    <td>{REASON_LABEL[e.reason]}</td>
                    <td>{e.requestedBy}</td>
                    <td className="df-small">{timeAgo(e.createdAt)}</td>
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
        <CreateExchangeDialog
          onClose={() => setCreating(false)}
          onCreated={(created) => {
            setCreating(false);
            router.push(`/exchanges/${created.id}`);
          }}
        />
      )}
    </div>
  );
}
