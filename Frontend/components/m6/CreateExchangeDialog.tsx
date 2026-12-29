"use client";

import { useState } from "react";
import { PackageCheck } from "lucide-react";
import { ItemName, useProducts } from "@/components/m1/catalog";
import { variantLabel } from "@/components/m1/ui";
import { useLoad, useSubmit } from "@/components/ui/hooks";
import { Dialog, EmptyState, ErrorBanner, Field, Modal, Spinner } from "@/components/ui/kit";
import { can as canOrders, orders } from "@/lib/m3";
import { exchanges, REASON_LABEL, type Exchange, type ExchangeReason } from "@/lib/m6";
import type { CurrentUser } from "@/lib/roles";

/** Demander un échange : la commande livrée, l'article à reprendre, la raison, le remplacement. */
export default function CreateExchangeDialog({ user, onClose, onCreated }: { user: CurrentUser; onClose: () => void; onCreated: (e: Exchange) => void }) {
  const { data: delivered, error: loadError, reload } = useLoad(() => orders.list("CLOSED", canOrders.allMerchants(user.roles) ? undefined : user.merchantId));
  const [orderId, setOrderId] = useState("");
  const [itemId, setItemId] = useState<number | null>(null);
  const [quantity, setQuantity] = useState(1);
  const [reason, setReason] = useState<ExchangeReason>("WRONG_SIZE");
  const [replacement, setReplacement] = useState("");
  const [description, setDescription] = useState("");
  const order = delivered?.find((o) => String(o.id) === orderId);
  const item = order?.items.find((i) => i.id === itemId) ?? order?.items[0];
  const known = useProducts(order?.items.map((i) => i.productId) ?? []);
  const product = item && known.get(item.productId);

  const { busy, error, submit } = useSubmit(async () => {
    if (!order || !item) throw new Error("Choisissez une commande.");
    return exchanges.create({
      orderId: String(order.id),
      productId: item.productId,
      returnedSku: item.variantSku ?? undefined,
      merchantId: order.merchantId,
      quantity,
      reason,
      description: description.trim() || undefined,
      replacementProductId: replacement.trim() || undefined,
    });
  }, onCreated);

  if (!delivered || delivered.length === 0)
    return (
      <Dialog title="Demander un échange" onClose={onClose}>
        {loadError ? <ErrorBanner message={loadError} onRetry={reload} /> : !delivered ? <Spinner /> : <EmptyState icon={PackageCheck} title="Aucune commande livrée" hint="Un échange est possible seulement quand le client a reçu sa commande." />}
      </Dialog>
    );
  return (
    <Modal title="Demander un échange" subtitle="L'article revient, il est contrôlé, puis le remplacement est envoyé." submitLabel="Envoyer la demande" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <Field label="Commande livrée" id="ex-order">
        <select
          id="ex-order"
          required
          value={orderId}
          onChange={(e) => {
            setOrderId(e.target.value);
            setItemId(null);
            setQuantity(1);
            setReplacement("");
          }}
          className="df-input df-select"
        >
          <option value="">Choisir une commande</option>
          {delivered.map((o) => (
            <option key={o.id} value={o.id}>
              #{o.id}
              {o.customer ? `, ${o.customer.fullName}` : ""}
            </option>
          ))}
        </select>
      </Field>
      {order && item && (
        <>
          <div className="flex flex-col gap-2" role="group" aria-label="Article à échanger">
            <span className="df-label">Article à échanger</span>
            {order.items.map((i) => (
              <button
                key={i.id}
                type="button"
                className="df-choice flex items-center justify-between gap-4"
                aria-pressed={i.id === item.id}
                onClick={() => {
                  setItemId(i.id);
                  setQuantity(1);
                  setReplacement("");
                }}
              >
                <ItemName product={known.get(i.productId)} sku={i.variantSku} fallback={i.productId} />
                <span className="df-small whitespace-nowrap">× {i.quantity}</span>
              </button>
            ))}
          </div>
          <div className="grid sm:grid-cols-2 gap-4">
            <Field label="Raison" id="ex-reason">
              <select id="ex-reason" value={reason} onChange={(e) => setReason(e.target.value as ExchangeReason)} className="df-input df-select">
                {Object.entries(REASON_LABEL).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </select>
            </Field>
            <Field label="Quantité" id="ex-qty">
              <input id="ex-qty" type="number" required min={1} max={item.quantity} value={quantity || ""} onChange={(e) => setQuantity(Number(e.target.value))} className="df-input" />
            </Field>
          </div>
          {product ? (
            <Field label="Remplacer par" id="ex-replacement">
              <select id="ex-replacement" value={replacement} onChange={(e) => setReplacement(e.target.value)} className="df-input df-select">
                <option value="">Le même article</option>
                {product.variants
                  .filter((v) => v.active && v.sku !== item.variantSku)
                  .map((v) => (
                    <option key={v.sku} value={v.sku} disabled={(v.availableStock ?? 0) < quantity}>
                      {variantLabel(v)}
                      {(v.availableStock ?? 0) < quantity ? " (épuisé)" : ""}
                    </option>
                  ))}
              </select>
            </Field>
          ) : (
            <Field label="Autre référence de remplacement (facultatif)" id="ex-replacement" hint="Laissez vide pour envoyer le même article.">
              <input id="ex-replacement" maxLength={64} value={replacement} onChange={(e) => setReplacement(e.target.value)} className="df-input" />
            </Field>
          )}
          <Field label="Expliquez le problème (facultatif)" id="ex-description">
            <textarea id="ex-description" rows={3} maxLength={500} value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Le client a commandé du M, il a reçu du S" className="df-input" />
          </Field>
        </>
      )}
    </Modal>
  );
}
