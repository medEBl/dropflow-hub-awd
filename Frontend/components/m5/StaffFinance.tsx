"use client";

import { useState } from "react";
import { Banknote, CheckCircle2, Coins, Landmark, PackageCheck, Percent, Plus } from "lucide-react";
import { number } from "@/lib/format";
import { ShareBar } from "@/components/ui/charts";
import { useLoad, useSubmit } from "@/components/ui/hooks";
import { ConfirmDialog, dateTime, EmptyState, ErrorBanner, Field, Modal, Pill, Segments, Skeleton, StatCard, TableSkeleton, tnd, Toast, type ToastMsg } from "@/components/ui/kit";
import { PersonName } from "@/components/ui/people";
import { isoDay, m5, parseAmount, PAYOUT_META, type CommissionRule, type CommissionRuleType, type Payout } from "@/lib/m5";

type Range = "7" | "30" | "90" | "custom";

/** Vue de l'équipe : ventes et partage sur une période, virements à décider, commission. */
export default function StaffFinance() {
  const [settling, setSettling] = useState(false);
  const [version, setVersion] = useState(0);
  const [toast, setToast] = useState<ToastMsg>(null);
  const success = (text: string) => setToast({ kind: "success", text });
  return (
    <>
      <Report version={version} />
      <Payouts onDone={success} />
      <div className="grid lg:grid-cols-[minmax(0,1.6fr)_minmax(0,1fr)] gap-6 items-start">
        <Commission onDone={success} />
        <section data-reveal className="df-card p-6 flex flex-col items-start gap-4">
          <h2 className="df-h-s">Une commande n&apos;est pas payée ?</h2>
          <p className="df-p">Le partage se fait tout seul à la livraison. Si une commande livrée manque, réglez-la ici.</p>
          <button type="button" className="df-btn" onClick={() => setSettling(true)}>
            <Coins className="df-btn__icon" /> Régler une commande
          </button>
        </section>
      </div>
      {settling && (
        <SettleDialog
          onClose={() => setSettling(false)}
          onDone={(text) => {
            setSettling(false);
            setVersion((v) => v + 1);
            success(text);
          }}
        />
      )}
      <Toast toast={toast} onClose={() => setToast(null)} />
    </>
  );
}

function Report({ version }: { version: number }) {
  const today = new Date();
  const [range, setRange] = useState<Range>("30");
  const [custom, setCustom] = useState({ from: isoDay(new Date(today.getFullYear(), today.getMonth(), 1)), to: isoDay(today) });
  const { from, to } = range === "custom" ? custom : { from: isoDay(new Date(today.getFullYear(), today.getMonth(), today.getDate() - Number(range) + 1)), to: isoDay(today) };
  const { data, error, reload } = useLoad(() => m5.report(from, to), { key: [from, to, version].join("|"), every: 15000 });
  return (
    <section className="flex flex-col gap-4">
      <div className="df-toolbar">
        <Segments
          label="Période"
          value={range}
          onChange={setRange}
          options={[
            { id: "7", label: "7 jours" },
            { id: "30", label: "30 jours" },
            { id: "90", label: "3 mois" },
            { id: "custom", label: "Choisir" },
          ]}
        />
        {range === "custom" && (
          <div className="flex items-center gap-2">
            <input type="date" aria-label="Du" value={custom.from} max={custom.to} onChange={(e) => e.target.value && setCustom({ ...custom, from: e.target.value })} className="df-input" />
            <span className="df-small">au</span>
            <input type="date" aria-label="Au" value={custom.to} min={custom.from} onChange={(e) => e.target.value && setCustom({ ...custom, to: e.target.value })} className="df-input" />
          </div>
        )}
      </div>
      {error ? (
        <ErrorBanner message={error} onRetry={reload} />
      ) : (
        <div className="grid lg:grid-cols-[minmax(0,1fr)_minmax(0,1.2fr)] gap-6">
          <div className="grid sm:grid-cols-2 lg:grid-cols-1 gap-4">
            <StatCard label="Ventes livrées" value={data && data.totalSales} decimals={2} suffix=" TND" icon={Banknote} />
            <StatCard label="Commandes payées" value={data && data.settledOrders} icon={PackageCheck} color="var(--df-aqua)" />
          </div>
          <div data-reveal className="df-card p-6 flex flex-col gap-5">
            <h2 className="df-h-s">Partage des ventes</h2>
            {data ? (
              <ShareBar
                format={tnd}
                parts={[
                  { label: "Fournisseurs", value: data.totalSupplierShare, color: "var(--df-chart-1)" },
                  { label: "Vendeurs", value: data.netProfit, color: "var(--df-chart-3)" },
                  { label: "Commission de la plateforme", value: data.totalCommission, color: "var(--df-chart-4)" },
                ]}
              />
            ) : (
              <Skeleton className="h-32" />
            )}
          </div>
        </div>
      )}
    </section>
  );
}

type PayoutFilter = "REQUESTED" | "APPROVED" | "REJECTED" | "ALL";

function Payouts({ onDone }: { onDone: (text: string) => void }) {
  const [filter, setFilter] = useState<PayoutFilter>("REQUESTED");
  const { data, error, reload } = useLoad(() => m5.payouts(), { every: 10000 });
  const [deciding, setDeciding] = useState<{ payout: Payout; decision: "approve" | "reject" } | null>(null);
  const inFilter = (p: Payout, f: PayoutFilter) => f === "ALL" || p.status === f || (f === "APPROVED" && p.status === "PAID");
  const count = (f: PayoutFilter) => data?.filter((p) => inFilter(p, f)).length;
  const visible = data?.filter((p) => inFilter(p, filter)) ?? [];
  return (
    <section className="flex flex-col gap-4">
      <div className="df-toolbar">
        <h2 className="df-h-m">Demandes de virement</h2>
        <Segments
          label="Statut"
          value={filter}
          onChange={setFilter}
          options={[
            { id: "REQUESTED", label: "À décider", count: count("REQUESTED") },
            { id: "APPROVED", label: "Approuvées", count: count("APPROVED") },
            { id: "REJECTED", label: "Refusées", count: count("REJECTED") },
            { id: "ALL", label: "Toutes", count: count("ALL") },
          ]}
        />
      </div>
      {error && <ErrorBanner message={error} onRetry={reload} />}
      <div className="df-card overflow-hidden">
        {data && visible.length === 0 ? (
          <EmptyState icon={filter === "REQUESTED" ? CheckCircle2 : Landmark} title={filter === "REQUESTED" ? "Aucun virement à décider" : "Aucune demande"} />
        ) : (
          <div className="overflow-x-auto">
            <table className="df-table">
              <thead>
                <tr>
                  <th>Vendeur</th>
                  <th>Compte</th>
                  <th>Montant</th>
                  <th>Statut</th>
                  <th>
                    <span className="sr-only">Décision</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {!data && !error && <TableSkeleton columns={5} rows={3} />}
                {visible.map((p) => (
                  <tr key={p.id}>
                    <td>
                      <b>
                        <PersonName id={p.merchantId} />
                      </b>
                      <p className="df-small">{dateTime(p.requestedAt)}</p>
                    </td>
                    <td data-label="Compte" className="max-w-[16rem] truncate">{p.paymentDetails ?? "—"}</td>
                    <td data-label="Montant" className="font-bold">{tnd(p.amount)}</td>
                    <td data-label="Statut">
                      <Pill meta={PAYOUT_META[p.status]} live={p.status === "REQUESTED"} />
                      {p.note && <p className="df-small mt-1">{p.note}</p>}
                    </td>
                    <td>
                      {p.status === "REQUESTED" && (
                        <div className="df-actions !flex-nowrap">
                          <button type="button" className="df-btn is--small" onClick={() => setDeciding({ payout: p, decision: "reject" })}>
                            Refuser
                          </button>
                          <button type="button" className="df-btn is--primary is--small" onClick={() => setDeciding({ payout: p, decision: "approve" })}>
                            Approuver
                          </button>
                        </div>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
      {deciding && (
        <DecideDialog
          {...deciding}
          onClose={() => setDeciding(null)}
          onDone={() => {
            onDone(deciding.decision === "approve" ? "Virement approuvé" : "Virement refusé, le montant est rendu au vendeur");
            setDeciding(null);
            reload();
          }}
        />
      )}
    </section>
  );
}

function DecideDialog({ payout, decision, onClose, onDone }: { payout: Payout; decision: "approve" | "reject"; onClose: () => void; onDone: () => void }) {
  const reject = decision === "reject";
  const [note, setNote] = useState("");
  const { busy, error, submit } = useSubmit(() => m5.decidePayout(payout.id, decision, note.trim()), onDone);
  return (
    <Modal
      title={reject ? "Refuser ce virement ?" : "Approuver ce virement ?"}
      subtitle={
        <>
          {tnd(payout.amount)} pour <PersonName id={payout.merchantId} />
        </>
      }
      submitLabel={reject ? "Refuser le virement" : "Approuver le virement"}
      busy={busy}
      error={error}
      onClose={onClose}
      onSubmit={submit}
    >
      {!reject && (
        <p className="df-p">
          Compte : <b className="text-[var(--df-text)]">{payout.paymentDetails ?? "non précisé"}</b>
        </p>
      )}
      <Field label={reject ? "Raison, visible par le vendeur" : "Remarque (facultatif)"} id="payout-note">
        <input id="payout-note" autoFocus required={reject} maxLength={500} value={note} onChange={(e) => setNote(e.target.value)} className="df-input" />
      </Field>
    </Modal>
  );
}

function SettleDialog({ onClose, onDone }: { onClose: () => void; onDone: (text: string) => void }) {
  const [orderId, setOrderId] = useState("");
  const [cod, setCod] = useState("");
  const { busy, error, submit } = useSubmit(
    async () => {
      const id = orderId.trim().replace(/^#/, "");
      const amount = parseAmount(cod);
      if (!/^[1-9]\d{0,14}$/.test(id)) throw new Error("Entrez le numéro de la commande, par exemple 1042.");
      if (Number.isNaN(amount)) throw new Error("Entrez le montant encaissé, par exemple 129 ou 129,50.");
      return m5.settle(Number(id), amount);
    },
    (s) => onDone(`Commande #${s.orderId} réglée : ${tnd(s.merchantEarning)} pour le vendeur, ${tnd(s.supplierEarning)} pour le fournisseur`)
  );
  return (
    <Modal title="Régler une commande livrée" submitLabel="Régler la commande" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <div className="grid sm:grid-cols-2 gap-4">
        <Field label="Numéro de commande" id="settle-order">
          <input id="settle-order" required autoFocus inputMode="numeric" value={orderId} onChange={(e) => setOrderId(e.target.value)} className="df-input" />
        </Field>
        <Field label="Montant encaissé (TND)" id="settle-cod">
          <input id="settle-cod" required inputMode="decimal" value={cod} onChange={(e) => setCod(e.target.value)} className="df-input" />
        </Field>
      </div>
    </Modal>
  );
}

const BASIS: Record<CommissionRuleType, string> = { MARGIN: "Bénéfice du vendeur", SALE: "Prix de vente" };

function Commission({ onDone }: { onDone: (text: string) => void }) {
  const { data, error, reload } = useLoad(m5.rules);
  const [adding, setAdding] = useState(false);
  const [editing, setEditing] = useState<CommissionRule | null>(null);
  const [removing, setRemoving] = useState<CommissionRule | null>(null);
  const remove = useSubmit(
    () => m5.removeRule(removing!.id),
    () => {
      setRemoving(null);
      onDone("Taux supprimé");
      reload();
    }
  );
  const today = isoDay(new Date());
  const active = data?.filter((r) => r.validFrom <= today).sort((a, b) => b.validFrom.localeCompare(a.validFrom) || b.id - a.id)[0];
  return (
    <section data-reveal className="df-card overflow-hidden">
      <div className="flex flex-wrap items-center justify-between gap-4 p-6 pb-3">
        <h2 className="df-h-s">Commission de la plateforme</h2>
        <button type="button" className="df-btn is--small" onClick={() => setAdding(true)}>
          <Plus className="df-btn__icon" /> Changer le taux
        </button>
      </div>
      {error ? (
        <div className="p-6 pt-0">
          <ErrorBanner message={error} onRetry={reload} />
        </div>
      ) : data?.length === 0 ? (
        <EmptyState icon={Percent} title="Taux par défaut" hint="Aucun taux n'a encore été choisi. Le taux de départ s'applique au bénéfice du vendeur." />
      ) : (
        <div className="overflow-x-auto">
          <table className="df-table">
            <thead>
              <tr>
                <th>Taux</th>
                <th>Calculé sur</th>
                <th>À partir du</th>
              </tr>
            </thead>
            <tbody>
              {!data && <TableSkeleton columns={3} rows={2} />}
              {data?.map((r) => (
                <tr key={r.id}>
                  <td className="font-bold">
                    {number(r.rate * 100, { maximumFractionDigits: 2 })} % {r.id === active?.id && <Pill meta={{ label: "Actuel", pill: "is--imported" }} />}
                  </td>
                  <td data-label="Calculé sur">{BASIS[r.type]}</td>
                  <td data-label="À partir du">
                    {r.validFrom.split("-").reverse().join("/")}
                    {r.validFrom > today && (
                      <span className="inline-flex gap-2 ml-3">
                        <button type="button" className="df-btn is--small" onClick={() => setEditing(r)}>
                          Modifier
                        </button>
                        <button type="button" className="df-btn is--small is--ghost" onClick={() => setRemoving(r)}>
                          Supprimer
                        </button>
                      </span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {(adding || editing) && (
        <RuleDialog
          today={today}
          rule={editing}
          onClose={() => {
            setAdding(false);
            setEditing(null);
          }}
          onDone={() => {
            setAdding(false);
            setEditing(null);
            onDone("Taux enregistré");
            reload();
          }}
        />
      )}
      {removing && (
        <ConfirmDialog
          title="Supprimer ce taux ?"
          body={remove.error ?? "Il n'a pas encore commencé : aucune commande n'est concernée."}
          confirmLabel="Supprimer"
          tone="warn"
          busy={remove.busy}
          onConfirm={remove.submit}
          onClose={() => setRemoving(null)}
        />
      )}
    </section>
  );
}

function RuleDialog({ today, rule, onClose, onDone }: { today: string; rule: CommissionRule | null; onClose: () => void; onDone: () => void }) {
  const [type, setType] = useState<CommissionRuleType>(rule?.type ?? "MARGIN");
  const [percent, setPercent] = useState(rule ? String(Number((rule.rate * 100).toFixed(2))) : "");
  const [validFrom, setValidFrom] = useState(rule?.validFrom ?? today);
  const value = parseAmount(percent);
  const { busy, error, submit } = useSubmit(async () => {
    if (Number.isNaN(value) || value > 100) throw new Error("Entrez un taux entre 0,01 et 100 %.");
    const body = { type, rate: Number((value / 100).toFixed(4)), validFrom };
    await (rule ? m5.updateRule(rule.id, body) : m5.addRule(body));
  }, onDone);
  return (
    <Modal title="Changer la commission" subtitle="Les commandes déjà payées ne changent pas." submitLabel="Enregistrer" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <div className="grid sm:grid-cols-2 gap-3" role="group" aria-label="Calculée sur">
        {(Object.keys(BASIS) as CommissionRuleType[]).map((t) => (
          <button key={t} type="button" className="df-choice" aria-pressed={type === t} onClick={() => setType(t)}>
            <b className="block">{BASIS[t]}</b>
            <span className="df-small">{t === "MARGIN" ? "Prix de vente moins prix de gros" : "Tout ce que le client paie"}</span>
          </button>
        ))}
      </div>
      <div className="grid sm:grid-cols-2 gap-4">
        <Field label="Taux (%)" id="rule-rate">
          <input id="rule-rate" required autoFocus inputMode="decimal" value={percent} onChange={(e) => setPercent(e.target.value)} placeholder="10" className="df-input" />
        </Field>
        <Field label="À partir du" id="rule-from">
          <input id="rule-from" type="date" required min={today} value={validFrom} onChange={(e) => setValidFrom(e.target.value)} className="df-input" />
        </Field>
      </div>
    </Modal>
  );
}
