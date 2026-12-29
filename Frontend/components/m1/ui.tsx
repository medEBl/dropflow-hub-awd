"use client";

import { useEffect, useState } from "react";
import { Package } from "lucide-react";
import { Pill } from "@/components/ui/kit";
import { STATUS_META, STOCK_META, stockLevel, type ProductStatus, type StockLevel, type Variant } from "@/lib/m1";

export const ProductStatusBadge = ({ status }: { status: ProductStatus }) => <Pill meta={STATUS_META[status]} />;
export const StockBadge = ({ level }: { level: StockLevel }) => (level === "hidden" ? null : <Pill meta={STOCK_META[level]} live={level === "out"} />);

const LEVEL_COLOR: Record<StockLevel, string> = { hidden: "var(--df-n500)", out: "var(--df-coral)", low: "var(--df-amber)", ok: "var(--df-aqua)" };

/** Stock d'une variante : disponible (couleur du niveau) puis réservé (bleu) sur le total. Un vendeur ne reçoit que le disponible. */
export function StockBar({ v }: { v: Pick<Variant, "physicalStock" | "reservedStock" | "availableStock" | "lowStockThreshold"> }) {
  if (v.availableStock == null) return <span className="df-small">—</span>;
  const total = v.physicalStock ?? 0;
  if (total <= 0) return <span className="font-bold">{v.availableStock}</span>;
  const reserved = v.reservedStock ?? 0;
  return (
    <div className="flex flex-col gap-1.5 min-w-[8rem]" title={`${v.availableStock} disponibles, ${reserved} réservés, ${total} au total`}>
      <span className="font-bold">
        {v.availableStock} <span className="df-small font-medium">sur {total}</span>
      </span>
      <div className="df-bar">
        <span style={{ width: `${(v.availableStock / total) * 100}%`, "--c": LEVEL_COLOR[stockLevel(v)] } as React.CSSProperties} />
        <span style={{ width: `${(reserved / total) * 100}%`, "--c": "var(--df-sky)" } as React.CSSProperties} />
      </div>
    </div>
  );
}

/**
 * Photo d'un produit. Un simple <img> : le lien vient du fournisseur, d'un domaine inconnu à l'avance.
 * Sans lien, ou si l'image ne charge pas, une vignette neutre prend sa place.
 */
export function ProductImage({ url, alt = "", size = "sm" }: { url?: string | null; alt?: string; size?: "sm" | "lg" | "card" }) {
  const [failed, setFailed] = useState(false);
  useEffect(() => setFailed(false), [url]);
  if (!url || failed) {
    return (
      <span className={`df-img is--${size} is--empty`} role={alt ? "img" : undefined} aria-label={alt || undefined} aria-hidden={!alt}>
        <Package strokeWidth={1.25} />
      </span>
    );
  }
  // eslint-disable-next-line @next/next/no-img-element
  return <img className={`df-img is--${size}`} src={url} alt={alt} loading="lazy" referrerPolicy="no-referrer" onError={() => setFailed(true)} />;
}

const ATTR_LABEL: Record<string, string> = { size: "Taille", color: "Couleur", colour: "Couleur", material: "Matière", weight: "Poids", capacity: "Capacité" };

export function Attrs({ attributes }: { attributes: Record<string, string> | null | undefined }) {
  const entries = Object.entries(attributes ?? {});
  if (entries.length === 0) return null;
  return (
    <span className="flex flex-wrap gap-1.5">
      {entries.map(([key, value]) => (
        <span key={key} className="df-attr">
          {ATTR_LABEL[key.toLowerCase()] ?? key} {value}
        </span>
      ))}
    </span>
  );
}

/** « M, Noir », ou la référence si la variante n'a ni taille ni couleur. */
export const variantLabel = (v: Pick<Variant, "sku" | "attributes">) => Object.values(v.attributes ?? {}).join(", ") || v.sku;
