"use client";

import { useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { ArrowRight, Ban, CheckCircle2, ClipboardCheck, PackageOpen, Pencil, Trash2, XCircle } from "lucide-react";
import { ItemName, useProducts } from "@/components/m1/catalog";
import { variantLabel } from "@/components/m1/ui";
import type { Product } from "@/lib/m1";
import { useLoad, useSubmit } from "@/components/ui/hooks";
import { ConfirmDialog, dateTime, ErrorBanner, Field, Modal, Note, PageHeader, Skeleton, Steps, Toast, type ToastMsg } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { PersonName, UserName } from "@/components/ui/people";
import { ApiError } from "@/lib/http";
import { can, CONDITION_LABEL, exchanges, REASON_LABEL, RESTOCKABLE, STATUS_META, type Exchange, type ExchangeReason, type ItemCondition } from "@/lib/m6";
import { hasRole, type CurrentUser } from "@/lib/roles";
import { ExchangeStatusBadge } from "./ui";

type Action = "inspect" | "approve" | "reject" | "cancel";

/** Une demande d'échange : l'article, le contrôle, la décision, et ce que le compte peut faire maintenant. */
export default function ExchangeDetail({ id, user }: { id: string; user: CurrentUser }) {
  const { data: item, error, reload } = useLoad(
    () =>
      exchanges.get(id).catch((e) => {
        throw e instanceof ApiError && e.status === 404 ? new Error("Cette demande n'existe pas.") : e;
      }),
    { key: id, every: 10000 }
  );
  const [action, setAction] = useState<Action | null>(null);
  const [toast, setToast] = useState<ToastMsg>(null);
  const [editing, setEditing] = useState(false);
  const [removing, setRemoving] = useState(false);
  const router = useRouter();
  const remove = useSubmit(() => exchanges.remove(Number(id)), () => router.push("/exchanges"));
  const known = useProducts(item ? [item.productId, item.replacementProductId] : []);
  const root = useEnter<HTMLDivElement>();

  if (error && !item) return <ErrorBanner message={error} onRetry={reload} />;
  if (!item) return <Skeleton className="h-[28rem]" />;

  const pending = item.status === "PENDING_VERIFICATION";
  const inspected = item.status === "INSPECTED";
  const product = known.get(item.productId);
  // Le remplacement est soit une variante du même produit, soit un autre produit.
  const replacementSku = item.replacementSku ?? (item.replacementProductId === item.productId ? item.returnedSku : item.replacementProductId);
  const done = (text: string) => {
    setAction(null);
    setToast({ kind: "success", text });
    reload();
  };

  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader
        title={`Échange #${item.id}`}
        actions={
          <>
            {pending && can.cancel(user.roles) && (
              <>
                <button type="button" className="df-btn is--ghost" onClick={() => setAction("cancel")}>
                  Annuler la demande
                </button>
                <button type="button" className="df-btn is--ghost" onClick={() => setRemoving(true)}>
                  <Trash2 className="df-btn__icon" /> Supprimer
                </button>
                <button type="button" className="df-btn" onClick={() => setEditing(true)}>
                  <Pencil className="df-btn__icon" /> Modifier
                </button>
              </>
            )}
            {(pending || inspected) && can.decide(user.roles) && (
              <button type="button" className="df-btn is--warn" onClick={() => setAction("reject")}>
                <XCircle className="df-btn__icon" /> Refuser
              </button>
            )}
            {pending && can.inspect(user.roles) && (
              <button type="button" className="df-btn is--primary" onClick={() => setAction("inspect")}>
                <ClipboardCheck className="df-btn__icon" /> Contrôler l&apos;article
              </button>
            )}
            {inspected && can.decide(user.roles) && (
              <button type="button" className="df-btn is--primary" onClick={() => setAction("approve")}>
                <CheckCircle2 className="df-btn__icon" /> Approuver l&apos;échange
              </button>
            )}
          </>
        }
      >
        <div className="flex flex-wrap items-center gap-3 pt-1">
          <ExchangeStatusBadge status={item.status} />
          <span className="df-small">Demandé le {dateTime(item.createdAt)}</span>
        </div>
      </PageHeader>
      {item.orderVerification === "UNVERIFIED" && (pending || inspected) && <Note tone="warn">La commande n&apos;a pas encore pu être vérifiée. Elle le sera automatiquement avant l&apos;approbation.</Note>}
      <section data-reveal className="df-card p-6">
        <Progress item={item} />
      </section>

      <section data-reveal className="df-card p-6 grid md:grid-cols-[1fr_auto_1fr] items-center gap-6">
        <div className="flex flex-col gap-3 min-w-0">
          <span className="df-small">Article retourné, quantité {item.quantity}</span>
          <ItemName product={product} sku={item.returnedSku} fallback={item.productId} />
        </div>
        <span className="df-pageicon rotate-90 md:rotate-0">
          <ArrowRight />
        </span>
        <div className="flex flex-col gap-3 min-w-0">
          <span className="df-small">Remplacé par</span>
          <ItemName product={known.get(item.replacementProductId) ?? product} sku={replacementSku} fallback={item.replacementProductId} />
        </div>
      </section>

      <div className="grid lg:grid-cols-2 gap-6 items-start">
        <section data-reveal className="df-card p-6 flex flex-col gap-5">
          <h2 className="df-h-s">La demande</h2>
          <dl className="df-kv">
            <dt>Raison</dt>
            <dd>{REASON_LABEL[item.reason]}</dd>
            {item.description && (
              <>
                <dt>Explication</dt>
                <dd>{item.description}</dd>
              </>
            )}
            <dt>Commande</dt>
            <dd>
              <Link href={`/orders/${item.orderId}`} className="df-idlink">
                #{item.orderId}
              </Link>
            </dd>
            {!hasRole(user.roles, "MERCHANT") && (
              <>
                <dt>Vendeur</dt>
                <dd>
                  <PersonName id={item.merchantId} />
                </dd>
              </>
            )}
            <dt>Demandé par</dt>
            <dd>
              <UserName login={item.requestedBy} user={user} />
            </dd>
          </dl>
        </section>
        <section data-reveal className="df-card p-6 flex flex-col gap-5">
          <h2 className="df-h-s">Contrôle et décision</h2>
          {!item.inspection && !item.decidedBy && <p className="df-p">L&apos;article sera contrôlé dès son retour.</p>}
          <dl className="df-kv">
            {item.inspection && (
              <>
                <dt>État de l&apos;article</dt>
                <dd>{CONDITION_LABEL[item.inspection.itemCondition]}</dd>
                <dt>Remis en vente</dt>
                <dd>{item.inspection.restockEligible ? "Oui" : "Non"}</dd>
                {item.inspection.notes && (
                  <>
                    <dt>Remarque</dt>
                    <dd>{item.inspection.notes}</dd>
                  </>
                )}
                <dt>Contrôlé par</dt>
                <dd>
                  <UserName login={item.inspection.inspectorAgentId} user={user} />, {dateTime(item.inspection.inspectedAt)}
                </dd>
              </>
            )}
            {item.decidedBy && (
              <>
                <dt>Décision</dt>
                <dd>{STATUS_META[item.status].label}</dd>
                {item.decisionReason && (
                  <>
                    <dt>Commentaire</dt>
                    <dd>{item.decisionReason}</dd>
                  </>
                )}
                <dt>Décidé par</dt>
                <dd>
                  <UserName login={item.decidedBy} user={user} />, {dateTime(item.decidedAt)}
                </dd>
              </>
            )}
          </dl>
        </section>
      </div>

      {editing && (
        <EditDialog
          item={item}
          product={product}
          onClose={() => setEditing(false)}
          onDone={() => {
            setEditing(false);
            done("Demande modifiée");
          }}
        />
      )}
      {removing && (
        <ConfirmDialog
          title={`Supprimer l'échange #${item.id} ?`}
          body={remove.error ?? "Seulement pour une demande faite par erreur : elle disparaîtra définitivement. Pour garder une trace, annulez-la plutôt."}
          confirmLabel="Supprimer"
          cancelLabel="Garder"
          tone="warn"
          busy={remove.busy}
          onConfirm={remove.submit}
          onClose={() => setRemoving(false)}
        />
      )}
      {action === "inspect" && <InspectDialog item={item} onClose={() => setAction(null)} onDone={() => done("Contrôle enregistré")} />}
      {action && action !== "inspect" && <DecideDialog item={item} action={action} onClose={() => setAction(null)} onDone={done} />}
      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}

/** Corriger la demande tant que l'article n'est pas revenu. */
function EditDialog({ item, product, onClose, onDone }: { item: Exchange; product?: Product; onClose: () => void; onDone: () => void }) {
  const same = item.replacementProductId === item.productId;
  const [reason, setReason] = useState<ExchangeReason>(item.reason);
  const [quantity, setQuantity] = useState(item.quantity);
  const [replacement, setReplacement] = useState(same ? "" : item.replacementProductId);
  const [description, setDescription] = useState(item.description ?? "");
  const { busy, error, submit } = useSubmit(
    () => exchanges.update(item.id, { reason, quantity, description: description.trim() || undefined, replacementProductId: replacement.trim() || undefined }),
    onDone
  );
  const variants = product?.variants.filter((v) => v.sku === replacement || (v.active && v.sku !== item.returnedSku)) ?? [];
  // Un remplacement qui n'est pas une variante de ce produit reste modifiable à la main.
  const listed = !!product && (replacement === "" || variants.some((v) => v.sku === replacement));
  return (
    <Modal title="Modifier la demande" submitLabel="Enregistrer" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <div className="grid sm:grid-cols-2 gap-4">
        <Field label="Raison" id="edit-reason">
          <select id="edit-reason" value={reason} onChange={(e) => setReason(e.target.value as ExchangeReason)} className="df-input df-select">
            {Object.entries(REASON_LABEL).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Quantité" id="edit-qty">
          <input id="edit-qty" type="number" required min={1} max={100} value={quantity || ""} onChange={(e) => setQuantity(Number(e.target.value))} className="df-input" />
        </Field>
      </div>
      <Field label="Remplacer par" id="edit-replacement" hint={listed ? undefined : "Laissez vide pour envoyer le même article."}>
        {listed ? (
          <select id="edit-replacement" value={replacement} onChange={(e) => setReplacement(e.target.value)} className="df-input df-select">
            <option value="">Le même article</option>
            {variants.map((v) => (
              <option key={v.sku} value={v.sku} disabled={v.sku !== replacement && (v.availableStock ?? 0) < quantity}>
                {variantLabel(v)}
              </option>
            ))}
          </select>
        ) : (
          <input id="edit-replacement" maxLength={64} value={replacement} onChange={(e) => setReplacement(e.target.value)} className="df-input" />
        )}
      </Field>
      <Field label="Expliquez le problème (facultatif)" id="edit-description">
        <textarea id="edit-description" rows={3} maxLength={500} value={description} onChange={(e) => setDescription(e.target.value)} className="df-input" />
      </Field>
    </Modal>
  );
}

function Progress({ item }: { item: Exchange }) {
  const stage = { PENDING_VERIFICATION: 0, INSPECTED: 1, APPROVED: 2, REJECTED: 2, CANCELLED: 2 }[item.status];
  const refused = item.status === "REJECTED" || item.status === "CANCELLED";
  return (
    <Steps
      current={stage}
      done={item.status === "APPROVED"}
      color={STATUS_META[item.status].color}
      steps={[
        { key: "open", label: "Demande reçue", icon: PackageOpen, note: dateTime(item.createdAt) },
        { key: "check", label: stage === 2 && !item.inspection ? "Sans contrôle" : "Article contrôlé", icon: ClipboardCheck, note: item.inspection ? dateTime(item.inspection.inspectedAt) : undefined },
        {
          key: "end",
          label: refused ? STATUS_META[item.status].label : "Remplacement envoyé",
          icon: refused ? Ban : CheckCircle2,
          note: item.decidedAt ? dateTime(item.decidedAt) : undefined,
        },
      ]}
    />
  );
}

function InspectDialog({ item, onClose, onDone }: { item: Exchange; onClose: () => void; onDone: () => void }) {
  const [condition, setCondition] = useState<ItemCondition>("INTACT_SEALED");
  const [restock, setRestock] = useState(true);
  const [notes, setNotes] = useState("");
  const intact = RESTOCKABLE.includes(condition);
  const { busy, error, submit } = useSubmit(() => exchanges.inspect(item.id, { itemCondition: condition, restockEligible: intact && restock, notes: notes.trim() || undefined }), onDone);
  return (
    <Modal title="Contrôler l'article retourné" submitLabel="Enregistrer le contrôle" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <div className="grid sm:grid-cols-2 gap-3" role="group" aria-label="État de l'article">
        {(Object.keys(CONDITION_LABEL) as ItemCondition[]).map((c) => (
          <button key={c} type="button" className="df-choice font-bold" aria-pressed={condition === c} onClick={() => setCondition(c)}>
            {CONDITION_LABEL[c]}
          </button>
        ))}
      </div>
      <label className={`df-check ${intact ? "" : "is--disabled"}`}>
        <input type="checkbox" checked={intact && restock} disabled={!intact} onChange={(e) => setRestock(e.target.checked)} />
        <span>Remettre l&apos;article en vente{intact ? "" : " (seulement s'il est intact)"}</span>
      </label>
      <Field label="Remarque (facultatif)" id="ex-notes">
        <textarea id="ex-notes" rows={2} maxLength={1000} value={notes} onChange={(e) => setNotes(e.target.value)} placeholder="Emballage d'origine, étiquette présente" className="df-input" />
      </Field>
    </Modal>
  );
}

const DECISION = {
  approve: { title: "Approuver l'échange ?", body: "Le remplacement sort du stock et part en livraison. Cette décision est définitive.", submit: "Approuver", field: "Commentaire (facultatif)", done: "Échange approuvé : le remplacement va être envoyé" },
  reject: { title: "Refuser l'échange ?", body: "Le vendeur verra votre raison. Cette décision est définitive.", submit: "Refuser l'échange", field: "Raison du refus", done: "Échange refusé" },
  cancel: { title: "Annuler la demande ?", body: "Le client garde son article et rien n'est envoyé.", submit: "Annuler la demande", field: "Raison (facultatif)", done: "Demande annulée" },
};

function DecideDialog({ item, action, onClose, onDone }: { item: Exchange; action: "approve" | "reject" | "cancel"; onClose: () => void; onDone: (text: string) => void }) {
  const [text, setText] = useState("");
  const copy = DECISION[action];
  const value = text.trim();
  const { busy, error, submit } = useSubmit(
    () => (action === "approve" ? exchanges.approve(item.id, value || undefined) : action === "reject" ? exchanges.reject(item.id, value) : exchanges.cancel(item.id, value || undefined)),
    () => onDone(copy.done)
  );
  return (
    <Modal title={copy.title} subtitle={copy.body} submitLabel={copy.submit} busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <Field label={copy.field} id="ex-decision">
        <input id="ex-decision" autoFocus required={action === "reject"} maxLength={500} value={text} onChange={(e) => setText(e.target.value)} className="df-input" />
      </Field>
    </Modal>
  );
}
