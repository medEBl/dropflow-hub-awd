"use client";

import { useEffect, useState } from "react";
import { AlertTriangle, ArrowUpRight, Check, CheckCircle2, Copy, Info, Search, X, type LucideIcon } from "lucide-react";
import type { LogType, OrderStatus, Platform } from "@/lib/m2";
import { RollLabel, SplitHeading } from "./motion";

export const STATUS_META: Record<OrderStatus, { label: string; pill: string; color: string }> = {
  RECEIVED: { label: "Reçue", pill: "is--received", color: "var(--df-sky)" },
  IMPORTED: { label: "Importée", pill: "is--imported", color: "var(--df-aqua)" },
  REJECTED: { label: "Refusée", pill: "is--rejected", color: "var(--df-coral)" },
  QUARANTINED: { label: "Quarantaine", pill: "is--quarantined", color: "var(--df-amber)" },
};

export const STATUSES: OrderStatus[] = ["RECEIVED", "IMPORTED", "REJECTED", "QUARANTINED"];

export function StatusBadge({ status }: { status: OrderStatus }) {
  const meta = STATUS_META[status];
  return (
    <span className={`df-pill ${meta.pill} ${status === "RECEIVED" ? "is--live" : ""}`}>
      <span className="df-pill__dot" />
      {meta.label}
    </span>
  );
}

/** Barre empilée : répartition des commandes par statut. */
export function StatusBar({ counts, dark = false }: { counts: Record<OrderStatus, number>; dark?: boolean }) {
  const total = STATUSES.reduce((sum, s) => sum + counts[s], 0);
  return (
    <div className="flex h-[0.375em] w-full overflow-hidden rounded-full gap-[0.125em]" style={{ background: "var(--df-line)" }}>
      {total > 0 &&
        STATUSES.map((s) =>
          counts[s] > 0 ? (
            <div
              key={s}
              className="h-full rounded-full transition-all duration-700"
              style={{ width: `${(counts[s] / total) * 100}%`, background: STATUS_META[s].color }}
              title={`${STATUS_META[s].label} : ${counts[s]}`}
            />
          ) : null
        )}
    </div>
  );
}

export function PlatformBadge({ platform }: { platform: Platform }) {
  const shopify = platform === "SHOPIFY";
  return <span className={`df-pill ${shopify ? "is--shopify" : "is--woo"}`}>{shopify ? "Shopify" : "WooCommerce"}</span>;
}

/** Monogramme de boutique : carré plein, couleur selon la plateforme. */
export function ShopAvatar({ name, platform, size = "md" }: { name: string; platform: Platform; size?: "md" | "lg" }) {
  const initials =
    name
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map((w) => w[0]?.toUpperCase())
      .join("") || "?";
  const shopify = platform === "SHOPIFY";
  const dims = size === "lg" ? "w-[4.5em] h-[4.5em] text-[1.25em]" : "w-[3em] h-[3em] text-[0.9375em]";
  return (
    <div
      className={`${dims} df-avatar shrink-0 rounded-[0.75em] grid place-items-center font-semibold tracking-[-0.04em]`}
      data-platform={shopify ? "shopify" : "woo"}
    >
      {initials}
    </div>
  );
}

export const LOG_META: Record<LogType, { label: string; pill: string }> = {
  SHOP_CONNECTED: { label: "Boutique connectée", pill: "is--violet" },
  WEBHOOK_RECEIVED: { label: "Webhook reçu", pill: "is--neutral" },
  WEBHOOK_DUPLICATE: { label: "Doublon ignoré", pill: "is--violet" },
  SIGNATURE_REJECTED: { label: "Signature refusée", pill: "is--rejected" },
  ORDER_IMPORTED: { label: "Commande importée", pill: "is--imported" },
  ORDER_REJECTED: { label: "Commande refusée", pill: "is--rejected" },
  ORDER_QUARANTINED: { label: "Quarantaine", pill: "is--quarantined" },
  SYNC_REQUESTED: { label: "Synchronisation", pill: "is--received" },
};

export function LogBadge({ type }: { type: LogType }) {
  const meta = LOG_META[type] ?? { label: type, pill: "is--neutral" };
  return (
    <span className={`df-pill ${meta.pill}`}>
      <span className="df-pill__dot" />
      {meta.label}
    </span>
  );
}

export function CopyButton({ value, label = "Copier" }: { value: string; label?: string }) {
  const [copied, setCopied] = useState(false);
  return (
    <button
      type="button"
      onClick={async () => {
        try {
          await navigator.clipboard.writeText(value);
          setCopied(true);
          setTimeout(() => setCopied(false), 1500);
        } catch {
          /* presse-papiers refusé par le navigateur */
        }
      }}
      className="df-btn is--ghost is--small shrink-0"
    >
      {copied ? <Check className="df-btn__icon" /> : <Copy className="df-btn__icon" />}
      <RollLabel>{copied ? "Copié" : label}</RollLabel>
    </button>
  );
}

export function dateTime(iso: string | null | undefined): string {
  if (!iso) return "—";
  return new Date(iso).toLocaleString("fr-FR", { day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit", second: "2-digit" });
}

/** « il y a 12 s », « il y a 3 min »… pour les listes qui se rafraîchissent. */
export function timeAgo(iso: string | null | undefined): string {
  if (!iso) return "—";
  const s = Math.max(0, Math.round((Date.now() - new Date(iso).getTime()) / 1000));
  if (s < 60) return `il y a ${s} s`;
  const m = Math.round(s / 60);
  if (m < 60) return `il y a ${m} min`;
  const h = Math.round(m / 60);
  if (h < 24) return `il y a ${h} h`;
  return `il y a ${Math.round(h / 24)} j`;
}

export function money(amount: number | null | undefined, currency: string | null | undefined): string {
  if (amount == null) return "—";
  return `${amount.toLocaleString("fr-FR", { minimumFractionDigits: 3, maximumFractionDigits: 3 })} ${currency ?? ""}`.trim();
}

export function ErrorBanner({ message, onRetry }: { message: string; onRetry?: () => void }) {
  return (
    <div role="alert" className="df-card flex items-center justify-between gap-[1em] p-[1em_1.25em]" style={{ borderColor: "var(--df-coral-line)", background: "var(--df-coral-soft)" }}>
      <span className="flex items-center gap-[0.75em] text-[0.9375em]" style={{ color: "var(--df-coral)" }}>
        <AlertTriangle className="w-[1.125em] h-[1.125em] shrink-0" />
        {message}
      </span>
      {onRetry && (
        <button onClick={onRetry} className="df-btn is--ghost is--small">
          <RollLabel>Réessayer</RollLabel>
        </button>
      )}
    </div>
  );
}

export function Spinner({ label = "Chargement…" }: { label?: string }) {
  return (
    <div className="flex items-center gap-[0.75em] py-[3em] justify-center df-small">
      <span className="w-[1em] h-[1em] rounded-full border-2 border-[var(--df-line)] border-t-[var(--df-aqua)] animate-spin" />
      {label}
    </div>
  );
}

export function Skeleton({ className = "" }: { className?: string }) {
  return <div className={`df-skeleton ${className}`} />;
}

export function PageHeader({
  eyebrow,
  title,
  description,
  actions,
  wide = false,
}: {
  eyebrow?: string;
  title: string;
  description?: React.ReactNode;
  actions?: React.ReactNode;
  /** Titre sur toute la largeur, description et actions en dessous. */
  wide?: boolean;
}) {
  if (wide) {
    return (
      <header className="flex flex-col gap-[1.5em] pt-[1em]">
        <SplitHeading text={title} className="df-h-xl is--wide" />
        <div className="flex flex-col lg:flex-row lg:items-end justify-between gap-[1.5em]">
          {description && (
            <p data-reveal className="df-p max-w-[40em]">
              {description}
            </p>
          )}
          {actions && (
            <div data-reveal className="flex flex-wrap gap-[0.5em] shrink-0">
              {actions}
            </div>
          )}
        </div>
      </header>
    );
  }
  return (
    <header className="flex flex-col lg:flex-row lg:items-end justify-between gap-[2em] pt-[2em]">
      <div className="min-w-0 max-w-[46em] flex flex-col gap-[1.25em]">
        {eyebrow && (
          <span data-reveal className="df-eyebrow is--aqua">
            {eyebrow}
          </span>
        )}
        <SplitHeading text={title} className="df-h-xl" />
        {description && (
          <p data-reveal className="df-p max-w-[36em]">
            {description}
          </p>
        )}
      </div>
      {actions && (
        <div data-reveal className="flex flex-wrap gap-[0.5em] shrink-0">
          {actions}
        </div>
      )}
    </header>
  );
}

export function SearchInput({ value, onChange, placeholder }: { value: string; onChange: (v: string) => void; placeholder: string }) {
  return (
    <div className="relative w-full sm:w-[18em]">
      <Search className="absolute left-[0.875em] top-1/2 -translate-y-1/2 w-[1em] h-[1em] text-[var(--df-muted)] pointer-events-none" />
      <input value={value} onChange={(e) => onChange(e.target.value)} placeholder={placeholder} className="df-input is--search" />
      {value && (
        <button onClick={() => onChange("")} className="absolute right-[0.5em] top-1/2 -translate-y-1/2 p-[0.25em] text-[var(--df-muted)] hover:text-[var(--df-text)]" aria-label="Effacer">
          <X className="w-[0.875em] h-[0.875em]" />
        </button>
      )}
    </div>
  );
}

export function EmptyState({ icon: Icon, title, hint, action }: { icon: LucideIcon; title: string; hint?: string; action?: React.ReactNode }) {
  return (
    <div className="px-[1.5em] py-[4em] flex flex-col items-center text-center gap-[1em]">
      <div className="w-[3.5em] h-[3.5em] rounded-[0.5em] bg-[var(--df-raised)] grid place-items-center">
        <Icon className="w-[1.375em] h-[1.375em]" strokeWidth={1.25} />
      </div>
      <p className="df-h-s">{title}</p>
      {hint && <p className="df-small max-w-[28em]">{hint}</p>}
      {action && <div className="pt-[0.5em]">{action}</div>}
    </div>
  );
}

export type ToastKind = "success" | "error" | "info";
export type ToastMsg = { kind: ToastKind; text: string } | null;

export function Toast({ toast, onClose }: { toast: ToastMsg; onClose: () => void }) {
  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(onClose, 4500);
    return () => clearTimeout(t);
  }, [toast, onClose]);
  if (!toast) return null;
  const meta = {
    success: { icon: CheckCircle2, color: "var(--df-aqua)" },
    error: { icon: AlertTriangle, color: "var(--df-coral)" },
    info: { icon: Info, color: "var(--df-muted)" },
  }[toast.kind];
  const Icon = meta.icon;
  return (
    <div role="status" className="df-toast">
      <Icon className="w-[1.125em] h-[1.125em] shrink-0" style={{ color: meta.color }} />
      <span>{toast.text}</span>
      <button onClick={onClose} className="df-iconbtn" aria-label="Fermer">
        <X className="w-[0.875em] h-[0.875em]" />
      </button>
    </div>
  );
}

/** Petite flèche carrée des cartes cliquables (passe au citron au survol). */
export function ArrowChip() {
  return (
    <span className="df-arrow">
      <ArrowUpRight className="w-[1em] h-[1em]" strokeWidth={1.5} />
    </span>
  );
}

/** Ferme une fenêtre ou un tiroir avec la touche Échap. */
export function useEscape(onEscape: () => void) {
  useEffect(() => {
    const handler = (e: KeyboardEvent) => e.key === "Escape" && onEscape();
    window.addEventListener("keydown", handler);
    return () => window.removeEventListener("keydown", handler);
  }, [onEscape]);
}
