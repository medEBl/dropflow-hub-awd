"use client";

import { useEffect, useState } from "react";
import { ImageOff, Loader2, X } from "lucide-react";
import { RollLabel } from "@/components/m2/motion";
import { useEscape } from "@/components/m2/ui";
import {
  MOVEMENT_META,
  RESERVATION_META,
  STATUS_META,
  STOCK_META,
  stockLevel,
  type MovementType,
  type ProductStatus,
  type ReservationStatus,
  type StockLevel,
  type Variant,
} from "@/lib/m1";

export function ProductStatusBadge({ status }: { status: ProductStatus }) {
  const meta = STATUS_META[status];
  return (
    <span className={`df-pill ${meta.pill}`} title={meta.hint}>
      <span className="df-pill__dot" />
      {meta.label}
    </span>
  );
}

export function StockBadge({ level }: { level: StockLevel }) {
  const meta = STOCK_META[level];
  return (
    <span className={`df-pill ${meta.pill} ${level === "out" ? "is--live" : ""}`}>
      <span className="df-pill__dot" />
      {meta.label}
    </span>
  );
}

export function ReservationBadge({ status }: { status: ReservationStatus }) {
  const meta = RESERVATION_META[status];
  return (
    <span className={`df-pill ${meta.pill}`}>
      <span className="df-pill__dot" />
      {meta.label}
    </span>
  );
}

export function MovementBadge({ type }: { type: MovementType }) {
  const meta = MOVEMENT_META[type] ?? { label: type, pill: "is--neutral" };
  return <span className={`df-pill ${meta.pill}`}>{meta.label}</span>;
}

/**
 * Barre de stock d'une variante : disponible (vert) + réservé (bleu) sur le stock physique.
 * Le marchand ne reçoit que le disponible : on affiche alors le nombre seul.
 */
export function StockBar({ v }: { v: Pick<Variant, "physicalStock" | "reservedStock" | "availableStock" | "lowStockThreshold"> }) {
  const level = stockLevel(v);
  if (v.availableStock == null) return <span className="df-small">—</span>;
  const physical = v.physicalStock ?? null;
  if (physical == null || physical <= 0) {
    return <span className="df-mono">{v.availableStock}</span>;
  }
  const avail = Math.max(0, Math.min(100, (v.availableStock / physical) * 100));
  const reserved = Math.max(0, Math.min(100 - avail, ((v.reservedStock ?? 0) / physical) * 100));
  return (
    <div className="flex flex-col gap-[0.375em] min-w-[7em]">
      <span className="df-mono text-[0.9375em]">
        {v.availableStock} <span className="df-small">/ {physical}</span>
      </span>
      <div className="m1-bar" title={`Disponible ${v.availableStock} · réservé ${v.reservedStock ?? 0} · physique ${physical}`}>
        <span className="m1-bar__avail" data-level={level} style={{ width: `${avail}%` }} />
        <span className="m1-bar__res" style={{ width: `${reserved}%` }} />
      </div>
    </div>
  );
}

/**
 * Photo d'un produit. Un simple <img> (le lien vient du fournisseur, domaine inconnu : next/image exigerait de
 * l'autoriser à l'avance). Sans lien, ou si l'image ne charge pas, une pastille neutre prend sa place.
 */
export function ProductImage({ url, alt = "", size = "sm" }: { url?: string | null; alt?: string; size?: "sm" | "lg" }) {
  const [failed, setFailed] = useState(false);
  useEffect(() => setFailed(false), [url]);
  if (!url || failed) {
    return (
      <span className={`m1-img is--${size} is--empty`} aria-hidden={alt === ""} role={alt ? "img" : undefined} aria-label={alt || undefined}>
        <ImageOff className="m1-img__icon" />
      </span>
    );
  }
  // eslint-disable-next-line @next/next/no-img-element
  return <img className={`m1-img is--${size}`} src={url} alt={alt} loading="lazy" referrerPolicy="no-referrer" onError={() => setFailed(true)} />;
}

export function Attrs({ attributes }: { attributes: Record<string, string> | null | undefined }) {
  const entries = Object.entries(attributes ?? {});
  if (entries.length === 0) return <span className="df-small">—</span>;
  return (
    <span className="flex flex-wrap gap-[0.375em]">
      {entries.map(([k, v]) => (
        <span key={k} className="m1-attr">
          {k} · {v}
        </span>
      ))}
    </span>
  );
}

export function Field({ label, id, hint, children }: { label: string; id: string; hint?: string; children: React.ReactNode }) {
  return (
    <div className="flex flex-col gap-[0.5em]">
      <label className="df-label" htmlFor={id}>
        {label}
      </label>
      {children}
      {hint && <span className="df-small">{hint}</span>}
    </div>
  );
}

/** Fenêtre modale du thème (overlay + df-dialog) : titre, formulaire, erreur, boutons Annuler / valider. */
export function Modal({
  eyebrow,
  title,
  submitLabel,
  busy,
  error,
  wide,
  onClose,
  onSubmit,
  children,
}: {
  eyebrow: string;
  title: string;
  submitLabel: string;
  busy: boolean;
  error: string | null;
  wide?: boolean;
  onClose: () => void;
  onSubmit: () => void;
  children: React.ReactNode;
}) {
  useEscape(onClose);
  return (
    <>
      <div className="df-overlay" onClick={onClose} />
      <div className={`df-dialog df-scroll ${wide ? "m1-dialog-wide" : ""}`} role="dialog" aria-modal="true" aria-label={title}>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            onSubmit();
          }}
          className="p-[2em] flex flex-col gap-[1.25em]"
        >
          <div className="flex items-start justify-between gap-[1em]">
            <div className="flex flex-col gap-[0.5em]">
              <span className="df-eyebrow is--aqua">{eyebrow}</span>
              <h2 className="df-h-m">{title}</h2>
            </div>
            <button type="button" onClick={onClose} className="df-iconbtn" aria-label="Fermer">
              <X className="w-[1em] h-[1em]" />
            </button>
          </div>

          {children}

          {error && (
            <p role="alert" className="df-small" style={{ color: "var(--df-coral)" }}>
              {error}
            </p>
          )}

          <div className="flex justify-end gap-[0.5em]">
            <button type="button" onClick={onClose} className="df-btn is--ghost">
              <RollLabel>Annuler</RollLabel>
            </button>
            <button type="submit" disabled={busy} className="df-btn is--primary">
              {busy && <Loader2 className="df-btn__icon animate-spin" />}
              <RollLabel>{submitLabel}</RollLabel>
            </button>
          </div>
        </form>
      </div>
    </>
  );
}
