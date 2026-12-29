"use client";

import { useEffect, useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import { AlertTriangle, ArrowRight, Boxes, PackageCheck, PackageOpen, PackageSearch, Truck, Warehouse } from "lucide-react";
import { ItemName, useProducts } from "@/components/m1/catalog";
import LiveFlow from "@/components/ui/LiveFlow";
import { useLoad } from "@/components/ui/hooks";
import { EmptyState, ErrorBanner, Live, PageHeader, Pager, plural, rowLink, SearchInput, Segments, TableSkeleton, timeAgo, tnd, Toast, type ToastMsg } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { ACTION_LABEL, can, INCIDENTS, logistics, nextAction, PIPELINE, STATUS_META, type Parcel, type ParcelStatus } from "@/lib/m4";
import type { CurrentUser } from "@/lib/roles";
import ActionDialog from "./ActionDialog";
import { origin, ParcelStatusBadge } from "./ui";

const PAGE_SIZE = 20;
const ICON: Record<string, typeof Truck> = { TO_COLLECT: Warehouse, COLLECTED: PackageOpen, PACKED: Boxes, IN_TRANSIT: Truck, DELIVERED: PackageCheck };
type Filter = "ALL" | "INCIDENTS" | ParcelStatus;
const FILTERS: Filter[] = ["ALL", ...PIPELINE, "INCIDENTS"];
const inFilter = (p: Parcel, f: Filter) => f === "ALL" || (f === "INCIDENTS" ? INCIDENTS.includes(p.status) : p.status === f);

/** Tous les colis : le parcours en direct, puis la liste avec la prochaine étape à faire. */
export default function LogisticsClient({ user }: { user: CurrentUser }) {
  const router = useRouter();
  const canAct = can.act(user.roles);
  const { data, error, reload } = useLoad(logistics.parcels, { every: 10000 });
  const [filter, setFilter] = useState<Filter>("ALL");
  const [query, setQuery] = useState("");
  const [page, setPage] = useState(1);
  const [acting, setActing] = useState<Parcel | null>(null);
  const [toast, setToast] = useState<ToastMsg>(null);
  const root = useEnter<HTMLDivElement>();
  useEffect(() => setPage(1), [filter, query]);

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    return (data ?? [])
      .filter((p) => inFilter(p, filter) && (!q || [String(p.id), String(p.orderId ?? ""), p.trackingNumber, p.carrierName, ...p.items.map((i) => i.sku)].some((v) => v?.toLowerCase().includes(q))))
      .sort((a, b) => b.id - a.id);
  }, [data, filter, query]);
  const pages = Math.max(1, Math.ceil(visible.length / PAGE_SIZE));
  const current = Math.min(page, pages);
  const shown = visible.slice((current - 1) * PAGE_SIZE, current * PAGE_SIZE);
  const known = useProducts(shown.map((p) => p.items[0]?.productId));
  const carriers = useMemo(() => Array.from(new Set((data ?? []).flatMap((p) => p.carrierName ?? []))), [data]);
  const count = (f: Filter) => data && data.filter((p) => inFilter(p, f)).length;
  const incidents = count("INCIDENTS");
  const action = acting && nextAction(acting.status);
  const finish = (kind: "success" | "error") => (text: string) => {
    setActing(null);
    setToast({ kind, text });
    reload();
  };

  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader
        icon={Truck}
        title={can.allMerchants(user.roles) ? "Livraisons" : "Mes livraisons"}
        description={canAct ? "Collectez chez le fournisseur, emballez, expédiez, livrez." : "Suivez chaque colis, du fournisseur jusqu'au client."}
        actions={<Live />}
      />
      {error && <ErrorBanner message={error} onRetry={reload} />}
      <section data-reveal className="df-card p-6">
        <LiveFlow label="Parcours des colis" stops={PIPELINE.map((s) => ({ label: STATUS_META[s].label, icon: ICON[s], count: count(s), color: STATUS_META[s].color }))} />
      </section>
      {!!incidents && filter !== "INCIDENTS" && (
        <button type="button" className="df-note is--warn text-left items-center w-full" onClick={() => setFilter("INCIDENTS")}>
          <AlertTriangle />
          <span className="flex-1">
            <b>{plural(incidents, "colis a un problème", "colis ont un problème")}.</b> Livraison échouée ou produit indisponible.
          </span>
          <ArrowRight className="!text-current" />
        </button>
      )}
      <section className="flex flex-col gap-4">
        <div className="df-toolbar">
          <SearchInput value={query} onChange={setQuery} placeholder="N° de suivi, commande, article" />
          <Segments
            label="Étape"
            value={filter}
            onChange={setFilter}
            options={FILTERS.map((f) => ({ id: f, label: f === "ALL" ? "Tous" : f === "INCIDENTS" ? "Problèmes" : STATUS_META[f].label, count: count(f) ?? undefined }))}
          />
        </div>
        <div className="df-card overflow-hidden">
          {data && visible.length === 0 ? (
            <EmptyState
              icon={PackageSearch}
              title={data.length ? "Aucun colis ne correspond" : "Aucun colis pour l'instant"}
              hint={data.length ? "Changez la recherche ou l'étape." : "Un colis est créé dès qu'une commande est confirmée."}
            />
          ) : (
            <div className="overflow-x-auto">
              <table className="df-table">
                <thead>
                  <tr>
                    <th>Colis</th>
                    <th>Contenu</th>
                    <th>Statut</th>
                    <th>Transporteur</th>
                    <th>À encaisser</th>
                    {canAct && <th>Prochaine étape</th>}
                  </tr>
                </thead>
                <tbody>
                  {!data && !error && <TableSkeleton columns={canAct ? 6 : 5} />}
                  {shown.map((p) => {
                    const next = nextAction(p.status);
                    const first = p.items[0];
                    return (
                      <tr key={p.id} {...rowLink(() => router.push(`/logistics/${p.id}`))}>
                        <td>
                          <b>#{p.id}</b>
                          <p className="df-small">
                            {origin(p)}, {timeAgo(p.createdAt)}
                          </p>
                        </td>
                        <td data-label="Contenu" className="max-w-[18rem]">
                          {first ? <ItemName product={known.get(first.productId ?? "")} sku={first.sku} fallback={first.productId} /> : "—"}
                          {p.items.length > 1 && <p className="df-small mt-1">et {plural(p.items.length - 1, "autre article", "autres articles")}</p>}
                        </td>
                        <td data-label="Statut">
                          <ParcelStatusBadge status={p.status} />
                        </td>
                        <td data-label="Transporteur">
                          {p.carrierName ?? "—"}
                          {p.trackingNumber && <p className="df-small">{p.trackingNumber}</p>}
                        </td>
                        <td data-label="À encaisser" className="font-bold">{p.type === "ORDER" ? tnd(p.codAmount) : "Rien"}</td>
                        {canAct && (
                          <td data-label="Prochaine étape">
                            {next ? (
                              <button
                                type="button"
                                className="df-btn is--small"
                                aria-label={`${ACTION_LABEL[next]} le colis ${p.id}`}
                                onClick={(e) => {
                                  e.stopPropagation();
                                  setActing(p);
                                }}
                              >
                                {ACTION_LABEL[next]}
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
          )}
          {pages > 1 && <Pager page={current} pages={pages} total={`${visible.length} colis`} onPage={setPage} />}
        </div>
      </section>
      {acting && action && <ActionDialog parcel={acting} action={action} carriers={carriers} onClose={() => setActing(null)} onDone={finish("success")} onStale={finish("error")} />}
      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}
