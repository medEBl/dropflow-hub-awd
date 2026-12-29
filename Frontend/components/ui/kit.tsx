"use client";

import { useEffect, useId, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { AlertTriangle, ArrowUpRight, Check, CheckCircle2, ChevronLeft, ChevronRight, Copy, Info, Loader2, LogIn, Search, X, type LucideIcon } from "lucide-react";
import { number, toDate } from "@/lib/format";
import { CountUp, useFlipPill } from "./motion";

// ───────── Textes : dates, montants ─────────
export function dateTime(iso: string | null | undefined): string {
  if (!iso) return "—";
  return toDate(iso).toLocaleString("fr-FR", { day: "2-digit", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit" });
}

/** « il y a 12 s », « il y a 3 min »… pour les listes qui se rafraîchissent. */
export function timeAgo(iso: string | null | undefined): string {
  if (!iso) return "—";
  const s = Math.max(0, Math.round((Date.now() - toDate(iso).getTime()) / 1000));
  if (s < 60) return "à l'instant";
  const m = Math.round(s / 60);
  if (m < 60) return `il y a ${m} min`;
  const h = Math.round(m / 60);
  if (h < 24) return `il y a ${h} h`;
  return `il y a ${Math.round(h / 24)} j`;
}

export function money(amount: number | null | undefined, currency: string | null | undefined = "TND"): string {
  if (amount == null) return "—";
  return `${number(amount, { minimumFractionDigits: 2, maximumFractionDigits: 3 })} ${currency ?? "TND"}`.trim();
}
export const tnd = (amount: number | null | undefined) => money(amount, "TND");

export const plural = (n: number, one: string, many = `${one}s`) => `${number(n)} ${n > 1 ? many : one}`;

export const messageOf = (cause: unknown) => (cause instanceof Error ? cause.message : "Une erreur est survenue. Réessayez.");

// ───────── Session expirée ─────────
export const SESSION_EXPIRED = "Votre session a expiré. Reconnectez-vous pour continuer.";

function reconnect() {
  const here = window.location.pathname + window.location.search;
  window.location.assign(`/api/auth/reconnect?returnTo=${encodeURIComponent(here)}`);
}

/** Erreur de chargement : « Se reconnecter » si la session a expiré, sinon « Réessayer ». */
export function ErrorBanner({ message, onRetry }: { message: string; onRetry?: () => void }) {
  const expired = message === SESSION_EXPIRED;
  return (
    <div role="alert" className="df-card flex flex-wrap items-center justify-between gap-4 px-5 py-4" style={{ borderColor: "var(--df-coral-line)", background: "var(--df-coral-soft)" }}>
      <span className="flex items-center gap-3 text-[0.9375rem] font-semibold min-w-0">
        <AlertTriangle className="w-5 h-5 shrink-0" style={{ color: "var(--df-coral)" }} />
        <span className="min-w-0 break-words">{message}</span>
      </span>
      {expired ? (
        <button type="button" onClick={reconnect} className="df-btn is--primary is--small">
          <LogIn className="df-btn__icon" /> Se reconnecter
        </button>
      ) : (
        onRetry && (
          <button type="button" onClick={onRetry} className="df-btn is--small">
            Réessayer
          </button>
        )
      )}
    </div>
  );
}
export const LoadError = ErrorBanner;

// ───────── En-tête de page ─────────
export function PageHeader({ icon: Icon, title, description, actions, children }: { icon?: LucideIcon; title: React.ReactNode; description?: React.ReactNode; actions?: React.ReactNode; children?: React.ReactNode }) {
  return (
    <header className="flex flex-col lg:flex-row lg:flex-wrap lg:items-center justify-between gap-5">
      <div className="flex items-start gap-4 min-w-0 lg:flex-[1_1_24rem]">
        {Icon && (
          <span className="df-pageicon hidden sm:grid">
            <Icon />
          </span>
        )}
        <div className="min-w-0 flex flex-col gap-1.5">
          <h1 className="df-h-xl break-words">{title}</h1>
          {description && <p className="df-p max-w-[42rem]">{description}</p>}
          {children}
        </div>
      </div>
      {actions && <div className="flex flex-wrap gap-2 shrink-0">{actions}</div>}
    </header>
  );
}

// ───────── Chiffres ─────────
export function StatCard({
  label,
  value,
  icon: Icon,
  color,
  hint,
  decimals,
  suffix,
  active,
  onClick,
}: {
  label: string;
  /** null : en cours de chargement. */
  value: number | null;
  icon: LucideIcon;
  color?: string;
  hint?: React.ReactNode;
  decimals?: number;
  suffix?: string;
  active?: boolean;
  /** La carte devient un filtre. */
  onClick?: () => void;
}) {
  const body = (
    <>
      <span className="df-stat__top">
        <span className="df-stat__label">{label}</span>
        <span className="df-stat__icon">
          <Icon />
        </span>
      </span>
      <span className="df-stat__value">{value === null ? <span className="df-skeleton inline-block w-16 h-8 !rounded-lg" /> : <CountUp value={value} decimals={decimals} suffix={suffix} />}</span>
      {hint && <span className="df-stat__hint">{hint}</span>}
    </>
  );
  const style = { "--c": color } as React.CSSProperties;
  if (onClick)
    return (
      <button type="button" data-reveal onClick={onClick} aria-pressed={!!active} className="df-card df-stat" style={style}>
        {body}
      </button>
    );
  return (
    <div data-reveal className="df-card df-stat" style={style}>
      {body}
    </div>
  );
}

// ───────── Étapes ─────────
export interface Step {
  key: string;
  label: string;
  icon?: LucideIcon;
  note?: React.ReactNode;
}
/** Parcours en étapes : celles d'avant `current` sont faites, `color` colore l'étape en cours. */
export function Steps({ steps, current, done = false, color = "var(--df-sky)" }: { steps: Step[]; current: number; done?: boolean; color?: string }) {
  return (
    <ol className="df-steps">
      {steps.map((s, i) => {
        const state = i < current || (done && i === current) ? "is--done" : i === current ? "is--current" : "";
        const Icon = state === "is--done" ? Check : s.icon;
        return (
          <li key={s.key} className={`df-step ${state}`} style={{ "--c": color } as React.CSSProperties} aria-current={i === current ? "step" : undefined}>
            <span className="df-step__dot">{Icon ? <Icon /> : i + 1}</span>
            <span>
              {s.label}
              {s.note && <small className="block">{s.note}</small>}
            </span>
          </li>
        );
      })}
    </ol>
  );
}

// ───────── Petits éléments ─────────
export function Live({ children = "En direct" }: { children?: React.ReactNode }) {
  return (
    <span className="df-live" title="Cette page se met à jour toute seule">
      <i /> {children}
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
      className="df-btn is--small shrink-0"
    >
      {copied ? <Check className="df-btn__icon" /> : <Copy className="df-btn__icon" />}
      {copied ? "Copié" : label}
    </button>
  );
}

export function Spinner({ label = "Chargement…" }: { label?: string }) {
  return (
    <div className="flex items-center gap-3 py-12 justify-center df-small">
      <Loader2 className="w-5 h-5 animate-spin" style={{ color: "var(--df-accent)" }} />
      {label}
    </div>
  );
}

export function Skeleton({ className = "" }: { className?: string }) {
  return <div className={`df-skeleton ${className}`} aria-hidden />;
}

export function SearchInput({ value, onChange, placeholder }: { value: string; onChange: (v: string) => void; placeholder: string }) {
  return (
    <div className="relative w-full sm:w-[20rem]">
      <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-[var(--df-muted)] pointer-events-none" />
      <input value={value} onChange={(e) => onChange(e.target.value)} placeholder={placeholder} aria-label={placeholder} className="df-input is--search" />
      {value && (
        <button type="button" onClick={() => onChange("")} className="absolute right-2.5 top-1/2 -translate-y-1/2 p-1 text-[var(--df-muted)] hover:text-[var(--df-text)]" aria-label="Effacer">
          <X className="w-4 h-4" />
        </button>
      )}
    </div>
  );
}

export function EmptyState({ icon: Icon, title, hint, action }: { icon: LucideIcon; title: string; hint?: React.ReactNode; action?: React.ReactNode }) {
  return (
    <div className="px-6 py-14 flex flex-col items-center text-center gap-3">
      <span className="df-pageicon">
        <Icon />
      </span>
      <p className="df-h-s mt-1">{title}</p>
      {hint && <p className="df-small max-w-[28rem]">{hint}</p>}
      {action && <div className="pt-2">{action}</div>}
    </div>
  );
}

export function ArrowChip() {
  return (
    <span className="df-arrow">
      <ArrowUpRight className="w-4 h-4" />
    </span>
  );
}

/** Pagination : les boutons gardent leur libellé quand ils sont désactivés. `page` commence à 1. */
export function Pager({ page, pages, total, onPage }: { page: number; pages: number; total: string; onPage: (p: number) => void }) {
  return (
    <div className="df-pager">
      <button type="button" className="df-btn is--small" disabled={page <= 1} onClick={() => onPage(page - 1)}>
        <ChevronLeft className="df-btn__icon" /> <span className="hidden sm:inline">Précédent</span>
      </button>
      <span className="df-small text-center">
        Page {page} sur {Math.max(pages, 1)} · {total}
      </span>
      <button type="button" className="df-btn is--small" disabled={page >= pages} onClick={() => onPage(page + 1)}>
        <span className="hidden sm:inline">Suivant</span> <ChevronRight className="df-btn__icon" />
      </button>
    </div>
  );
}

// ───────── Messages ─────────
export type ToastKind = "success" | "error" | "info";
export type ToastMsg = { kind: ToastKind; text: string } | null;

export function Toast({ toast, onClose }: { toast: ToastMsg; onClose: () => void }) {
  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(onClose, 5000);
    return () => clearTimeout(t);
  }, [toast, onClose]);
  if (!toast) return null;
  const { icon: Icon, color } = {
    success: { icon: CheckCircle2, color: "var(--df-aqua)" },
    error: { icon: AlertTriangle, color: "var(--df-coral)" },
    info: { icon: Info, color: "var(--df-sky)" },
  }[toast.kind];
  return (
    <Portal>
      <div role="status" className="df-toast">
        <Icon className="w-5 h-5 shrink-0" style={{ color }} />
        <span className="min-w-0 break-words">{toast.text}</span>
        <button type="button" onClick={onClose} className="df-iconbtn !w-8 !h-8" aria-label="Fermer">
          <X className="w-4 h-4" />
        </button>
      </div>
    </Portal>
  );
}

// ───────── Fenêtres ─────────
/** Ferme une fenêtre ou un tiroir avec la touche Échap. */
export function useEscape(onEscape: () => void) {
  useEffect(() => {
    const handler = (e: KeyboardEvent) => e.key === "Escape" && onEscape();
    window.addEventListener("keydown", handler);
    return () => window.removeEventListener("keydown", handler);
  }, [onEscape]);
}

/** Hors de la page : une fenêtre reste au-dessus du menu, même dans un bloc animé. */
export function Portal({ children }: { children: React.ReactNode }) {
  const [ready, setReady] = useState(false);
  useEffect(() => setReady(true), []);
  return ready ? createPortal(children, document.body) : null;
}

/** Bloque le défilement de la page tant qu'une fenêtre est ouverte. */
function useScrollLock() {
  useEffect(() => {
    const previous = document.documentElement.style.overflow;
    document.documentElement.style.overflow = "hidden";
    return () => {
      document.documentElement.style.overflow = previous;
    };
  }, []);
}

/** Fenêtre : titre, contenu, croix. Échap ou un clic à l'extérieur la ferme. */
export function Dialog({ title, subtitle, wide, onClose, children }: { title: string; subtitle?: React.ReactNode; wide?: boolean; onClose: () => void; children: React.ReactNode }) {
  const titleId = useId();
  useEscape(onClose);
  useScrollLock();
  return (
    <Portal>
      <div className="df-overlay" onClick={onClose} />
      <div className={`df-dialog df-scroll ${wide ? "is--wide" : ""}`} role="dialog" aria-modal="true" aria-labelledby={titleId}>
        <div className="p-6 sm:p-7 flex flex-col gap-5">
          <div className="flex items-start justify-between gap-4">
            <div className="min-w-0 flex flex-col gap-1">
              <h2 id={titleId} className="df-h-m">
                {title}
              </h2>
              {subtitle && <p className="df-small">{subtitle}</p>}
            </div>
            <button type="button" onClick={onClose} className="df-iconbtn" aria-label="Fermer">
              <X />
            </button>
          </div>
          {children}
        </div>
      </div>
    </Portal>
  );
}

export function SubmitButton({ busy, tone = "primary", disabled, children }: { busy: boolean; tone?: "primary" | "warn"; disabled?: boolean; children: React.ReactNode }) {
  return (
    <button type="submit" disabled={busy || disabled} className={`df-btn is--${tone}`}>
      {busy && <Loader2 className="df-btn__icon animate-spin" />}
      {children}
    </button>
  );
}

/** Fenêtre avec formulaire : erreur affichée dedans, boutons Annuler / valider. */
export function Modal({
  subtitle,
  title,
  submitLabel,
  busy,
  error,
  wide,
  onClose,
  onSubmit,
  children,
}: {
  subtitle?: React.ReactNode;
  title: string;
  submitLabel: string;
  busy: boolean;
  error: string | null;
  wide?: boolean;
  onClose: () => void;
  onSubmit: () => void;
  children: React.ReactNode;
}) {
  return (
    <Dialog title={title} subtitle={subtitle} wide={wide} onClose={onClose}>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          onSubmit();
        }}
        className="flex flex-col gap-5"
      >
        {children}
        {error && (
          <p role="alert" className="df-error">
            {error}
          </p>
        )}
        <div className="flex flex-wrap justify-end gap-2 pt-1">
          <button type="button" onClick={onClose} className="df-btn is--ghost">
            Annuler
          </button>
          <SubmitButton busy={busy}>{submitLabel}</SubmitButton>
        </div>
      </form>
    </Dialog>
  );
}

/** Confirmation d'une action importante : le bouton répète l'action. Le focus va sur le bouton sans risque. */
export function ConfirmDialog({
  title,
  body,
  confirmLabel,
  cancelLabel = "Annuler",
  busy,
  tone = "primary",
  onConfirm,
  onClose,
}: {
  title: string;
  body: React.ReactNode;
  confirmLabel: string;
  cancelLabel?: string;
  busy: boolean;
  tone?: "primary" | "warn";
  onConfirm: () => void;
  onClose: () => void;
}) {
  return (
    <Dialog title={title} onClose={onClose}>
      <div className="df-p">{body}</div>
      <div className="flex flex-wrap justify-end gap-2">
        <SafeButton onClick={onClose}>{cancelLabel}</SafeButton>
        <button type="button" onClick={onConfirm} disabled={busy} className={`df-btn is--${tone}`}>
          {busy && <Loader2 className="df-btn__icon animate-spin" />}
          {confirmLabel}
        </button>
      </div>
    </Dialog>
  );
}

function SafeButton({ onClick, children }: { onClick: () => void; children: React.ReactNode }) {
  const ref = useRef<HTMLButtonElement>(null);
  useEffect(() => ref.current?.focus(), []);
  return (
    <button ref={ref} type="button" onClick={onClick} className="df-btn is--ghost">
      {children}
    </button>
  );
}

export function Field({ label, id, hint, error, children }: { label: string; id: string; hint?: React.ReactNode; error?: string | null; children: React.ReactNode }) {
  return (
    <div className="flex flex-col gap-2 min-w-0">
      <label className="df-label" htmlFor={id}>
        {label}
      </label>
      {children}
      {error ? (
        <span className="df-error" role="alert">
          {error}
        </span>
      ) : (
        hint && <span className="df-small">{hint}</span>
      )}
    </div>
  );
}

export function Note({ tone = "info", children }: { tone?: "info" | "warn"; children: React.ReactNode }) {
  const Icon = tone === "warn" ? AlertTriangle : Info;
  return (
    <div className={`df-note ${tone === "warn" ? "is--warn" : ""}`}>
      <Icon />
      <div className="min-w-0">{children}</div>
    </div>
  );
}

/** Pastille de statut : libellé + couleur. `live` : point animé pour ce qui attend une action. */
export function Pill({ meta, live }: { meta: { label: string; pill: string }; live?: boolean }) {
  return (
    <span className={`df-pill ${meta.pill} ${live ? "is--live" : ""}`}>
      <span className="df-pill__dot" />
      {meta.label}
    </span>
  );
}

/** Onglets de filtre avec leur compteur ; la pastille glisse d'un onglet à l'autre. */
export function Segments<T extends string>({ label, value, options, onChange }: { label: string; value: T; options: { id: T; label: string; count?: number }[]; onChange: (id: T) => void }) {
  const pills = useFlipPill<HTMLDivElement>([value, options.map((o) => o.count).join()]);
  return (
    <div ref={pills} className="df-seg" role="group" aria-label={label}>
      <span data-flip-bg className="df-seg__bg" />
      {options.map((option) => (
        <button
          key={option.id}
          type="button"
          aria-pressed={value === option.id}
          data-flip-item
          data-flip-active={value === option.id ? "" : undefined}
          onClick={() => onChange(option.id)}
          className="df-seg__item"
        >
          <span className="df-seg__label">
            {option.label}
            {option.count !== undefined && <span className="df-seg__count">{option.count}</span>}
          </span>
        </button>
      ))}
    </div>
  );
}

/** Ligne de tableau qui s'ouvre au clic et avec la touche Entrée. */
export const rowLink = (open: () => void) => ({
  className: "is--click",
  tabIndex: 0,
  onClick: open,
  onKeyDown: (e: React.KeyboardEvent) => e.key === "Enter" && e.target === e.currentTarget && open(),
});

/** Lignes grises pendant le chargement d'un tableau. */
export function TableSkeleton({ columns, rows = 5 }: { columns: number; rows?: number }) {
  return Array.from({ length: rows }, (_, i) => (
    <tr key={i}>
      <td colSpan={columns}>
        <Skeleton className="h-5 !rounded-lg" />
      </td>
    </tr>
  ));
}
