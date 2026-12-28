"use client";

import { useCallback, useRef, useState } from "react";
import { m5, type Movement } from "@/lib/m5";
import {
  buttonClass, dateTime, Failure, Figure, inputClass, messageOf, money, Panel, parseAmount, StatusPill, Table, useLoad,
} from "./ui";

const LABELS: Record<string, string> = {
  SUPPLIER_EARNING: "Part fournisseur",
  MERCHANT_EARNING: "Bénéfice de vente",
  PLATFORM_COMMISSION: "Commission plateforme",
  REFUND: "Remboursement",
  RESERVATION: "Retrait demandé",
  PAID: "Retrait payé",
  REJECTED: "Retrait rejeté",
  CANCELLED: "Retrait annulé",
};

function label(movement: Movement) {
  const key = movement.payoutId ? movement.status : movement.transactionType;
  return (key && LABELS[key]) || key || "Mouvement";
}

export default function OwnerFinance({ kind, ownerId }: { kind: "merchant" | "supplier"; ownerId: string }) {
  const merchant = kind === "merchant";
  const load = useCallback(
    async () => {
      const [wallet, history, payouts] = await Promise.all([
        m5.wallet(ownerId),
        m5.history(kind, ownerId),
        merchant ? m5.payouts() : Promise.resolve([]),
      ]);
      return { wallet, history, payouts };
    },
    [kind, merchant, ownerId]
  );
  const { data, error, reload } = useLoad(load);

  const title = merchant ? "Mon wallet marchand" : "Mon wallet fournisseur";
  if (error) return <Panel title={title}><Failure message={error} onRetry={() => void reload()} /></Panel>;
  if (!data) return <Panel title={title}><p className="text-sm text-slate-400">Chargement du wallet…</p></Panel>;

  return (
    <>
      <Panel title={title}>
        {data.wallet ? (
          <div className="grid gap-6 sm:grid-cols-2">
            {merchant && <Figure label="Solde disponible" value={money(data.wallet.availableBalance)} />}
            <Figure label="Total des gains" value={money(data.wallet.totalEarnings)} />
          </div>
        ) : (
          <p className="text-sm text-slate-300">Votre wallet sera créé à la livraison de votre première commande.</p>
        )}
        {!merchant && data.wallet && (
          <p className="mt-4 text-sm text-slate-400">Votre part vous est versée directement à la livraison.</p>
        )}
      </Panel>

      {merchant && data.wallet && <PayoutForm balance={data.wallet.availableBalance} onDone={reload} />}

      {merchant && data.payouts.length > 0 && (
        <Panel title="Mes retraits">
          <Table head={["Date", "Montant", "Statut", "Note"]}>
            {data.payouts.map((payout) => (
              <tr key={payout.id}>
                <td className="whitespace-nowrap py-2.5 pr-4">{dateTime(payout.requestedAt)}</td>
                <td className="whitespace-nowrap py-2.5 pr-4 tabular-nums">{money(payout.amount)}</td>
                <td className="py-2.5 pr-4"><StatusPill status={payout.status} /></td>
                <td className="py-2.5 pr-4 text-slate-400">{payout.note ?? "—"}</td>
              </tr>
            ))}
          </Table>
        </Panel>
      )}

      <Panel title="Historique">
        {data.history.length === 0 ? (
          <p className="text-sm text-slate-300">Aucun mouvement pour l’instant.</p>
        ) : (
          <Table head={["Date", "Mouvement", "Référence", "Montant"]}>
            {data.history.map((movement, index) => (
              <tr key={index}>
                <td className="whitespace-nowrap py-2.5 pr-4">{dateTime(movement.createdAt)}</td>
                <td className="py-2.5 pr-4">{label(movement)}</td>
                <td className="whitespace-nowrap py-2.5 pr-4 text-slate-400">
                  {movement.payoutId ? `Retrait ${movement.payoutId}` : `Commande ${movement.orderId}`}
                </td>
                <td className="whitespace-nowrap py-2.5 pr-4 tabular-nums">{money(movement.amount)}</td>
              </tr>
            ))}
          </Table>
        )}
      </Panel>
    </>
  );
}

function PayoutForm({ balance, onDone }: { balance: number; onDone: () => Promise<void> }) {
  const [amount, setAmount] = useState("");
  const [details, setDetails] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [sending, setSending] = useState(false);
  // Même clé si l'envoi est relancé après une erreur réseau : M5 ne retire jamais deux fois
  const key = useRef<{ request: string; value: string } | null>(null);

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    const value = parseAmount(amount);
    if (Number.isNaN(value)) return setError("Indiquez un montant positif, par exemple 50 ou 50,25.");
    if (value > balance) return setError(`Le solde disponible est de ${money(balance)}.`);
    if (!details.trim()) return setError("Indiquez le RIB ou le compte qui recevra le virement.");
    const request = `${value}|${details.trim()}`;
    if (key.current?.request !== request) key.current = { request, value: crypto.randomUUID() };
    setSending(true);
    setError(null);
    try {
      await m5.requestPayout({
        amount: value,
        paymentMethod: "BANK_TRANSFER",
        paymentDetails: details.trim(),
        idempotencyKey: key.current.value,
      });
      key.current = null;
      setAmount("");
      await onDone();
    } catch (cause) {
      setError(messageOf(cause));
    } finally {
      setSending(false);
    }
  }

  return (
    <Panel title="Demander un retrait">
      <form onSubmit={submit} noValidate className="grid items-end gap-4 sm:grid-cols-[10rem_1fr_auto]">
        <label className="text-sm text-slate-300">
          Montant (DT)
          <input inputMode="decimal" value={amount} onChange={(e) => { setAmount(e.target.value); setError(null); }} className={inputClass} />
        </label>
        <label className="text-sm text-slate-300">
          RIB ou compte
          <input maxLength={255} value={details} onChange={(e) => { setDetails(e.target.value); setError(null); }} className={inputClass} />
        </label>
        <button type="submit" disabled={sending} className={buttonClass}>{sending ? "Envoi…" : "Demander le retrait"}</button>
      </form>
      {error && <div className="mt-4"><Failure message={error} /></div>}
    </Panel>
  );
}
