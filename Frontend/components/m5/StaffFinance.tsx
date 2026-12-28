"use client";

import { useCallback, useState } from "react";
import { m5, type CommissionRuleType, type Payout, type PayoutStatus } from "@/lib/m5";
import {
  buttonClass, dateTime, Failure, Figure, inputClass, messageOf, money, Panel, parseAmount, secondaryButtonClass,
  StatusPill, Table, useLoad,
} from "./ui";

/** Date locale AAAA-MM-JJ (toISOString donnerait la veille juste après minuit). */
const day = (date: Date) =>
  `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;

export default function StaffFinance() {
  const [version, setVersion] = useState(0);
  return (
    <>
      <Report key={`report-${version}`} />
      <Payouts />
      <Settle onDone={() => setVersion((value) => value + 1)} />
      <Rules />
    </>
  );
}

function Report() {
  const now = new Date();
  const [from, setFrom] = useState(day(new Date(now.getFullYear(), now.getMonth(), 1)));
  const [to, setTo] = useState(day(now));
  const load = useCallback(() => m5.report(from, to), [from, to]);
  const { data, error, reload } = useLoad(load);

  return (
    <Panel
      title="Rapport financier"
      action={
        <div className="flex flex-wrap gap-3">
          <label className="text-xs text-slate-300">Du
            <input type="date" value={from} max={to} onChange={(e) => e.target.value && setFrom(e.target.value)} className={inputClass} />
          </label>
          <label className="text-xs text-slate-300">Au
            <input type="date" value={to} min={from} onChange={(e) => e.target.value && setTo(e.target.value)} className={inputClass} />
          </label>
        </div>
      }
    >
      {error ? (
        <Failure message={error} onRetry={() => void reload()} />
      ) : data ? (
        <div className="grid gap-6 sm:grid-cols-2 lg:grid-cols-5">
          <Figure label="Commandes réglées" value={String(data.settledOrders)} />
          <Figure label="Ventes" value={money(data.totalSales)} />
          <Figure label="Part fournisseurs" value={money(data.totalSupplierShare)} />
          <Figure label="Commission plateforme" value={money(data.totalCommission)} />
          <Figure label="Bénéfice marchands" value={money(data.netProfit)} />
        </div>
      ) : (
        <p className="text-sm text-slate-400">Chargement du rapport…</p>
      )}
    </Panel>
  );
}

function Payouts() {
  const [status, setStatus] = useState<PayoutStatus | "">("REQUESTED");
  const load = useCallback(() => m5.payouts(status || undefined), [status]);
  const { data, error, reload } = useLoad(load);

  return (
    <Panel
      title="Demandes de retrait"
      action={
        <label className="text-xs text-slate-300">Statut
          <select value={status} onChange={(e) => setStatus(e.target.value as PayoutStatus | "")} className={inputClass}>
            <option value="REQUESTED">En attente</option>
            <option value="APPROVED">Approuvés</option>
            <option value="REJECTED">Rejetés</option>
            <option value="">Tous</option>
          </select>
        </label>
      }
    >
      {error ? (
        <Failure message={error} onRetry={() => void reload()} />
      ) : !data ? (
        <p className="text-sm text-slate-400">Chargement des retraits…</p>
      ) : data.length === 0 ? (
        <p className="text-sm text-slate-300">Aucune demande avec ce statut.</p>
      ) : (
        <Table head={["Date", "Marchand", "Montant", "Compte", "Statut", "Décision"]}>
          {data.map((payout) => <PayoutRow key={payout.id} payout={payout} onDone={reload} />)}
        </Table>
      )}
    </Panel>
  );
}

function PayoutRow({ payout, onDone }: { payout: Payout; onDone: () => Promise<void> }) {
  const [rejecting, setRejecting] = useState(false);
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function decide(decision: "approve" | "reject") {
    setBusy(true);
    setError(null);
    try {
      await m5.decidePayout(payout.id, decision, note.trim());
      await onDone();
    } catch (cause) {
      setError(messageOf(cause));
    } finally {
      setBusy(false);
    }
  }

  return (
    <tr>
      <td className="whitespace-nowrap py-2.5 pr-4">{dateTime(payout.requestedAt)}</td>
      <td className="py-2.5 pr-4">{payout.merchantId}</td>
      <td className="whitespace-nowrap py-2.5 pr-4 tabular-nums">{money(payout.amount)}</td>
      <td className="py-2.5 pr-4 text-slate-400">{payout.paymentDetails ?? "—"}</td>
      <td className="py-2.5 pr-4"><StatusPill status={payout.status} /></td>
      <td className="py-2.5">
        {payout.status !== "REQUESTED" ? (
          <span className="text-slate-400">{payout.note ?? "—"}</span>
        ) : rejecting ? (
          <div className="flex flex-wrap items-end gap-2">
            <label className="text-xs text-slate-300">Motif du rejet
              <input autoFocus maxLength={500} value={note} onChange={(e) => setNote(e.target.value)} className={inputClass} />
            </label>
            <button type="button" disabled={busy} onClick={() => void decide("reject")} className={secondaryButtonClass}>Confirmer le rejet</button>
            <button type="button" disabled={busy} onClick={() => setRejecting(false)} className={secondaryButtonClass}>Annuler</button>
          </div>
        ) : (
          <div className="flex gap-2">
            <button type="button" disabled={busy} onClick={() => void decide("approve")} className={buttonClass}>Approuver</button>
            <button type="button" disabled={busy} onClick={() => setRejecting(true)} className={secondaryButtonClass}>Rejeter</button>
          </div>
        )}
        {error && <p role="alert" className="mt-2 text-xs text-amber-200">{error}</p>}
      </td>
    </tr>
  );
}

function Settle({ onDone }: { onDone: () => void }) {
  const [orderId, setOrderId] = useState("");
  const [cod, setCod] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [result, setResult] = useState<string | null>(null);

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    setResult(null);
    const amount = parseAmount(cod);
    if (!/^[1-9]\d{0,14}$/.test(orderId.trim())) return setError("Indiquez le numéro de la commande, par exemple 1042.");
    if (Number.isNaN(amount)) return setError("Indiquez le montant encaissé, par exemple 129 ou 129,50.");
    setBusy(true);
    setError(null);
    try {
      const done = await m5.settle(Number(orderId.trim()), amount);
      setResult(
        `Commande ${done.orderId} réglée : fournisseur ${money(done.supplierEarning)}, plateforme ${money(done.platformCommission)}, marchand ${money(done.merchantEarning)}.`
      );
      onDone();
    } catch (cause) {
      setError(messageOf(cause));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Panel title="Régler une commande livrée">
      <p className="mb-4 text-sm text-slate-400">
        Le règlement est automatique à la livraison. Ce formulaire sert si l’événement de M4 n’est pas arrivé.
      </p>
      <form onSubmit={submit} noValidate className="grid items-end gap-4 sm:grid-cols-[1fr_1fr_auto]">
        <label className="text-sm text-slate-300">Numéro de commande
          <input inputMode="numeric" value={orderId} onChange={(e) => { setOrderId(e.target.value); setError(null); }} className={inputClass} />
        </label>
        <label className="text-sm text-slate-300">Montant encaissé (DT)
          <input inputMode="decimal" value={cod} onChange={(e) => { setCod(e.target.value); setError(null); }} className={inputClass} />
        </label>
        <button type="submit" disabled={busy} className={buttonClass}>{busy ? "Règlement…" : "Régler la commande"}</button>
      </form>
      {error && <div className="mt-4"><Failure message={error} /></div>}
      {result && <p role="status" className="mt-4 text-sm text-teal-200">{result}</p>}
    </Panel>
  );
}

function Rules() {
  const load = useCallback(() => m5.rules(), []);
  const { data, error, reload } = useLoad(load);
  const [type, setType] = useState<CommissionRuleType>("MARGIN");
  const [percent, setPercent] = useState("");
  const [validFrom, setValidFrom] = useState(day(new Date()));
  const [busy, setBusy] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    const value = parseAmount(percent);
    if (Number.isNaN(value) || value > 100) return setFormError("Indiquez un taux entre 0,01 et 100 %.");
    setBusy(true);
    setFormError(null);
    try {
      await m5.addRule({ type, rate: Number((value / 100).toFixed(4)), validFrom });
      setPercent("");
      await reload();
    } catch (cause) {
      setFormError(messageOf(cause));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Panel title="Règles de commission">
      {error ? (
        <Failure message={error} onRetry={() => void reload()} />
      ) : data && data.length > 0 ? (
        <Table head={["À partir du", "Taux", "Calculé sur"]}>
          {data.map((rule) => (
            <tr key={rule.id}>
              <td className="py-2.5 pr-4">{rule.validFrom.split("-").reverse().join("/")}</td>
              <td className="py-2.5 pr-4 tabular-nums">{(rule.rate * 100).toLocaleString("fr-FR", { maximumFractionDigits: 2 })} %</td>
              <td className="py-2.5 pr-4">{rule.type === "SALE" ? "Montant de la vente" : "Marge"}</td>
            </tr>
          ))}
        </Table>
      ) : data ? (
        <p className="text-sm text-slate-300">Aucune règle enregistrée : le taux configuré dans M5 s’applique à la marge.</p>
      ) : (
        <p className="text-sm text-slate-400">Chargement des règles…</p>
      )}
      <form onSubmit={submit} noValidate className="mt-6 grid items-end gap-4 sm:grid-cols-[1fr_8rem_1fr_auto]">
        <label className="text-sm text-slate-300">Calculée sur
          <select value={type} onChange={(e) => setType(e.target.value as CommissionRuleType)} className={inputClass}>
            <option value="MARGIN">Marge</option>
            <option value="SALE">Montant de la vente</option>
          </select>
        </label>
        <label className="text-sm text-slate-300">Taux (%)
          <input inputMode="decimal" value={percent} onChange={(e) => { setPercent(e.target.value); setFormError(null); }} className={inputClass} />
        </label>
        <label className="text-sm text-slate-300">À partir du
          <input type="date" min={day(new Date())} value={validFrom} onChange={(e) => setValidFrom(e.target.value)} className={inputClass} />
        </label>
        <button type="submit" disabled={busy || !validFrom} className={buttonClass}>Ajouter la règle</button>
      </form>
      {formError && <div className="mt-4"><Failure message={formError} /></div>}
    </Panel>
  );
}
