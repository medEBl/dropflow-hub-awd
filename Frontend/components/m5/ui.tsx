"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { AlertTriangle } from "lucide-react";
import type { PayoutStatus } from "@/lib/m5";

export const inputClass =
  "mt-1 w-full rounded-lg border border-slate-600 bg-slate-900 px-3 py-2 text-sm text-white focus:border-teal-500 focus:outline-none focus-visible:ring-2 focus-visible:ring-teal-500";
export const buttonClass =
  "inline-flex min-h-10 items-center justify-center rounded-lg bg-teal-700 px-4 py-2 text-sm font-medium text-white hover:bg-teal-600 focus-visible:outline focus-visible:outline-2 focus-visible:outline-teal-400 disabled:opacity-50";
export const secondaryButtonClass =
  "inline-flex min-h-10 items-center justify-center rounded-lg border border-slate-600 bg-slate-900 px-4 py-2 text-sm font-medium text-slate-200 hover:border-teal-500 focus-visible:outline focus-visible:outline-2 focus-visible:outline-teal-400 disabled:opacity-50";

export const money = (value: number) =>
  `${value.toLocaleString("fr-FR", { minimumFractionDigits: 2, maximumFractionDigits: 2 })} DT`;
export const dateTime = (value: string) =>
  new Date(value).toLocaleString("fr-FR", { dateStyle: "short", timeStyle: "short" });
export const messageOf = (cause: unknown) => (cause instanceof Error ? cause.message : "Erreur inattendue.");
/** "12,50" ou "12.50" ; NaN si ce n'est pas un montant positif avec deux décimales au plus. */
export const parseAmount = (value: string) =>
  /^\d{1,10}([.,]\d{1,2})?$/.test(value.trim()) ? Number(value.trim().replace(",", ".")) || NaN : NaN;

export function useLoad<T>(load: () => Promise<T>) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const latest = useRef(0);
  const reload = useCallback(async () => {
    const request = ++latest.current; // une réponse lente ne remplace pas une plus récente
    setLoading(true);
    try {
      const result = await load();
      if (request !== latest.current) return;
      setData(result);
      setError(null);
    } catch (cause) {
      if (request === latest.current) setError(messageOf(cause));
    } finally {
      if (request === latest.current) setLoading(false);
    }
  }, [load]);
  useEffect(() => {
    void reload();
  }, [reload]);
  return { data, error, loading, reload };
}

export function Panel({ title, action, children }: { title: string; action?: React.ReactNode; children: React.ReactNode }) {
  return (
    <section className="rounded-2xl border border-slate-700 bg-slate-800/80 p-6">
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-base font-semibold text-white">{title}</h2>
        {action}
      </div>
      {children}
    </section>
  );
}

export function Failure({ message, onRetry }: { message: string; onRetry?: () => void }) {
  return (
    <div role="alert" className="flex flex-wrap items-center gap-3 rounded-xl border border-amber-700/60 bg-amber-950/30 p-4 text-sm text-amber-200">
      <AlertTriangle className="h-4 w-4 shrink-0" />
      <p className="min-w-0 flex-1 break-words">{message}</p>
      {onRetry && (
        <button type="button" onClick={onRetry} className={secondaryButtonClass}>
          Réessayer
        </button>
      )}
    </div>
  );
}

export function Figure({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <p className="text-xs text-slate-400">{label}</p>
      <p className="mt-1 text-xl font-semibold tabular-nums text-white">{value}</p>
    </div>
  );
}

const STATUS: Record<PayoutStatus, [string, string]> = {
  REQUESTED: ["En attente", "text-amber-200 border-amber-700"],
  APPROVED: ["Approuvé", "text-teal-200 border-teal-700"],
  PAID: ["Payé", "text-emerald-200 border-emerald-700"],
  REJECTED: ["Rejeté", "text-red-200 border-red-800"],
  CANCELLED: ["Annulé", "text-slate-300 border-slate-600"],
};

export function StatusPill({ status }: { status: PayoutStatus }) {
  const [label, tone] = STATUS[status];
  return <span className={`whitespace-nowrap rounded border px-2 py-0.5 text-xs ${tone}`}>{label}</span>;
}

export function Table({ head, children }: { head: string[]; children: React.ReactNode }) {
  return (
    <div className="overflow-x-auto">
      <table className="w-full text-left text-sm text-slate-200">
        <thead className="text-xs text-slate-400">
          <tr>{head.map((label) => <th key={label} scope="col" className="whitespace-nowrap py-2 pr-4 font-medium">{label}</th>)}</tr>
        </thead>
        <tbody className="divide-y divide-slate-700/60">{children}</tbody>
      </table>
    </div>
  );
}
