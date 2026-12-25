"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { ArrowLeft, Ban, CheckCircle2, ClipboardCheck, Loader2, XCircle } from "lucide-react";
import { RollLabel, useEnter } from "@/components/m2/motion";
import { dateTime, ErrorBanner, Skeleton, Toast, type ToastMsg } from "@/components/m2/ui";
import {
  can,
  CONDITION_LABEL,
  exchanges,
  M6Error,
  REASON_LABEL,
  RESTOCKABLE,
  STATUS_META,
  type Exchange,
  type ItemCondition,
} from "@/lib/m6";
import { Field } from "./CreateExchangeDialog";
import { ExchangeStatusBadge, VerificationBadge } from "./ui";

/** Une demande d'échange : son cycle de vie, l'inspection, la décision, et l'action permise à votre rôle. */
export default function ExchangeDetail({ id, roles }: { id: string; roles: string[] }) {
  const [item, setItem] = useState<Exchange | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [toast, setToast] = useState<ToastMsg>(null);

  const load = useCallback(async () => {
    try {
      setItem(await exchanges.get(id));
      setError(null);
    } catch (e) {
      setError(e instanceof M6Error && e.status === 404 ? "Cette demande n'existe pas, ou elle ne vous est pas visible." : e instanceof Error ? e.message : "Erreur inattendue");
    }
  }, [id]);

  useEffect(() => {
    load();
  }, [load]);

  /** Lance une action ; en cas de succès recharge la demande, sinon affiche le message de M6 (409, 403, 503…). */
  const act = async (run: () => Promise<unknown>, done: string) => {
    try {
      await run();
      setToast({ kind: "success", text: done });
      await load();
      return true;
    } catch (e) {
      setToast({ kind: "error", text: e instanceof Error ? e.message : "Erreur inattendue" });
      return false;
    }
  };

  const root = useEnter<HTMLDivElement>();

  return (
    <div ref={root} className="flex flex-col gap-[2.5em] pt-[2em]">
      <Link href="/exchanges" className="df-textlink inline-flex items-center gap-[0.5em] w-fit">
        <ArrowLeft className="w-[1em] h-[1em]" /> Toutes les demandes
      </Link>

      {error && <ErrorBanner message={error} onRetry={load} />}
      {!item && !error && <Skeleton className="h-[24em]" />}

      {item && (
        <>
          <header data-reveal className="flex flex-col md:flex-row md:items-end justify-between gap-[1.5em]">
            <div className="flex flex-col gap-[1em]">
              <span className="df-eyebrow is--aqua">Demande #{item.id}</span>
              <h1 className="df-h-xl">
                Commande {item.orderId} · {item.productId}
              </h1>
              <div className="flex flex-wrap gap-[0.5em]">
                <ExchangeStatusBadge status={item.status} />
                <VerificationBadge value={item.orderVerification} />
              </div>
            </div>
          </header>

          <Lifecycle item={item} />

          <div className="grid grid-cols-1 lg:grid-cols-12 gap-[0.75em]">
            <section data-reveal className="df-card lg:col-span-7 p-[2em] flex flex-col gap-[1.5em]">
              <h2 className="df-h-s">La demande</h2>
              <dl className="m6-kv">
                <dt>Motif</dt>
                <dd>{REASON_LABEL[item.reason]}</dd>
                <dt>Description</dt>
                <dd>{item.description || "—"}</dd>
                <dt>Quantité</dt>
                <dd className="df-mono">{item.quantity}</dd>
                <dt>Taille retournée</dt>
                <dd className="df-mono">{item.returnedSku ?? "—"}</dd>
                <dt>Remplacement</dt>
                <dd className="df-mono">{item.replacementSku ?? item.replacementProductId}</dd>
                <dt>Marchand</dt>
                <dd className="df-mono">{item.merchantId}</dd>
                <dt>Demandeur</dt>
                <dd>{item.requestedBy}</dd>
                <dt>Ouverte le</dt>
                <dd>{dateTime(item.createdAt)}</dd>
              </dl>
              {item.orderVerification === "UNVERIFIED" && (
                <p className="df-small" style={{ color: "var(--df-amber)" }}>
                  M3 était injoignable à la création : la commande n&apos;a pas pu être vérifiée. M6 la revérifie avant toute approbation.
                </p>
              )}
            </section>

            <div className="lg:col-span-5 flex flex-col gap-[0.75em]">
              <section data-reveal className="df-card p-[2em] flex flex-col gap-[1.25em]">
                <h2 className="df-h-s">Inspection du retour</h2>
                {item.inspection ? (
                  <dl className="m6-kv">
                    <dt>État</dt>
                    <dd>{CONDITION_LABEL[item.inspection.itemCondition]}</dd>
                    <dt>Remise en stock</dt>
                    <dd>{item.inspection.restockEligible ? "Oui" : "Non"}</dd>
                    <dt>Notes</dt>
                    <dd>{item.inspection.notes || "—"}</dd>
                    <dt>Inspecteur</dt>
                    <dd>{item.inspection.inspectorAgentId}</dd>
                    <dt>Le</dt>
                    <dd>{dateTime(item.inspection.inspectedAt)}</dd>
                  </dl>
                ) : (
                  <p className="df-small">Pas encore inspecté.</p>
                )}
              </section>

              {item.decidedBy && (
                <section data-reveal className="df-card p-[2em] flex flex-col gap-[1.25em]">
                  <h2 className="df-h-s">Décision</h2>
                  <dl className="m6-kv">
                    <dt>Résultat</dt>
                    <dd>{STATUS_META[item.status].label}</dd>
                    <dt>Par</dt>
                    <dd>{item.decidedBy}</dd>
                    <dt>Motif</dt>
                    <dd>{item.decisionReason || "—"}</dd>
                    <dt>Le</dt>
                    <dd>{dateTime(item.decidedAt)}</dd>
                  </dl>
                </section>
              )}
            </div>
          </div>

          <Actions item={item} roles={roles} act={act} />
        </>
      )}

      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}

/** Demande → Inspection → Décision, coloré selon l'avancement. */
function Lifecycle({ item }: { item: Exchange }) {
  const stage = { PENDING_VERIFICATION: 0, INSPECTED: 1, APPROVED: 2, REJECTED: 2, CANCELLED: 2 }[item.status];
  const steps = ["Demande ouverte", "Retour inspecté", item.status === "CANCELLED" ? "Annulée" : item.status === "REJECTED" ? "Refusée" : "Approuvée"];
  const color = STATUS_META[item.status].color;
  return (
    <div data-reveal className="m6-steps" style={{ ["--c" as string]: color }}>
      {steps.map((label, i) => {
        const skipped = item.status === "CANCELLED" && i === 1 && !item.inspection;
        const state = i < stage ? (skipped ? "" : "is--done") : i === stage ? "is--current" : "";
        return (
          <div key={label} className={`m6-step ${state}`}>
            <span className="m6-step__bar" />
            <span className="m6-step__label">
              {i + 1}. {skipped ? "Pas d'inspection" : label}
            </span>
          </div>
        );
      })}
    </div>
  );
}

type Act = (run: () => Promise<unknown>, done: string) => Promise<boolean>;

/** Ce que votre rôle peut faire à ce stade (mêmes règles que M6 ; le backend refuse de toute façon le reste). */
function Actions({ item, roles, act }: { item: Exchange; roles: string[]; act: Act }) {
  const pending = item.status === "PENDING_VERIFICATION";
  const inspected = item.status === "INSPECTED";
  const showInspect = pending && can.inspect(roles);
  const showApprove = inspected && can.decide(roles);
  const showReject = (pending || inspected) && can.decide(roles);
  const showCancel = pending && can.cancel(roles);

  if (!showInspect && !showApprove && !showReject && !showCancel) {
    const final = ["APPROVED", "REJECTED", "CANCELLED"].includes(item.status);
    return (
      <p data-reveal className="df-small">
        {final ? "Demande clôturée : plus aucune action possible." : "Aucune action pour votre rôle à cette étape."}
      </p>
    );
  }

  return (
    <section data-reveal className="flex flex-col gap-[1em]">
      <span className="df-eyebrow">Actions possibles pour vous</span>
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-[0.75em]">
        {showInspect && <InspectForm item={item} act={act} />}
        {showApprove && <ApproveForm item={item} act={act} />}
        {showReject && <ReasonForm kind="reject" item={item} act={act} />}
        {showCancel && <ReasonForm kind="cancel" item={item} act={act} />}
      </div>
    </section>
  );
}

function InspectForm({ item, act }: { item: Exchange; act: Act }) {
  const [condition, setCondition] = useState<ItemCondition>("INTACT_SEALED");
  const [restock, setRestock] = useState(true);
  const [notes, setNotes] = useState("");
  const [busy, setBusy] = useState(false);
  const restockable = RESTOCKABLE.includes(condition);

  return (
    <form
      className="df-card p-[1.75em] flex flex-col gap-[1.25em]"
      onSubmit={async (e) => {
        e.preventDefault();
        setBusy(true);
        await act(
          () => exchanges.inspect(item.id, { itemCondition: condition, restockEligible: restockable && restock, notes: notes.trim() || undefined }),
          "Inspection enregistrée"
        );
        setBusy(false);
      }}
    >
      <h3 className="df-h-s flex items-center gap-[0.5em]">
        <ClipboardCheck className="w-[1.1em] h-[1.1em]" /> Inspecter le retour
      </h3>
      <Field label="État de l'article" id="condition">
        <select id="condition" value={condition} onChange={(e) => setCondition(e.target.value as ItemCondition)} className="df-input m6-select">
          {Object.entries(CONDITION_LABEL).map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </select>
      </Field>
      <label className={`m6-check ${restockable ? "" : "is--disabled"}`}>
        <input type="checkbox" checked={restockable && restock} disabled={!restockable} onChange={(e) => setRestock(e.target.checked)} />
        Remettre l&apos;article en stock {restockable ? "" : "(seulement s'il est intact)"}
      </label>
      <Field label="Notes" id="notes">
        <textarea id="notes" rows={2} maxLength={1000} value={notes} onChange={(e) => setNotes(e.target.value)} className="df-input" placeholder="Emballage d'origine, scellé intact" />
      </Field>
      <button type="submit" disabled={busy} className="df-btn is--primary self-start">
        {busy && <Loader2 className="df-btn__icon animate-spin" />}
        <RollLabel>Enregistrer l&apos;inspection</RollLabel>
      </button>
    </form>
  );
}

function ApproveForm({ item, act }: { item: Exchange; act: Act }) {
  const [comment, setComment] = useState("");
  const [busy, setBusy] = useState(false);
  return (
    <form
      className="df-card p-[1.75em] flex flex-col gap-[1.25em]"
      onSubmit={async (e) => {
        e.preventDefault();
        setBusy(true);
        await act(() => exchanges.approve(item.id, comment.trim() || undefined), "Échange approuvé : le remplacement va être expédié");
        setBusy(false);
      }}
    >
      <h3 className="df-h-s flex items-center gap-[0.5em]">
        <CheckCircle2 className="w-[1.1em] h-[1.1em]" style={{ color: "var(--df-aqua)" }} /> Approuver l&apos;échange
      </h3>
      <p className="df-small">
        Le remplacement <span className="df-mono">{item.replacementProductId}</span> ×{item.quantity} sort du stock de M1 et sera expédié. L&apos;article retourné est remis en stock si l&apos;inspection le permet.
      </p>
      <Field label="Commentaire (facultatif)" id="comment">
        <input id="comment" maxLength={500} value={comment} onChange={(e) => setComment(e.target.value)} className="df-input" placeholder="Article intact, remplacement accordé" />
      </Field>
      <button type="submit" disabled={busy} className="df-btn is--primary self-start">
        {busy && <Loader2 className="df-btn__icon animate-spin" />}
        <RollLabel>Approuver</RollLabel>
      </button>
    </form>
  );
}

function ReasonForm({ kind, item, act }: { kind: "reject" | "cancel"; item: Exchange; act: Act }) {
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const reject = kind === "reject";
  return (
    <form
      className="df-card p-[1.75em] flex flex-col gap-[1.25em]"
      onSubmit={async (e) => {
        e.preventDefault();
        setBusy(true);
        const ok = await act(
          () => (reject ? exchanges.reject(item.id, reason.trim()) : exchanges.cancel(item.id, reason.trim() || undefined)),
          reject ? "Échange refusé" : "Demande annulée"
        );
        if (ok) setReason("");
        setBusy(false);
      }}
    >
      <h3 className="df-h-s flex items-center gap-[0.5em]">
        {reject ? <XCircle className="w-[1.1em] h-[1.1em]" style={{ color: "var(--df-coral)" }} /> : <Ban className="w-[1.1em] h-[1.1em]" />}
        {reject ? "Refuser l'échange" : "Annuler la demande"}
      </h3>
      <Field label={reject ? "Motif du refus (obligatoire)" : "Motif (facultatif)"} id={`${kind}-reason`}>
        <input
          id={`${kind}-reason`}
          required={reject}
          maxLength={500}
          value={reason}
          onChange={(e) => setReason(e.target.value)}
          className="df-input"
          placeholder={reject ? "Article abîmé par le client" : "Le client garde finalement l'article"}
        />
      </Field>
      <button type="submit" disabled={busy} className={`df-btn ${reject ? "is--warn" : "is--ghost"} self-start`}>
        {busy && <Loader2 className="df-btn__icon animate-spin" />}
        <RollLabel>{reject ? "Refuser" : "Annuler la demande"}</RollLabel>
      </button>
    </form>
  );
}
