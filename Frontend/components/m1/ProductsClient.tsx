"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { AlertTriangle, Boxes, Package, PackageOpen, PackageX, Plus } from "lucide-react";
import { number } from "@/lib/format";
import { useLoad } from "@/components/ui/hooks";
import { EmptyState, ErrorBanner, PageHeader, Pager, SearchInput, Segments, Skeleton, StatCard, plural } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { can, priceRange, productStockLevel, products, STATUS_META, totalAvailable, type Product, type ProductStatus } from "@/lib/m1";
import type { CurrentUser } from "@/lib/roles";
import { PublishProductDialog } from "./Dialogs";
import { ProductImage, ProductStatusBadge, StockBadge } from "./ui";

const PAGE_SIZE = 12;
const SEGMENTS: { id: ProductStatus; label: string }[] = [
  { id: "ACTIVE", label: "En vente" },
  { id: "DRAFT", label: "Brouillons" },
  { id: "ARCHIVED", label: "Archivés" },
];

/** Vendeur : le marketplace. Fournisseur : ses produits et son stock. Administrateur : tout le catalogue. */
export default function ProductsClient({ user }: { user: CurrentUser }) {
  const router = useRouter();
  const manage = can.manage(user.roles);
  const admin = can.isAdmin(user.roles);
  const supplierId = manage && !admin ? user.supplierId : undefined;
  const [status, setStatus] = useState<ProductStatus>("ACTIVE");
  const [query, setQuery] = useState("");
  const [search, setSearch] = useState("");
  const [category, setCategory] = useState("");
  const [inStock, setInStock] = useState(false);
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const [categories, setCategories] = useState<string[]>([]);

  useEffect(() => {
    const timer = setTimeout(() => setSearch(query.trim()), 300);
    return () => clearTimeout(timer);
  }, [query]);
  useEffect(() => setPage(0), [status, search, category, inStock]);

  const { data, error, reload } = useLoad(() => products.list({ page, size: PAGE_SIZE, q: search, status, category, inStock, supplierId }), {
    key: [page, search, status, category, inStock].join("|"),
    every: 15000,
  });
  // Vue d'ensemble du stock et catégories : tout le catalogue en vente, pas seulement la page affichée.
  const all = useLoad(() => products.list({ status: "ACTIVE", size: 100, supplierId }), { every: 30000 });
  useEffect(() => {
    const found = (all.data?.content ?? []).map((p) => p.category).filter((c): c is string => !!c);
    if (found.length) setCategories(Array.from(new Set(found)).sort());
  }, [all.data]);

  const stock = all.data?.content;
  const count = (level: string) => (stock ? stock.filter((p) => productStockLevel(p) === level).length : null);
  const items = data?.content ?? [];
  const filtered = !!(search || category || inStock);
  const root = useEnter<HTMLDivElement>();
  const publish = (
    <button onClick={() => setCreating(true)} className="df-btn is--primary">
      <Plus className="df-btn__icon" /> Ajouter un produit
    </button>
  );

  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader
        icon={Package}
        title={manage ? (admin ? "Produits" : "Mes produits") : "Marketplace"}
        description={manage ? "Suivez votre stock et vos prix. Un produit en vente est visible par tous les vendeurs." : "Choisissez un produit, réservez votre stock et vendez-le dans votre boutique."}
        actions={manage ? publish : undefined}
      />

      {manage && (
        <div className="df-stats">
          <StatCard label="Produits en vente" value={all.data?.totalElements ?? null} icon={Package} />
          <StatCard label="Articles disponibles" value={stock ? stock.reduce((sum, p) => sum + totalAvailable(p), 0) : null} icon={Boxes} color="var(--df-aqua)" />
          <StatCard label="Stock faible" value={count("low")} icon={AlertTriangle} color="var(--df-amber)" />
          <StatCard label="En rupture" value={count("out")} icon={PackageX} color="var(--df-coral)" />
        </div>
      )}

      <div className="df-toolbar">
        <SearchInput value={query} onChange={setQuery} placeholder="Nom, marque ou référence" />
        <div className="flex flex-wrap items-center gap-4">
          <label className="df-check whitespace-nowrap">
            <input type="checkbox" checked={inStock} onChange={(e) => setInStock(e.target.checked)} />
            En stock seulement
          </label>
          {manage && <Segments label="Statut" value={status} options={SEGMENTS} onChange={setStatus} />}
        </div>
      </div>

      {categories.length > 1 && (
        <Segments label="Catégorie" value={category} options={[{ id: "", label: "Toutes les catégories" }, ...categories.map((c) => ({ id: c, label: titleCase(c) }))]} onChange={setCategory} />
      )}

      {error && <ErrorBanner message={error} onRetry={reload} />}

      {!data && !error && (
        <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 2xl:grid-cols-4 gap-4">
          {Array.from({ length: 8 }, (_, i) => (
            <Skeleton key={i} className="h-[21rem]" />
          ))}
        </div>
      )}

      {data && items.length === 0 && (
        <div className="df-card">
          <EmptyState
            icon={PackageOpen}
            title={filtered ? "Aucun produit ne correspond" : manage ? `Aucun produit ${status === "DRAFT" ? "en brouillon" : status === "ARCHIVED" ? "archivé" : "en vente"}` : "Le marketplace est vide pour l'instant"}
            hint={filtered ? "Changez la recherche ou retirez un filtre." : manage ? "Ajoutez un produit avec ses tailles, ses couleurs et son stock." : "Les nouveaux produits des fournisseurs apparaîtront ici."}
            action={manage && !filtered && status === "ACTIVE" ? publish : undefined}
          />
        </div>
      )}

      {items.length > 0 && (
        <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 2xl:grid-cols-4 gap-4">
          {items.map((p) => (
            <ProductCard key={p.id} product={p} showStatus={manage} />
          ))}
        </div>
      )}

      {data && data.totalPages > 1 && (
        <div className="df-card">
          <Pager page={data.page + 1} pages={data.totalPages} total={plural(data.totalElements, "produit")} onPage={(p) => setPage(p - 1)} />
        </div>
      )}

      {creating && <PublishProductDialog user={user} onClose={() => setCreating(false)} onCreated={(created) => router.push(`/products/${created.id}`)} />}
    </div>
  );
}

const titleCase = (text: string) => text.charAt(0).toUpperCase() + text.slice(1).toLowerCase();

function ProductCard({ product: p, showStatus }: { product: Product; showStatus: boolean }) {
  const level = productStockLevel(p);
  const available = totalAvailable(p);
  return (
    <Link href={`/products/${p.id}`} data-reveal className="df-card is--link df-product">
      <div className="df-product__media">
        <ProductImage url={p.imageUrl} alt={p.name} size="card" />
        <div className="df-product__tags">
          <StockBadge level={level} />
          {showStatus && p.status !== "ACTIVE" && <ProductStatusBadge status={p.status} />}
        </div>
      </div>
      <div className="px-2 flex flex-col gap-1 flex-1">
        <span className="df-small">{[p.category && titleCase(p.category), p.brand].filter(Boolean).join(" · ") || STATUS_META[p.status].label}</span>
        <h2 className="df-h-s line-clamp-2">{p.name}</h2>
      </div>
      <div className="px-2 flex items-end justify-between gap-3">
        <span>
          <span className="df-small block">Prix de gros</span>
          <span className="text-lg font-extrabold tracking-tight">{priceRange(p)}</span>
        </span>
        <span className="df-small text-right">
          {plural(p.variants.length, "variante")}
          <br />
          {available > 0 ? `${number(available)} disponibles` : "Épuisé"}
        </span>
      </div>
    </Link>
  );
}
