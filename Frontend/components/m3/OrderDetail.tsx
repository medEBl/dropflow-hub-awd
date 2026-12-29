"use client";

import { useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { CheckCircle2, MapPin, PackageCheck, Phone, PhoneCall, Trash2, Truck, UserRound, XCircle } from "lucide-react";
import { ItemName, useProducts } from "@/components/m1/catalog";
import { useLoad, useSubmit } from "@/components/ui/hooks";
import { ConfirmDialog, dateTime, ErrorBanner, messageOf, PageHeader, plural, Skeleton, Steps, tnd, Toast, type ToastMsg } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { PersonName, UserName } from "@/components/ui/people";
import { ApiError } from "@/lib/http";
import { CALLABLE, can, deletable, MAX_NO_ANSWER, orders, OUTCOME_LABEL, STATUS_META, type HistoryLine, type Order } from "@/lib/m3";
import type { CurrentUser } from "@/lib/roles";
import { noAnswers, OrderStatusBadge, sourceLabel } from "./ui";

/** Une commande : où elle en est, le client, les articles, et tout ce qui s'est passé. */
export default function OrderDetail({ id, user }: { id: string; user: CurrentUser }) {
  const { data, error, reload } = useLoad(
    async () => {
      const [order, history] = await Promise.all([orders.get(id), orders.history(id).catch(() => [] as HistoryLine[])]).catch((e) => {
        throw e instanceof ApiError && e.status === 404 ? new Error(`La commande #${id} n'existe pas.`) : e;
      });
      return { order, history };
    },
    { key: id, every: 10000 }
  );
  const [closing, setClosing] = useState(false);
  const [removing, setRemoving] = useState(false);
  const router = useRouter();
  const remove = useSubmit(() => orders.remove(Number(id)), () => router.push("/orders"));
  const [busy, setBusy] = useState(false);
  const [toast, setToast] = useState<ToastMsg>(null);
  const known = useProducts(data?.order.items.map((i) => i.productId) ?? []);
  const root = useEnter<HTMLDivElement>();

  if (error && !data) return <ErrorBanner message={error} onRetry={reload} />;
  if (!data) return <Skeleton className="h-[28rem]" />;

  const { order, history } = data;
  const seller = !can.allMerchants(user.roles);
  const profit = order.items.reduce((sum, i) => sum + (i.sellingPrice - (i.supplierPrice ?? i.sellingPrice)) * i.quantity, 0);
  const close = async () => {
    setBusy(true);
    try {
      await orders.close(order.id);
      setToast({ kind: "success", text: `Commande #${order.id} terminée` });
      await reload();
    } catch (e) {
      setToast({ kind: "error", text: messageOf(e) });
    } finally {
      setClosing(false);
      setBusy(false);
    }
  };

  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader
        title={`Commande #${order.id}`}
        actions={
          <>
            {deletable(order) && can.create(user.roles) && (
              <button type="button" onClick={() => setRemoving(true)} className="df-btn is--warn">
                <Trash2 className="df-btn__icon" /> Supprimer
              </button>
            )}
            {CALLABLE.includes(order.status) && can.call(user.roles) && (
              <Link href={`/call-center?order=${order.id}`} className="df-btn is--primary">
                <PhoneCall className="df-btn__icon" /> Appeler le client
              </Link>
            )}
            {order.status === "CONFIRMED" && can.close(user.roles) && (
              <button type="button" onClick={() => setClosing(true)} className="df-btn">
                <PackageCheck className="df-btn__icon" /> Marquer comme terminée
              </button>
            )}
          </>
        }
      >
        <div className="flex flex-wrap items-center gap-3 pt-1">
          <OrderStatusBadge status={order.status} />
          <span className="df-small">
            Reçue le {dateTime(order.createdAt)}, {sourceLabel(order.source)}
          </span>
        </div>
      </PageHeader>

      <section data-reveal className="df-card p-6">
        <Progress order={order} />
      </section>

      <div className="grid lg:grid-cols-[minmax(0,1.7fr)_minmax(0,1fr)] gap-6 items-start">
        <section data-reveal className="df-card overflow-hidden">
          <h2 className="df-h-s p-6 pb-3">Articles</h2>
          <div className="overflow-x-auto">
            <table className="df-table">
              <thead>
                <tr>
                  <th>Produit</th>
                  <th>Quantité</th>
                  <th>Prix</th>
                  <th className="!text-right">Total</th>
                </tr>
              </thead>
              <tbody>
                {order.items.map((i) => (
                  <tr key={i.id}>
                    <td>
                      <ItemName product={known.get(i.productId)} sku={i.variantSku} fallback={i.productId} />
                    </td>
                    <td data-label="Quantité">{i.quantity}</td>
                    <td data-label="Prix">{tnd(i.sellingPrice)}</td>
                    <td data-label="Total" className="text-right font-bold">{tnd(i.sellingPrice * i.quantity)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="p-6 flex flex-col gap-2 border-t border-[var(--df-line)]">
            <p className="flex justify-between items-baseline">
              <span className="df-p">À encaisser à la livraison</span> <b className="text-2xl">{tnd(order.totalAmount)}</b>
            </p>
            {seller && (
              <p className="flex justify-between df-small">
                <span>Votre bénéfice avant commission</span> <b style={{ color: "var(--df-aqua)" }}>{tnd(profit)}</b>
              </p>
            )}
          </div>
        </section>

        <section data-reveal className="df-card p-6 flex flex-col gap-4">
          <h2 className="df-h-s">Client</h2>
          <ul className="flex flex-col gap-3 text-[0.9375rem] font-semibold">
            {[
              { icon: UserRound, text: order.customer?.fullName },
              { icon: Phone, text: order.customer?.phone },
              { icon: MapPin, text: [order.customer?.address, order.customer?.city].filter(Boolean).join(", ") || "Adresse à demander au client" },
            ].map(({ icon: Icon, text }, i) => (
              <li key={i} className="flex items-start gap-3">
                <Icon className="w-5 h-5 shrink-0 text-[var(--df-muted)]" /> <span className="min-w-0 break-words">{text ?? "—"}</span>
              </li>
            ))}
          </ul>
          <hr className="df-hr" />
          <dl className="df-kv">
            {!seller && (
              <>
                <dt>Vendeur</dt>
                <dd>
                  <PersonName id={order.merchantId} />
                </dd>
              </>
            )}
            {order.source !== "MANUAL" && (
              <>
                <dt>N° dans la boutique</dt>
                <dd>{order.externalId}</dd>
              </>
            )}
            <dt>Suivie par</dt>
            <dd>{order.assignedAgentId ? <UserName login={order.assignedAgentId} user={user} /> : "Personne pour l'instant"}</dd>
            {order.notes && (
              <>
                <dt>Remarque</dt>
                <dd>{order.notes}</dd>
              </>
            )}
          </dl>
        </section>
      </div>

      <Journal user={user} order={order} history={history} />

      {removing && (
        <ConfirmDialog
          title={`Supprimer la commande #${order.id} ?`}
          body={remove.error ?? "Seulement pour une commande créée par erreur : elle disparaîtra définitivement."}
          confirmLabel="Supprimer"
          tone="warn"
          busy={remove.busy}
          onConfirm={remove.submit}
          onClose={() => setRemoving(false)}
        />
      )}
      {closing && (
        <ConfirmDialog
          title={`Terminer la commande #${order.id} ?`}
          body="Faites-le seulement si le client a bien reçu son colis. Il pourra ensuite demander un échange. Cette action est définitive."
          confirmLabel="Marquer comme terminée"
          busy={busy}
          onConfirm={close}
          onClose={() => setClosing(false)}
        />
      )}
      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}

function Progress({ order }: { order: Order }) {
  const s = order.status;
  if (s === "CANCELLED")
    return (
      <Steps
        current={1}
        color="var(--df-coral)"
        steps={[
          { key: "call", label: "Client appelé", icon: PhoneCall, note: plural(order.attempts.length, "appel") },
          { key: "cancelled", label: "Annulée", icon: XCircle, note: order.notes ?? undefined },
        ]}
      />
    );
  return (
    <Steps
      current={CALLABLE.includes(s) ? 0 : s === "CONFIRMED" ? 2 : 3}
      done={s === "CLOSED"}
      color={STATUS_META[s].color}
      steps={[
        { key: "call", label: CALLABLE.includes(s) ? STATUS_META[s].label : "Client appelé", icon: PhoneCall, note: plural(order.attempts.length, "appel") },
        { key: "ok", label: "Confirmée", icon: CheckCircle2, note: "Stock mis de côté" },
        { key: "ship", label: "Préparation et livraison", icon: Truck },
        { key: "end", label: "Livrée et payée", icon: PackageCheck },
      ]}
    />
  );
}

/** Appels et changements de statut, mélangés du plus récent au plus ancien. */
function Journal({ order, history, user }: { order: Order; history: HistoryLine[]; user: CurrentUser }) {
  const lines = [
    ...order.attempts.map((a) => ({
      at: a.attemptedAt,
      who: a.agentId,
      text: `Appel : ${OUTCOME_LABEL[a.outcome].toLowerCase()}`,
      color: a.outcome === "ANSWERED" ? "var(--df-aqua)" : "var(--df-amber)",
    })),
    ...history.map((h) => ({
      at: h.changedAt,
      who: h.changedBy,
      text: h.fromStatus ? STATUS_META[h.toStatus].label : "Commande créée",
      color: STATUS_META[h.toStatus].color,
    })),
  ].sort((a, b) => new Date(b.at).getTime() - new Date(a.at).getTime());
  if (!lines.length) return null;
  const missed = noAnswers(order);
  return (
    <section data-reveal className="df-card p-6">
      <h2 className="df-h-s mb-3">Suivi</h2>
      {CALLABLE.includes(order.status) && missed > 0 && (
        <p className="df-small mb-2">
          {plural(missed, "appel sans réponse", "appels sans réponse")} sur {MAX_NO_ANSWER} avant annulation possible.
        </p>
      )}
      <ol className="df-timeline">
        {lines.map((l, i) => (
          <li key={i}>
            <span className="df-timeline__dot" style={{ "--c": l.color } as React.CSSProperties} />
            <div className="flex flex-wrap justify-between gap-x-4">
              <b className="text-[0.9375rem]">{l.text}</b>
              <span className="df-small">
                <UserName login={l.who} user={user} />, {dateTime(l.at)}
              </span>
            </div>
          </li>
        ))}
      </ol>
    </section>
  );
}
