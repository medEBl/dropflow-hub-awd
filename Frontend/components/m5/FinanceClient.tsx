"use client";

import { useCallback, useEffect, useState } from "react";
import { AlertTriangle, BadgeDollarSign, RefreshCw, Wallet } from "lucide-react";
import { getPlatformCommissions, M5Error, type PlatformCommissionResponse } from "@/lib/m5";

const MERCHANT_ROLES = ["MERCHANT", "ECOMMERCANT"];
const SUPPLIER_ROLES = ["SUPPLIER", "FOURNISSEUR"];

export default function FinanceClient({ roles }: { roles: string[] }) {
  const isAdmin = roles.includes("ADMIN");
  const isMerchant = roles.some((role) => MERCHANT_ROLES.includes(role));
  const isSupplier = roles.some((role) => SUPPLIER_ROLES.includes(role));
  const [commissions, setCommissions] = useState<PlatformCommissionResponse | null>(null);
  const [error, setError] = useState<{ status: number; message: string } | null>(null);
  const [loading, setLoading] = useState(false);

  const loadCommissions = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setCommissions(await getPlatformCommissions());
    } catch (cause) {
      setCommissions(null);
      setError(cause instanceof M5Error ? { status: cause.status, message: cause.message } : { status: 0, message: "Erreur inattendue." });
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    if (isAdmin) void loadCommissions();
  }, [isAdmin, loadCommissions]);

  return (
    <div className="space-y-6">
      <section className="rounded-2xl border border-slate-700 bg-slate-800/80 p-6">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div>
            <p className="text-xs font-semibold uppercase tracking-[0.16em] text-teal-300">M5 · Transaction Service</p>
            <h1 className="mt-2 text-2xl font-bold text-white">Finances</h1>
            <p className="mt-2 max-w-2xl text-sm text-slate-300">Données financières lues depuis le service M5 ; aucun montant n’est calculé dans le navigateur.</p>
          </div>
          <span className="rounded-lg border border-slate-600 bg-slate-900 px-3 py-1.5 text-xs font-medium text-slate-200">{roles.join(" · ")}</span>
        </div>
      </section>

      {isAdmin && (
        <section className="rounded-2xl border border-slate-700 bg-slate-800/80 p-6">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2 className="flex items-center gap-2 text-base font-semibold text-white">
              <BadgeDollarSign className="h-5 w-5 text-teal-300" />
              Commissions plateforme
            </h2>
            <button
              type="button"
              onClick={() => void loadCommissions()}
              disabled={loading}
              className="inline-flex items-center gap-2 rounded-lg border border-slate-600 bg-slate-900 px-3 py-2 text-xs font-medium text-slate-200 hover:border-teal-500 disabled:opacity-50"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
              Actualiser
            </button>
          </div>
          {loading && <p className="mt-5 text-sm text-slate-400">Chargement des données M5…</p>}
          {error && (
            <div role="alert" className="mt-5 flex items-start gap-3 rounded-xl border border-amber-700/60 bg-amber-950/30 p-4 text-sm text-amber-200">
              <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
              <p>HTTP {error.status || "—"} · {error.message}</p>
            </div>
          )}
          {commissions && !loading && (
            <div className="mt-5">
              <p className="text-xs uppercase tracking-wider text-slate-400">Total déclaré par M5</p>
              <p className="mt-1 font-mono text-3xl font-semibold text-white">{commissions.totalCommissions} DT</p>
            </div>
          )}
        </section>
      )}

      {(isMerchant || isSupplier) && (
        <section className="rounded-2xl border border-amber-800/70 bg-amber-950/20 p-6">
          <h2 className="flex items-center gap-2 text-base font-semibold text-amber-100">
            <Wallet className="h-5 w-5 text-amber-300" />
            Wallet, historique et payouts indisponibles
          </h2>
          <p className="mt-3 text-sm leading-6 text-amber-100/80">
            Keycloak identifie actuellement les comptes métier par des chaînes, tandis que M5 attend un identifiant wallet numérique.
            L’accès reste fermé jusqu’à validation d’une correspondance persistante avec un wallet existant. Aucun identifiant ni wallet n’est généré automatiquement.
          </p>
        </section>
      )}
    </div>
  );
}
