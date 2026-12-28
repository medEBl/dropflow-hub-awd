"use client";

import { useId } from "react";
import { ChevronLeft, ChevronRight, Loader2, LogIn, X } from "lucide-react";
import { RollLabel } from "@/components/m2/motion";
import { ErrorBanner, money, useEscape } from "@/components/m2/ui";
import { SESSION_EXPIRED, STATUS_META, type ParcelItem, type ParcelStatus } from "@/lib/m4";

export function ParcelStatusBadge({ status }: { status: ParcelStatus }) {
  const meta = STATUS_META[status];
  return (
    <span className={`df-pill ${meta.pill} ${status === "IN_TRANSIT" ? "is--live" : ""}`}>
      <span className="df-pill__dot" />
      {meta.label}
    </span>
  );
}

/** « 2 × TSHIRT-L » ; sans quantité si M3 ne l'a pas transmise. */
export function ItemLine({ item }: { item: ParcelItem }) {
  return (
    <span>
      {item.quantity != null && `${item.quantity} × `}
      <span className="df-mono">{item.sku ?? item.productId ?? "—"}</span>
    </span>
  );
}

export const tnd = (amount: number | null | undefined) => money(amount, "TND");

export function Field({ label, id, hint, children }: { label: string; id: string; hint?: string; children: React.ReactNode }) {
  return (
    <div className="flex flex-col gap-[0.5em] min-w-0">
      <label className="df-label !mb-0" htmlFor={id}>
        {label}
      </label>
      {children}
      {hint && <span className="df-small">{hint}</span>}
    </div>
  );
}

/** Erreur de chargement : « Se reconnecter » si la session a expiré, sinon « Réessayer ». */
export function LoadError({ message, onRetry }: { message: string; onRetry: () => void }) {
  if (message !== SESSION_EXPIRED) return <ErrorBanner message={message} onRetry={onRetry} />;
  const reconnect = () => {
    const here = window.location.pathname + window.location.search;
    window.location.assign(`/api/auth/reconnect?returnTo=${encodeURIComponent(here)}`);
  };
  return (
    <div role="alert" className="df-card flex flex-wrap items-center justify-between gap-[1em] p-[1em_1.25em]">
      <span className="df-p">{message}</span>
      <button type="button" onClick={reconnect} className="df-btn is--primary is--small">
        <LogIn className="df-btn__icon" />
        <RollLabel>Se reconnecter</RollLabel>
      </button>
    </div>
  );
}

export function Pager({ page, pages, total, onPage }: { page: number; pages: number; total: number; onPage: (p: number) => void }) {
  return (
    <div className="m4-pager">
      <button type="button" className="df-btn is--ghost is--small" disabled={page <= 1} onClick={() => onPage(page - 1)}>
        <ChevronLeft className="df-btn__icon" />
        <RollLabel>Précédent</RollLabel>
      </button>
      <span className="df-small">
        Page {page} sur {pages}, {total} colis
      </span>
      <button type="button" className="df-btn is--ghost is--small" disabled={page >= pages} onClick={() => onPage(page + 1)}>
        <RollLabel>Suivant</RollLabel>
        <ChevronRight className="df-btn__icon" />
      </button>
    </div>
  );
}

/** Fenêtre de l'espace M4 : titre, contenu, boutons. Échap ou un clic à l'extérieur la ferme. */
export function Dialog({ title, onClose, children }: { title: string; onClose: () => void; children: React.ReactNode }) {
  const titleId = useId();
  useEscape(onClose);
  return (
    <>
      <div className="df-overlay" onClick={onClose} />
      <div className="df-dialog" role="dialog" aria-modal="true" aria-labelledby={titleId}>
        <div className="p-[2em] flex flex-col gap-[1.5em]">
          <div className="flex items-start justify-between gap-[1em]">
            <h2 id={titleId} className="df-h-m">
              {title}
            </h2>
            <button type="button" onClick={onClose} className="df-iconbtn" aria-label="Fermer">
              <X className="w-[1em] h-[1em]" />
            </button>
          </div>
          {children}
        </div>
      </div>
    </>
  );
}

export function SubmitButton({ busy, tone = "primary", children }: { busy: boolean; tone?: "primary" | "warn"; children: string }) {
  return (
    <button type="submit" disabled={busy} className={`df-btn is--${tone}`}>
      {busy && <Loader2 className="df-btn__icon animate-spin" />}
      <RollLabel>{children}</RollLabel>
    </button>
  );
}
