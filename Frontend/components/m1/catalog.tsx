"use client";

import { createContext, useContext, useEffect, useMemo, useState } from "react";
import { products, type Product } from "@/lib/m1";
import { Field } from "@/components/ui/kit";
import { ProductImage, variantLabel } from "./ui";

/** Le compte connecté peut-il lire le catalogue ? Fourni par AppShell, pour ne rien demander de refusé d'avance. */
export const CatalogAccess = createContext(true);

const cache = new Map<string, Promise<Product | null>>();

/**
 * Noms et photos des produits cités par une commande, un colis ou un échange (ces services ne gardent que la référence).
 * Un compte sans accès au catalogue ne voit que la référence de l'article.
 */
export function useProducts(ids: (string | null | undefined)[]) {
  const [found, setFound] = useState<Map<string, Product>>(new Map());
  const allowed = useContext(CatalogAccess);
  const key = !allowed ? "" : Array.from(new Set(ids.filter(Boolean))).sort().join("|");
  useEffect(() => {
    let alive = true;
    const wanted = key ? key.split("|") : [];
    wanted.forEach((id) => {
      if (!cache.has(id)) cache.set(id, products.get(id).catch(() => null));
    });
    Promise.all(wanted.map((id) => cache.get(id)!)).then((list) => {
      if (alive) setFound(new Map(list.filter((p): p is Product => p !== null).map((p) => [p.id, p])));
    });
    return () => {
      alive = false;
    };
  }, [key]);
  return found;
}

/** Un article : photo, nom du produit et variante, ou sa référence seule. */
export function ItemName({ product, sku, fallback }: { product?: Product; sku?: string | null; fallback?: string | null }) {
  const variant = product?.variants.find((v) => v.sku === sku);
  return (
    <span className="flex items-center gap-3 min-w-0">
      <ProductImage url={product?.imageUrl} />
      <span className="min-w-0">
        <span className="block font-bold truncate">{product?.name ?? sku ?? fallback ?? "Article"}</span>
        {product && <span className="df-small block truncate">{variant ? variantLabel(variant) : sku}</span>}
      </span>
    </span>
  );
}

export interface Picked {
  product: Product;
  sku: string;
}

/** Catalogue en vente, chargé une fois ; null si le compte n'y a pas accès. */
export function useCatalog() {
  const allowed = useContext(CatalogAccess);
  const [catalog, setCatalog] = useState<Product[] | null | undefined>(allowed ? undefined : null);
  useEffect(() => {
    if (!allowed) return;
    let alive = true;
    products
      .list({ status: "ACTIVE", size: 100 })
      .then((page) => alive && setCatalog(page.content))
      .catch(() => alive && setCatalog(null));
    return () => {
      alive = false;
    };
  }, [allowed]);
  return catalog;
}

/** Choix d'un article du catalogue : le produit, puis sa variante. */
export function ProductPicker({ id, catalog, value, onChange }: { id: string; catalog: Product[]; value: Picked | null; onChange: (picked: Picked | null) => void }) {
  const variants = useMemo(() => value?.product.variants.filter((v) => v.active) ?? [], [value]);
  return (
    <>
      <Field label="Produit" id={`${id}-product`}>
        <select
          id={`${id}-product`}
          required
          className="df-input df-select"
          value={value?.product.id ?? ""}
          onChange={(e) => {
            const product = catalog.find((p) => p.id === e.target.value);
            const first = product?.variants.find((v) => v.active);
            onChange(product && first ? { product, sku: first.sku } : null);
          }}
        >
          <option value="">Choisir un produit</option>
          {catalog.map((p) => (
            <option key={p.id} value={p.id}>
              {p.name}
            </option>
          ))}
        </select>
      </Field>
      <Field label="Variante" id={`${id}-variant`}>
        <select id={`${id}-variant`} required className="df-input df-select" disabled={!value} value={value?.sku ?? ""} onChange={(e) => value && onChange({ ...value, sku: e.target.value })}>
          {!value && <option value="">—</option>}
          {variants.map((v) => (
            <option key={v.sku} value={v.sku} disabled={v.availableStock === 0}>
              {variantLabel(v)}
              {v.availableStock === 0 ? " (épuisé)" : ""}
            </option>
          ))}
        </select>
      </Field>
    </>
  );
}
