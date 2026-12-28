"use client";

import { useEffect, useRef } from "react";
import { ChevronLeft, ChevronRight, Loader2, LogIn, X } from "lucide-react";
import { RollLabel } from "@/components/m2/motion";
import { ErrorBanner, money, useEscape } from "@/components/m2/ui";
import { SESSION_EXPIRED, STATUS_META, type OrderStatus } from "@/lib/m3";

export function OrderStatusBadge({ status }: { status: OrderStatus }) {
  const meta = STATUS_META[status];
  return (
    <span className={`df-pill ${meta.pill} ${status === "PENDING_CALL" ? "is--live" : ""}`}>
      <span className="df-pill__dot" />
      {meta.label}
    </span>
  );
}

/** Montant en dinars (M2 importe en TND ; M3 ne stocke pas de devise). */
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

/**
 * Erreur de chargement. Session expirée : « Réessayer » ne peut pas marcher, on propose de se reconnecter
 * (Keycloak, puis retour sur la même page). Autre erreur : le bandeau commun avec « Réessayer ».
 */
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

/** Pagination toujours visible ; les boutons gardent leur libellé quand ils sont désactivés. */
export function Pager({ page, pages, total, onPage }: { page: number; pages: number; total: number; onPage: (p: number) => void }) {
  return (
    <div className="m3-pager">
      <button type="button" className="df-btn is--ghost is--small" disabled={page <= 1} onClick={() => onPage(page - 1)}>
        <ChevronLeft className="df-btn__icon" />
        <RollLabel>Précédent</RollLabel>
      </button>
      <span className="df-small df-mono">
        Page {page} sur {Math.max(pages, 1)} · {total} commande{total > 1 ? "s" : ""}
      </span>
      <button type="button" className="df-btn is--ghost is--small" disabled={page >= pages} onClick={() => onPage(page + 1)}>
        <RollLabel>Suivant</RollLabel>
        <ChevronRight className="df-btn__icon" />
      </button>
    </div>
  );
}

/**
 * Confirmation nommée d'une action définitive : le bouton répète l'action et sa cible
 * (« Clôturer la commande #97 »), Échap ou « Garder » annule. Le focus va sur le bouton sûr.
 */
export function ConfirmDialog({
  title,
  body,
  confirmLabel,
  cancelLabel,
  busy,
  tone = "primary",
  onConfirm,
  onClose,
}: {
  title: string;
  body: React.ReactNode;
  confirmLabel: string;
  cancelLabel: string;
  busy: boolean;
  tone?: "primary" | "warn";
  onConfirm: () => void;
  onClose: () => void;
}) {
  const safe = useRef<HTMLButtonElement>(null);
  useEscape(onClose);
  useEffect(() => safe.current?.focus(), []);
  return (
    <>
      <div className="df-overlay" onClick={onClose} />
      <div className="df-dialog" role="alertdialog" aria-modal="true" aria-labelledby="m3-confirm-title">
        <div className="p-[2em] flex flex-col gap-[1.25em]">
          <div className="flex items-start justify-between gap-[1em]">
            <h2 id="m3-confirm-title" className="df-h-m">
              {title}
            </h2>
            <button type="button" onClick={onClose} className="df-iconbtn" aria-label="Fermer">
              <X className="w-[1em] h-[1em]" />
            </button>
          </div>
          <div className="df-p">{body}</div>
          <div className="flex flex-wrap justify-end gap-[0.5em]">
            <button ref={safe} type="button" onClick={onClose} className="df-btn is--ghost">
              <RollLabel>{cancelLabel}</RollLabel>
            </button>
            <button type="button" onClick={onConfirm} disabled={busy} className={`df-btn ${tone === "warn" ? "is--warn" : "is--primary"}`}>
              {busy && <Loader2 className="df-btn__icon animate-spin" />}
              <RollLabel>{confirmLabel}</RollLabel>
            </button>
          </div>
        </div>
      </div>
    </>
  );
}
