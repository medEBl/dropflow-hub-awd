"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { PackageSearch } from "lucide-react";
import { RollLabel, useEnter } from "@/components/m2/motion";
import { EmptyState, PageHeader, SearchInput, Skeleton, timeAgo, Toast, type ToastMsg } from "@/components/m2/ui";
import { ACTION_LABEL, can, INCIDENTS, logistics, nextAction, PIPELINE, STATUS_META, type Parcel, type ParcelStatus } from "@/lib/m4";
import ActionDialog from "./ActionDialog";
import { ItemLine, LoadError, Pager, ParcelStatusBadge, tnd } from "./ui";

const PAGE_SIZE = 20;
type Filter = "ALL" | "INCIDENTS" | ParcelStatus;

const STOPS: { id: Filter; label: string; color: string; statuses: ParcelStatus[] }[] = [
  ...PIPELINE.map((s) => ({ id: s, label: STATUS_META[s].label, color: STATUS_META[s].color, statuses: [s] })),
  { id: "INCIDENTS", label: "Incidents", color: "var(--df-coral)", statuses: INCIDENTS },
];

/** Tous les colis : le parcours en haut (compte par étape, un clic filtre), puis la liste avec la prochaine action. */
export default function LogisticsClient({ roles }: { roles: string[] }) {
  const router = useRouter();
  const [items, setItems] = useState<Parcel[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [filter, setFilter] = useState<Filter>("ALL");
  const [query, setQuery] = useState("");
  const [page, setPage] = useState(1);
  const [acting, setActing] = useState<Parcel | null>(null);
  const [toast, setToast] = useState<ToastMsg>(null);
  const closeToast = useCallback(() => setToast(null), []);

  const load = useCallback(async () => {
    try {
      setItems(await logistics.parcels());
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
    const statuses = STOPS.find((s) => s.id === filter)?.statuses;
    const q = query.trim().toLowerCase();
    return (items ?? []).filter((p) => {
      if (statuses && !statuses.includes(p.status)) return false;
      if (!q) return true;
      return [p.id, p.orderId, p.trackingNumber, p.merchantId, p.carrierName, ...p.items.flatMap((i) => [i.sku, i.productId])].some((v) => v != null && String(v).toLowerCase().includes(q));
    });
  }, [items, filter, query]);

  const pages = Math.max(1, Math.ceil(visible.length / PAGE_SIZE));
  const current = Math.min(page, pages);
  const shown = visible.slice((current - 1) * PAGE_SIZE, current * PAGE_SIZE);
  useEffect(() => setPage(1), [filter, query]);

  const carriers = useMemo(() => Array.from(new Set((items ?? []).flatMap((p) => (p.carrierName ? [p.carrierName] : [])))), [items]);
  const canAct = can.act(roles);
  const columns = canAct ? 8 : 7;
  const root = useEnter<HTMLDivElement>();
  const action = acting ? nextAction(acting.status) : null;

  return (
    <div ref={root} className="flex flex-col gap-[2.5em]">
      <PageHeader
        title="Logistique"
        description={
          can.allMerchants(roles)
            ? "Chaque commande confirmée devient un colis : collecte chez le fournisseur, emballage, expédition, livraison."
            : "Suivez vos colis, de la collecte chez le fournisseur jusqu'à la livraison au client."
        }
      />

      {error && <LoadError message={error} onRetry={load} />}

      <div data-reveal className="df-card m4-line" role="group" aria-label="Filtrer par étape">
        {STOPS.map((stop) => (
          <button
            key={stop.id}
            type="button"
            className="m4-stop"
            style={{ ["--c" as string]: stop.color }}
            aria-pressed={filter === stop.id}
            onClick={() => setFilter((f) => (f === stop.id ? "ALL" : stop.id))}
          >
            <span className="m4-stop__count">{items ? items.filter((p) => stop.statuses.includes(p.status)).length : "–"}</span>
            <span className="m4-stop__label">{stop.label}</span>
          </button>
        ))}
      </div>

      <section className="flex flex-col gap-[1em]" aria-label="Liste des colis">
        <div className="flex flex-wrap items-center justify-between gap-[0.75em]">
          <SearchInput value={query} onChange={setQuery} placeholder="Suivi, commande, SKU…" />
          {filter !== "ALL" && (
            <button type="button" className="df-textlink !text-[0.875em]" onClick={() => setFilter("ALL")}>
              Voir tous les colis
            </button>
          )}
        </div>

        <div className="df-card overflow-hidden">
          <div className="overflow-x-auto">
            <table className="df-table">
              <thead>
                <tr>
                  <th scope="col">Colis</th>
                  <th scope="col">Statut</th>
                  <th scope="col">Origine</th>
                  <th scope="col">Produits</th>
                  <th scope="col">Transporteur</th>
                  <th scope="col">À encaisser</th>
                  <th scope="col">Créé</th>
                  {canAct && <th scope="col">Prochaine étape</th>}
                </tr>
              </thead>
              <tbody>
                {items === null &&
                  !error &&
                  Array.from({ length: 5 }).map((_, i) => (
                    <tr key={i}>
                      <td colSpan={columns}>
                        <Skeleton className="h-[1.25em]" />
                      </td>
                    </tr>
                  ))}

                {items !== null && shown.length === 0 && (
                  <tr>
                    <td colSpan={columns} className="!whitespace-normal">
                      <EmptyState
                        icon={PackageSearch}
                        title={items.length === 0 ? "Aucun colis pour l'instant" : "Aucun colis ne correspond"}
                        hint={
                          items.length === 0
                            ? "Un colis est créé dès qu'une commande est confirmée au call center ou qu'un échange est approuvé."
                            : "Changez la recherche ou l'étape choisie."
                        }
                      />
                    </td>
                  </tr>
                )}

                {shown.map((p) => {
                  const next = nextAction(p.status);
                  return (
                    <tr key={p.id} className="is--click" onClick={() => router.push(`/logistics/${p.id}`)}>
                      <td>
                        <Link href={`/logistics/${p.id}`} className="m4-idlink df-mono" onClick={(e) => e.stopPropagation()}>
                          #{p.id}
                        </Link>
                        {p.trackingNumber && <div className="df-small df-mono">{p.trackingNumber}</div>}
                      </td>
                      <td>
                        <ParcelStatusBadge status={p.status} />
                      </td>
                      <td>
                        <div>{p.type === "ORDER" ? `Commande #${p.orderId}` : `Échange #${p.exchangeId}`}</div>
                        <div className="df-small df-mono">{p.merchantId}</div>
                      </td>
                      <td>
                        <ItemLine item={p.items[0]} />
                        {p.items.length > 1 && (
                          <div className="df-small">
                            + {p.items.length - 1} autre{p.items.length > 2 ? "s" : ""} produit{p.items.length > 2 ? "s" : ""}
                          </div>
                        )}
                      </td>
                      <td>{p.carrierName ?? "—"}</td>
                      <td className="df-mono">{p.type === "ORDER" ? tnd(p.codAmount) : "—"}</td>
                      <td className="df-small">{timeAgo(p.createdAt)}</td>
                      {canAct && (
                        <td>
                          {next ? (
                            <button
                              type="button"
                              className="df-btn is--ghost is--small"
                              aria-label={`${ACTION_LABEL[next]} le colis #${p.id}`}
                              onClick={(e) => {
                                e.stopPropagation();
                                setActing(p);
                              }}
                            >
                              <RollLabel>{ACTION_LABEL[next]}</RollLabel>
                            </button>
                          ) : (
                            <span className="df-small">Terminé</span>
                          )}
                        </td>
                      )}
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          <Pager page={current} pages={pages} total={visible.length} onPage={setPage} />
        </div>
      </section>

      {acting && action && (
        <ActionDialog
          parcel={acting}
          action={action}
          carriers={carriers}
          onClose={() => setActing(null)}
          onDone={(text) => {
            setActing(null);
            setToast({ kind: "success", text });
            load();
          }}
          onStale={(text) => {
            setActing(null);
            setToast({ kind: "error", text });
            load();
          }}
        />
      )}
      <Toast toast={toast} onClose={closeToast} />
    </div>
  );
}
