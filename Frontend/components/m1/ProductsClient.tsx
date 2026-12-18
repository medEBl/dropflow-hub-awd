"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import { ChevronLeft, ChevronRight, PackageOpen, Plus } from "lucide-react";
import { RollLabel, useEnter, useFlipPill } from "@/components/m2/motion";
import { ArrowChip, EmptyState, ErrorBanner, PageHeader, SearchInput, Skeleton, timeAgo } from "@/components/m2/ui";
import {
  can,
  priceRange,
  productStockLevel,
  products,
  STATUS_META,
  totalAvailable,
  type Page,
  type Product,
  type ProductStatus,
} from "@/lib/m1";
import { PublishProductDialog } from "./Dialogs";
import { Attrs, ProductImage, ProductStatusBadge, StockBadge } from "./ui";

const PAGE_SIZE = 12;
const SEGMENTS: ProductStatus[] = ["ACTIVE", "DRAFT", "ARCHIVED"];

/** Catalogue : filtres (statut, recherche, catégorie, en stock), indicateurs de stock, pagination, publication. */
export default function ProductsClient({ roles, userId }: { roles: string[]; userId?: string }) {
  const router = useRouter();
  const manage = can.manage(roles);
  const admin = can.isAdmin(roles);
  const seeStock = can.seeStock(roles);

  const [data, setData] = useState<Page<Product> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [status, setStatus] = useState<ProductStatus>("ACTIVE");
  const [query, setQuery] = useState("");
  const [debounced, setDebounced] = useState("");
  const [category, setCategory] = useState("");
  const [inStock, setInStock] = useState(false);
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const [categories, setCategories] = useState<string[]>([]);

  useEffect(() => {
    const t = setTimeout(() => setDebounced(query.trim()), 300);
    return () => clearTimeout(t);
  }, [query]);

  // Tout changement de filtre ramène à la première page.
  useEffect(() => setPage(0), [status, debounced, category, inStock]);

  const load = useCallback(async () => {
    // Les brouillons et archives ne sont visibles que de leur fournisseur (avec son identifiant) et de l'ADMIN.
    if (status !== "ACTIVE" && !admin && !userId) {
      setData({ content: [], page: 0, size: PAGE_SIZE, totalElements: 0, totalPages: 0 });
      setError("Identifiant fournisseur introuvable dans votre jeton : reconnectez-vous pour voir vos brouillons.");
      return;
    }
    try {
      const result = await products.list({
        page,
        size: PAGE_SIZE,
        q: debounced || undefined,
        status: status === "ACTIVE" ? undefined : status,
        supplierId: status !== "ACTIVE" && !admin ? userId : undefined,
        category: category || undefined,
        inStock: inStock || undefined,
      });
      setData(result);
      setError(null);
      setCategories((known) => Array.from(new Set([...known, ...result.content.map((p) => p.category).filter((c): c is string => !!c)])).sort());
    } catch (e) {
      setError(e instanceof Error ? e.message : "Erreur inattendue");
    }
  }, [page, debounced, status, category, inStock, admin, userId]);

  useEffect(() => {
    setData(null);
    load();
  }, [load]);

  // Rafraîchissement discret : les réservations et déductions des autres services font bouger le stock.
  useEffect(() => {
    const timer = setInterval(load, 15000);
    return () => clearInterval(timer);
  }, [load]);

  const stats = useMemo(() => {
    const items = data?.content ?? [];
    return {
      units: items.reduce((sum, p) => sum + totalAvailable(p), 0),
      low: items.filter((p) => productStockLevel(p) === "low").length,
      out: items.filter((p) => productStockLevel(p) === "out").length,
    };
  }, [data]);

  const root = useEnter<HTMLDivElement>();
  const pills = useFlipPill<HTMLDivElement>([status, data === null]);
  const items = data?.content ?? [];

  return (
    <div ref={root} className="flex flex-col gap-[3em]">
      <PageHeader
        eyebrow="M1 · Produits & Stock"
        title="Catalogue produits"
        description="Les fournisseurs publient leurs produits avec un prix de gros et un stock par variante (SKU). Les marchands consultent le catalogue et réservent du stock partagé ; chaque mouvement est journalisé et le stock bas déclenche une alerte sur RabbitMQ."
        actions={
          manage ? (
            <button onClick={() => setCreating(true)} className="df-btn is--primary" data-magnetic>
              <Plus className="df-btn__icon" />
              <RollLabel>Publier un produit</RollLabel>
            </button>
          ) : undefined
        }
      />

      <div className="grid grid-cols-2 md:grid-cols-4 gap-[0.75em]">
        <div data-reveal className="df-card p-[1.25em] m1-stat">
          <span className="df-eyebrow">{STATUS_META[status].label === "Actif" ? "Produits actifs" : `Produits · ${STATUS_META[status].label.toLowerCase()}s`}</span>
          <span className="df-h-l df-mono">{data === null ? "–" : data.totalElements}</span>
        </div>
        <div data-reveal className="df-card p-[1.25em] m1-stat">
          <span className="df-eyebrow">Unités disponibles</span>
          <span className="df-h-l df-mono">{data === null ? "–" : stats.units}</span>
        </div>
        <div data-reveal className="df-card p-[1.25em] m1-stat">
          <span className="df-eyebrow">Stock bas</span>
          <span className="df-h-l df-mono" style={stats.low > 0 ? { color: "var(--df-amber)" } : undefined}>
            {data === null ? "–" : seeStock || stats.low > 0 ? stats.low : "—"}
          </span>
        </div>
        <div data-reveal className="df-card p-[1.25em] m1-stat">
          <span className="df-eyebrow">En rupture</span>
          <span className="df-h-l df-mono" style={stats.out > 0 ? { color: "var(--df-coral)" } : undefined}>
            {data === null ? "–" : stats.out}
          </span>
        </div>
      </div>
      <p className="df-small -mt-[2em]">Indicateurs calculés sur la page affichée.</p>

      {error && <ErrorBanner message={error} onRetry={load} />}

      <div className="flex flex-col gap-[1.25em]">
        <div data-reveal className="flex flex-col lg:flex-row lg:items-end justify-between gap-[1em] pb-[1.25em] border-b border-[var(--df-line)]">
          {manage ? (
            <div ref={pills} className="df-seg is--light overflow-x-auto" role="tablist" aria-label="Statut">
              <span data-flip-bg className="df-seg__bg" />
              {SEGMENTS.map((s) => (
                <button
                  key={s}
                  role="tab"
                  aria-selected={status === s}
                  data-flip-item
                  data-flip-active={status === s ? "" : undefined}
                  onClick={() => setStatus(s)}
                  className="df-seg__item"
                >
                  <span className="df-seg__label">{STATUS_META[s].label === "Actif" ? "Actifs" : STATUS_META[s].label + "s"}</span>
                </button>
              ))}
            </div>
          ) : (
            <span className="df-small">Seuls les produits actifs sont proposés aux marchands.</span>
          )}
          <div className="flex flex-col sm:flex-row sm:items-center gap-[0.75em]">
            <select value={category} onChange={(e) => setCategory(e.target.value)} className="df-input m1-select sm:w-[12em]" aria-label="Catégorie">
              <option value="">Toutes catégories</option>
              {categories.map((c) => (
                <option key={c} value={c}>
                  {c}
                </option>
              ))}
            </select>
            <label className="m1-check whitespace-nowrap">
              <input type="checkbox" checked={inStock} onChange={(e) => setInStock(e.target.checked)} />
              En stock
            </label>
            <SearchInput value={query} onChange={setQuery} placeholder="Nom, marque ou SKU…" />
          </div>
        </div>

        {data === null && !error && <Skeleton className="h-[20em]" />}

        {data !== null && items.length === 0 && (
          <div className="df-card">
            <EmptyState
              icon={PackageOpen}
              title={debounced || category || inStock ? "Aucun produit ne correspond" : status === "ACTIVE" ? "Aucun produit au catalogue" : `Aucun produit ${STATUS_META[status].label.toLowerCase()}`}
              hint={debounced || category || inStock ? "Changez les filtres ou la recherche." : manage ? "Publiez un premier produit avec ses variantes et son stock." : "Les fournisseurs n'ont encore rien publié."}
              action={
                manage && !debounced && !category && !inStock && status === "ACTIVE" ? (
                  <button onClick={() => setCreating(true)} className="df-btn is--primary">
                    <Plus className="df-btn__icon" />
                    <RollLabel>Publier un produit</RollLabel>
                  </button>
                ) : undefined
              }
            />
          </div>
        )}

        {items.length > 0 && (
          <div data-reveal className="df-card overflow-x-auto">
            <table className="df-table">
              <thead>
                <tr>
                  <th>Produit</th>
                  <th>Catégorie</th>
                  <th>Variantes</th>
                  <th>Prix de gros</th>
                  <th>Stock disponible</th>
                  <th>Statut</th>
                  <th>Mis à jour</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {items.map((p) => {
                  const level = productStockLevel(p);
                  return (
                    <tr
                      key={p.id}
                      className="is--click"
                      tabIndex={0}
                      onClick={() => router.push(`/products/${p.id}`)}
                      onKeyDown={(ev) => ev.key === "Enter" && router.push(`/products/${p.id}`)}
                    >
                      <td>
                        <div className="flex items-center gap-[0.875em]">
                          <ProductImage url={p.imageUrl} />
                          <div className="flex flex-col gap-[0.25em]">
                            <span className="font-semibold">{p.name}</span>
                            <span className="df-small df-mono">
                              {p.id}
                              {p.brand ? ` · ${p.brand}` : ""}
                            </span>
                          </div>
                        </div>
                      </td>
                      <td>{p.category || "—"}</td>
                      <td>
                        <div className="flex flex-col gap-[0.375em]">
                          <span className="df-mono">{p.variants.length}</span>
                          {p.variants.length === 1 && <Attrs attributes={p.variants[0].attributes} />}
                        </div>
                      </td>
                      <td className="df-mono">{priceRange(p)}</td>
                      <td>
                        <div className="flex items-center gap-[0.625em]">
                          <span className="df-mono">{totalAvailable(p)}</span>
                          <StockBadge level={level} />
                        </div>
                      </td>
                      <td>
                        <ProductStatusBadge status={p.status} />
                      </td>
                      <td className="df-small">{timeAgo(p.updatedAt)}</td>
                      <td>
                        <span className="df-table__go inline-block">
                          <ArrowChip />
                        </span>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}

        {data !== null && data.totalPages > 1 && (
          <div className="flex items-center justify-between gap-[1em]">
            <span className="df-small">
              Page {data.page + 1} sur {data.totalPages} · {data.totalElements} produits
            </span>
            <div className="flex gap-[0.5em]">
              <button className="df-btn is--ghost is--small" disabled={page <= 0} onClick={() => setPage(page - 1)}>
                <ChevronLeft className="df-btn__icon" /> Précédent
              </button>
              <button className="df-btn is--ghost is--small" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>
                Suivant <ChevronRight className="df-btn__icon" />
              </button>
            </div>
          </div>
        )}
      </div>

      {creating && (
        <PublishProductDialog
          roles={roles}
          onClose={() => setCreating(false)}
          onCreated={(created) => {
            setCreating(false);
            router.push(`/products/${created.id}`);
          }}
        />
      )}
    </div>
  );
}
