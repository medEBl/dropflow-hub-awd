"use client";

import { useMemo, useRef, useState } from "react";
import { ArrowDownLeft, ArrowUpRight, Banknote, Coins, Landmark, TrendingUp } from "lucide-react";
import { toDate } from "@/lib/format";
import { AreaChart, type Point } from "@/components/ui/charts";
import { useLoad, useSubmit } from "@/components/ui/hooks";
import { ConfirmDialog, dateTime, EmptyState, ErrorBanner, Field, Modal, Pager, Pill, plural, Skeleton, StatCard, tnd, Toast, type ToastMsg } from "@/components/ui/kit";
import { CountUp } from "@/components/ui/motion";
import { m5, movementLabel, parseAmount, PAYOUT_META, type Movement, type Payout } from "@/lib/m5";

const PAGE_SIZE = 10;
const day = (iso: string) => toDate(iso).toLocaleDateString("fr-FR", { day: "numeric", month: "short" });

/** Solde (ou total des gains) après chaque jour de mouvement, du plus ancien au plus récent. */
function curve(history: Movement[]): Point[] {
  const byDay = new Map<string, number>();
  let sum = 0;
  [...history].reverse().forEach((m) => byDay.set(day(m.createdAt), (sum += m.amount)));
  return Array.from(byDay, ([label, value]) => ({ label, value }));
}

export default function OwnerFinance({ kind, ownerId, name }: { kind: "merchant" | "supplier"; ownerId: string; name: string }) {
  const seller = kind === "merchant";
  const { data, error, reload } = useLoad(
    async () => {
      const [wallet, history, payouts] = await Promise.all([m5.wallet(ownerId), m5.history(kind, ownerId), seller ? m5.payouts() : []]);
      return { wallet, history, payouts };
    },
    { key: ownerId, every: 15000 }
  );
  const [asking, setAsking] = useState(false);
  const [editing, setEditing] = useState<Payout | null>(null);
  const [cancelling, setCancelling] = useState<Payout | null>(null);
  const [page, setPage] = useState(1);
  const [toast, setToast] = useState<ToastMsg>(null);
  const points = useMemo(() => curve(data?.history ?? []), [data]);

  if (error && !data) return <ErrorBanner message={error} onRetry={reload} />;
  if (!data) return <Skeleton className="h-96" />;

  const balance = data.wallet?.availableBalance ?? 0;
  const earned = data.wallet?.totalEarnings ?? 0;
  const sales = data.history.filter((m) => m.transactionType === "MERCHANT_EARNING" || m.transactionType === "SUPPLIER_EARNING");
  const waiting = data.payouts.filter((p) => p.status === "REQUESTED").reduce((sum, p) => sum + p.amount, 0);
  const pages = Math.max(1, Math.ceil(data.history.length / PAGE_SIZE));
  const current = Math.min(page, pages);

  return (
    <>
      <div className="grid lg:grid-cols-[minmax(0,1.1fr)_minmax(0,1fr)] gap-6">
        <section data-reveal className="df-wallet">
          <div>
            <p className="df-wallet__label">{seller ? "Solde disponible" : "Total de vos gains"}</p>
            <p className="df-wallet__amount">
              <CountUp value={seller ? balance : earned} decimals={2} suffix=" TND" />
            </p>
          </div>
          <div className="flex flex-wrap items-end justify-between gap-4">
            <span className="df-wallet__label">{name}</span>
            {seller && (
              <button type="button" className="df-btn !bg-white !text-[#7c1d2c] !border-white" disabled={balance <= 0} onClick={() => setAsking(true)}>
                <Landmark className="df-btn__icon" /> Demander un virement
              </button>
            )}
          </div>
        </section>
        <div className="grid sm:grid-cols-2 gap-4">
          <StatCard label="Commandes payées" value={sales.length} icon={Coins} color="var(--df-aqua)" />
          <StatCard label="Gain moyen" value={sales.length ? sales.reduce((s, m) => s + m.amount, 0) / sales.length : 0} decimals={2} suffix=" TND" icon={TrendingUp} hint="Par commande" />
          {seller ? (
            <>
              <StatCard label="Total gagné" value={earned} decimals={2} suffix=" TND" icon={Banknote} color="var(--df-sky)" />
              <StatCard label="Virements en attente" value={waiting} decimals={2} suffix=" TND" icon={Landmark} color="var(--df-amber)" />
            </>
          ) : (
            <p className="df-card p-5 df-p sm:col-span-2">Votre part vous est versée directement à chaque livraison. Vous n&apos;avez rien à demander.</p>
          )}
        </div>
      </div>

      {points.length > 1 && (
        <section data-reveal className="df-card p-6 flex flex-col gap-5">
          <h2 className="df-h-s">{seller ? "Évolution de votre solde" : "Évolution de vos gains"}</h2>
          <AreaChart points={points} title={seller ? "Solde en dinars" : "Gains cumulés en dinars"} format={tnd} />
        </section>
      )}

      {data.payouts.length > 0 && (
        <section data-reveal className="df-card overflow-hidden">
          <h2 className="df-h-s p-6 pb-3">Mes virements</h2>
          <div className="overflow-x-auto">
            <table className="df-table">
              <thead>
                <tr>
                  <th>Demandé le</th>
                  <th>Compte</th>
                  <th>Statut</th>
                  <th className="!text-right">Montant</th>
                </tr>
              </thead>
              <tbody>
                {data.payouts.map((p) => (
                  <tr key={p.id}>
                    <td>{dateTime(p.requestedAt)}</td>
                    <td data-label="Compte" className="max-w-[16rem]">
                      <p className="truncate">{p.paymentDetails ?? "—"}</p>
                      {p.status === "REQUESTED" && (
                        <button type="button" className="df-btn is--small mt-2" onClick={() => setEditing(p)}>
                          Changer le compte
                        </button>
                      )}
                    </td>
                    <td data-label="Statut">
                      <Pill meta={PAYOUT_META[p.status]} live={p.status === "REQUESTED"} />
                      {p.note && <p className="df-small mt-1">{p.note}</p>}
                      {p.status === "REQUESTED" && (
                        <button type="button" className="df-btn is--small is--ghost mt-2 !flex" onClick={() => setCancelling(p)}>
                          Annuler
                        </button>
                      )}
                    </td>
                    <td data-label="Montant" className="text-right font-bold">
                      {tnd(p.amount)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}

      <section data-reveal className="df-card overflow-hidden">
        <h2 className="df-h-s p-6 pb-3">Historique</h2>
        {data.history.length === 0 ? (
          <EmptyState icon={Coins} title="Pas encore de gains" hint="Votre premier gain apparaîtra ici dès qu'une commande sera livrée." />
        ) : (
          <ul>
            {data.history.slice((current - 1) * PAGE_SIZE, current * PAGE_SIZE).map((m, i) => {
              const income = m.amount >= 0;
              return (
                <li key={i} className="grid grid-cols-[auto_minmax(0,1fr)_auto] items-center gap-4 px-6 py-4 border-t border-[var(--df-line)]">
                  <span className="grid place-items-center w-10 h-10 rounded-xl" style={{ color: income ? "var(--df-aqua)" : "var(--df-coral)", background: income ? "var(--df-aqua-soft)" : "var(--df-coral-soft)" }}>
                    {income ? <ArrowDownLeft className="w-5 h-5" /> : <ArrowUpRight className="w-5 h-5" />}
                  </span>
                  <span className="min-w-0">
                    <b className="block text-[0.9375rem]">{movementLabel(m)}</b>
                    <span className="df-small">
                      {m.orderId ? `Commande #${m.orderId}, ` : ""}
                      {dateTime(m.createdAt)}
                    </span>
                  </span>
                  <b className="whitespace-nowrap">
                    {m.amount > 0 && "+"}
                    {tnd(m.amount)}
                  </b>
                </li>
              );
            })}
          </ul>
        )}
        {pages > 1 && <Pager page={current} pages={pages} total={plural(data.history.length, "mouvement")} onPage={setPage} />}
      </section>

      {asking && (
        <PayoutDialog
          balance={balance}
          onClose={() => setAsking(false)}
          onDone={(amount) => {
            setAsking(false);
            setToast({ kind: "success", text: `Virement de ${tnd(amount)} demandé` });
            reload();
          }}
        />
      )}
      {editing && (
        <AccountDialog
          payout={editing}
          onClose={() => setEditing(null)}
          onDone={() => {
            setEditing(null);
            setToast({ kind: "success", text: "Compte modifié" });
            reload();
          }}
        />
      )}
      {cancelling && (
        <CancelPayoutDialog
          payout={cancelling}
          onClose={() => setCancelling(null)}
          onDone={() => {
            setCancelling(null);
            setToast({ kind: "success", text: `${tnd(cancelling.amount)} remis dans votre solde` });
            reload();
          }}
        />
      )}
      <Toast toast={toast} onClose={() => setToast(null)} />
    </>
  );
}

function AccountDialog({ payout, onClose, onDone }: { payout: Payout; onClose: () => void; onDone: () => void }) {
  const [account, setAccount] = useState(payout.paymentDetails ?? "");
  const { busy, error, submit } = useSubmit(() => m5.updatePayout(payout.id, { paymentMethod: payout.paymentMethod ?? "BANK_TRANSFER", paymentDetails: account.trim() }), onDone);
  return (
    <Modal title="Changer le compte" subtitle={`Virement de ${tnd(payout.amount)}. Pour changer le montant, annulez puis refaites la demande.`} submitLabel="Enregistrer" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <Field label="RIB du compte qui reçoit l'argent" id="payout-new-account">
        <input id="payout-new-account" required autoFocus maxLength={255} value={account} onChange={(e) => setAccount(e.target.value)} className="df-input" autoComplete="off" />
      </Field>
    </Modal>
  );
}

function CancelPayoutDialog({ payout, onClose, onDone }: { payout: Payout; onClose: () => void; onDone: () => void }) {
  const { busy, error, submit } = useSubmit(() => m5.cancelPayout(payout.id), onDone);
  return (
    <ConfirmDialog
      title={`Annuler le virement de ${tnd(payout.amount)} ?`}
      body={error ?? "Le montant revient tout de suite dans votre solde."}
      confirmLabel="Annuler le virement"
      cancelLabel="Garder"
      tone="warn"
      busy={busy}
      onConfirm={submit}
      onClose={onClose}
    />
  );
}

function PayoutDialog({ balance, onClose, onDone }: { balance: number; onClose: () => void; onDone: (amount: number) => void }) {
  const [amount, setAmount] = useState("");
  const [account, setAccount] = useState("");
  // Même clé si l'envoi est relancé après une coupure : le montant n'est jamais retiré deux fois.
  const key = useRef<{ request: string; value: string } | null>(null);
  const value = parseAmount(amount);
  const { busy, error, submit } = useSubmit(
    async () => {
      if (Number.isNaN(value)) throw new Error("Entrez un montant, par exemple 50 ou 50,25.");
      if (value > balance) throw new Error(`Votre solde disponible est de ${tnd(balance)}.`);
      const request = `${value}|${account.trim()}`;
      if (key.current?.request !== request) key.current = { request, value: crypto.randomUUID() };
      await m5.requestPayout({ amount: value, paymentMethod: "BANK_TRANSFER", paymentDetails: account.trim(), idempotencyKey: key.current.value });
    },
    () => onDone(value)
  );
  return (
    <Modal title="Demander un virement" subtitle={`Solde disponible : ${tnd(balance)}`} submitLabel="Envoyer la demande" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <Field label="Montant (TND)" id="payout-amount">
        <div className="flex gap-2">
          <input id="payout-amount" required autoFocus inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} placeholder="50" className="df-input" />
          <button type="button" className="df-btn" onClick={() => setAmount(String(Math.floor(balance * 100) / 100))}>
            Tout
          </button>
        </div>
      </Field>
      <Field label="RIB du compte qui reçoit l'argent" id="payout-account">
        <input id="payout-account" required maxLength={255} value={account} onChange={(e) => setAccount(e.target.value)} className="df-input" autoComplete="off" />
      </Field>
    </Modal>
  );
}
