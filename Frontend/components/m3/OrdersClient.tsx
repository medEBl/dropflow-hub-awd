"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { ArrowDown, ArrowUp, ReceiptText, Plus, Search, SlidersHorizontal, X } from "lucide-react";
import { RollLabel, useEnter } from "@/components/m2/motion";
import { ArrowChip, EmptyState, ErrorBanner, PageHeader, Skeleton, timeAgo } from "@/components/m2/ui";
import { can, orders, STATUS_META, STATUSES, type Order, type OrderStatus } from "@/lib/m3";
import CreateOrderDialog from "./CreateOrderDialog";
import { Field, OrderStatusBadge, Pager, tnd } from "./ui";

const PAGE_SIZE = 20;
type SortKey = "createdAt" | "totalAmount";

/**
 * Liste des commandes (modèle « List / Index ») : recherche, un seul bouton Filtres (statut, marchand)
 * avec pastilles retirables, tableau encadré trié par date, pagination, création.
 */
/** ownMerchantId : rempli pour un marchand seul (M3 ne lui renvoie que ses commandes) ; absent pour le personnel. */
export default function OrdersClient({ roles, ownMerchantId }: { roles: string[]; ownMerchantId?: string }) {
  const router = useRouter();
  const [items, setItems] = useState<Order[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [query, setQuery] = useState("");
  const [status, setStatus] = useState<OrderStatus | "ALL">("ALL");
  const [merchant, setMerchant] = useState("");
  const [filtersOpen, setFiltersOpen] = useState(false);
  const [sort, setSort] = useState<{ key: SortKey; desc: boolean }>({ key: "createdAt", desc: true });
  const [page, setPage] = useState(1);
  const [creating, setCreating] = useState(false);
  const search = useRef<HTMLInputElement>(null);

  const load = useCallback(async () => {
    try {
      setItems(await orders.list());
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

  // « / » place le curseur dans la recherche (sauf pendant une saisie)
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const typing = e.target instanceof HTMLElement && ["INPUT", "TEXTAREA", "SELECT"].includes(e.target.tagName);
      if (e.key === "/" && !typing) {
        e.preventDefault();
        search.current?.focus();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  const counts = useMemo(() => {
    const c = Object.fromEntries(STATUSES.map((s) => [s, 0])) as Record<OrderStatus, number>;
    items?.forEach((o) => (c[o.status] += 1));
    return c;
  }, [items]);

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    const m = merchant.trim().toLowerCase();
    const rows = (items ?? []).filter((o) => {
      if (status !== "ALL" && o.status !== status) return false;
      if (m && !o.merchantId.toLowerCase().includes(m)) return false;
      if (!q) return true;
      const haystack = [
        String(o.id),
        o.externalId,
        o.merchantId,
        o.customer?.fullName ?? "",
        o.customer?.phone ?? "",
        ...o.items.flatMap((i) => [i.productId, i.variantSku ?? ""]),
      ];
      return haystack.some((v) => v.toLowerCase().includes(q));
    });
    const value = (o: Order) => (sort.key === "createdAt" ? new Date(o.createdAt).getTime() : o.totalAmount);
    return rows.sort((a, b) => (sort.desc ? value(b) - value(a) : value(a) - value(b)));
  }, [items, query, status, merchant, sort]);

  const pages = Math.max(1, Math.ceil(visible.length / PAGE_SIZE));
  const current = Math.min(page, pages);
  const shown = visible.slice((current - 1) * PAGE_SIZE, current * PAGE_SIZE);
  useEffect(() => setPage(1), [query, status, merchant]);

  const activeFilters = (status !== "ALL" ? 1 : 0) + (merchant.trim() ? 1 : 0);
  const toggleSort = (key: SortKey) => setSort((s) => (s.key === key ? { key, desc: !s.desc } : { key, desc: true }));
  const open = (id: number) => router.push(`/orders/${id}`);
  const root = useEnter<HTMLDivElement>();

  return (
    <div ref={root} className="flex flex-col gap-[2.5em]">
      <PageHeader
        eyebrow="M3 · Commandes & Call center"
        title="Commandes"
        description="Toutes les commandes reçues : importées des boutiques par M2 ou saisies à la main, puis confirmées par téléphone avant la livraison."
        actions={
          can.create(roles) ? (
            <button onClick={() => setCreating(true)} className="df-btn is--primary" data-magnetic>
              <Plus className="df-btn__icon" />
              <RollLabel>Nouvelle commande</RollLabel>
            </button>
          ) : undefined
        }
      />

      {error && <ErrorBanner message={error} onRetry={load} />}

      <section className="flex flex-col gap-[1em]" aria-label="Liste des commandes">
        {/* Barre d'outils : recherche + un seul bouton Filtres */}
        <div className="flex flex-col sm:flex-row sm:items-end gap-[0.75em]">
          <div className="flex flex-col gap-[0.5em] w-full sm:w-[24em]">
            <label htmlFor="m3-search" className="df-label !mb-0">
              Rechercher <span className="normal-case tracking-normal">(touche /)</span>
            </label>
            <div className="relative">
              <Search className="absolute left-[0.875em] top-1/2 -translate-y-1/2 w-[1em] h-[1em] text-[var(--df-muted)] pointer-events-none" />
              <input
                id="m3-search"
                ref={search}
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="N°, client, téléphone, produit, SKU…"
                className="df-input is--search"
              />
              {query && (
                <button onClick={() => setQuery("")} className="absolute right-[0.5em] top-1/2 -translate-y-1/2 p-[0.25em] text-[var(--df-muted)] hover:text-[var(--df-text)]" aria-label="Effacer la recherche">
                  <X className="w-[0.875em] h-[0.875em]" />
                </button>
              )}
            </div>
          </div>
          <button
            type="button"
            onClick={() => setFiltersOpen((o) => !o)}
            aria-expanded={filtersOpen}
            aria-controls="m3-filters"
            className="df-btn is--ghost h-[2.75em]"
          >
            <SlidersHorizontal className="df-btn__icon" />
            <RollLabel>Filtres</RollLabel>
            {activeFilters > 0 && <span className="m3-badge">{activeFilters}</span>}
          </button>
        </div>

        {filtersOpen && (
          <div id="m3-filters" className="df-card m3-filters">
            <Field label="Statut" id="m3-filter-status">
              <select id="m3-filter-status" value={status} onChange={(e) => setStatus(e.target.value as OrderStatus | "ALL")} className="df-input m3-select">
                <option value="ALL">Tous les statuts ({items?.length ?? 0})</option>
                {STATUSES.map((s) => (
                  <option key={s} value={s}>
                    {STATUS_META[s].label} ({counts[s]})
                  </option>
                ))}
              </select>
            </Field>
            <Field label="Marchand" id="m3-filter-merchant">
              <input id="m3-filter-merchant" value={merchant} onChange={(e) => setMerchant(e.target.value)} placeholder="mrc_007" className="df-input df-mono" />
            </Field>
          </div>
        )}

        {activeFilters > 0 && (
          <div className="flex flex-wrap items-center gap-[0.5em]">
            {status !== "ALL" && (
              <span className="m3-chip">
                Statut : {STATUS_META[status].label}
                <button type="button" onClick={() => setStatus("ALL")} aria-label="Retirer le filtre statut">
                  <X className="w-[0.75em] h-[0.75em]" />
                </button>
              </span>
            )}
            {merchant.trim() && (
              <span className="m3-chip">
                Marchand : <span className="df-mono">{merchant.trim()}</span>
                <button type="button" onClick={() => setMerchant("")} aria-label="Retirer le filtre marchand">
                  <X className="w-[0.75em] h-[0.75em]" />
                </button>
              </span>
            )}
            <button
              type="button"
              className="df-textlink !text-[0.8125em]"
              onClick={() => {
                setStatus("ALL");
                setMerchant("");
              }}
            >
              Tout effacer
            </button>
          </div>
        )}

        {/* Tableau toujours encadré : chargement et liste vide restent dans le cadre */}
        <div className="df-card m3-list overflow-hidden">
          <div className="overflow-x-auto">
            <table className="df-table">
              <thead>
                <tr>
                  <th scope="col">Commande</th>
                  <th scope="col">Statut</th>
                  <th scope="col">Client</th>
                  <th scope="col">Marchand</th>
                  <th scope="col">Articles</th>
                  <th scope="col" aria-sort={sort.key === "totalAmount" ? (sort.desc ? "descending" : "ascending") : "none"}>
                    <button type="button" className="m3-sort" aria-pressed={sort.key === "totalAmount"} onClick={() => toggleSort("totalAmount")}>
                      Total {sort.key === "totalAmount" && (sort.desc ? <ArrowDown className="w-[1.2em] h-[1.2em]" /> : <ArrowUp className="w-[1.2em] h-[1.2em]" />)}
                    </button>
                  </th>
                  <th scope="col">Agent</th>
                  <th scope="col" aria-sort={sort.key === "createdAt" ? (sort.desc ? "descending" : "ascending") : "none"}>
                    <button type="button" className="m3-sort" aria-pressed={sort.key === "createdAt"} onClick={() => toggleSort("createdAt")}>
                      Reçue {sort.key === "createdAt" && (sort.desc ? <ArrowDown className="w-[1.2em] h-[1.2em]" /> : <ArrowUp className="w-[1.2em] h-[1.2em]" />)}
                    </button>
                  </th>
                  <th scope="col">
                    <span className="sr-only">Ouvrir</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {items === null && !error &&
                  Array.from({ length: 5 }).map((_, i) => (
                    <tr key={`sk-${i}`}>
                      <td colSpan={9}>
                        <Skeleton className="h-[1.25em]" />
                      </td>
                    </tr>
                  ))}

                {items !== null && shown.length === 0 && (
                  <tr>
                    <td colSpan={9} className="!whitespace-normal">
                      <EmptyState
                        icon={ReceiptText}
                        title={items.length === 0 ? "Aucune commande pour l'instant" : "Aucune commande ne correspond"}
                        hint={
                          items.length === 0
                            ? "Les commandes arrivent quand M2 importe une boutique, ou quand on en saisit une."
                            : "Changez la recherche ou retirez un filtre."
                        }
                        action={
                          items.length === 0 && can.create(roles) ? (
                            <button onClick={() => setCreating(true)} className="df-btn is--primary is--small">
                              <Plus className="df-btn__icon" />
                              <RollLabel>Saisir une commande</RollLabel>
                            </button>
                          ) : undefined
                        }
                      />
                    </td>
                  </tr>
                )}

                {shown.map((o) => (
                  <tr
                    key={o.id}
                    className="is--click"
                    tabIndex={0}
                    onClick={() => open(o.id)}
                    onKeyDown={(ev) => ev.key === "Enter" && open(o.id)}
                  >
                    <td>
                      <Link href={`/orders/${o.id}`} className="m3-idlink df-mono" onClick={(e) => e.stopPropagation()}>
                        #{o.id}
                      </Link>
                      <div className="df-small df-mono">{o.source}</div>
                    </td>
                    <td>
                      <OrderStatusBadge status={o.status} />
                    </td>
                    <td>
                      <div>{o.customer?.fullName ?? "—"}</div>
                      <div className="df-small df-mono">{o.customer?.phone}</div>
                    </td>
                    <td className="df-mono">{o.merchantId}</td>
                    <td>
                      <span className="df-mono">{o.items.reduce((n, i) => n + i.quantity, 0)}</span>
                      <span className="df-small">
                        {" "}
                        pièce{o.items.reduce((n, i) => n + i.quantity, 0) > 1 ? "s" : ""} · {o.items.length} réf.
                      </span>
                    </td>
                    <td className="df-mono">{tnd(o.totalAmount)}</td>
                    <td className="df-small">{o.assignedAgentId ?? "—"}</td>
                    <td className="df-small">{timeAgo(o.createdAt)}</td>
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
          <Pager page={current} pages={pages} total={visible.length} onPage={setPage} />
        </div>
      </section>

      {creating && (
        <CreateOrderDialog
          ownMerchantId={ownMerchantId}
          onClose={() => setCreating(false)}
          onCreated={(created) => {
            setCreating(false);
            router.push(`/orders/${created.id}`);
          }}
        />
      )}
    </div>
  );
}
