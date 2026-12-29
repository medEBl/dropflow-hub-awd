"use client";

import { useState } from "react";
import { Plus, Trash2 } from "lucide-react";
import { ProductPicker, useCatalog, type Picked } from "@/components/m1/catalog";
import { useSubmit } from "@/components/ui/hooks";
import { Field, Modal, Spinner, tnd } from "@/components/ui/kit";
import { OwnerField } from "@/components/ui/people";
import { orders, type Order } from "@/lib/m3";

interface Line {
  key: number;
  /** Choisi dans le catalogue. */
  picked: Picked | null;
  /** Saisi à la main quand le compte n'a pas accès au catalogue. */
  productId: string;
  sku: string;
  cost: string;
  quantity: number;
  price: string;
}
let nextKey = 0;
const emptyLine = (): Line => ({ key: nextKey++, picked: null, productId: "", sku: "", cost: "", quantity: 1, price: "" });
const costOf = (l: Line) => l.picked?.product.variants.find((v) => v.sku === l.picked?.sku)?.wholesalePrice ?? Number(l.cost);

/** Commande prise par téléphone ou par message : le client, les articles, puis elle part à la confirmation. */
export default function CreateOrderDialog({ ownMerchantId, onClose, onCreated }: { ownMerchantId?: string; onClose: () => void; onCreated: (o: Order) => void }) {
  const catalog = useCatalog();
  const [merchantId, setMerchantId] = useState(ownMerchantId ?? "");
  const [customer, setCustomer] = useState({ fullName: "", phone: "", address: "", city: "" });
  const [lines, setLines] = useState<Line[]>([emptyLine()]);
  const edit = (key: number, patch: Partial<Line>) => setLines((all) => all.map((l) => (l.key === key ? { ...l, ...patch } : l)));
  const total = lines.reduce((sum, l) => sum + (Number(l.price) || 0) * (l.quantity || 0), 0);

  const { busy, error, submit } = useSubmit(
    () =>
      orders.create({
        merchantId,
        customer: { fullName: customer.fullName.trim(), phone: customer.phone.trim(), address: customer.address.trim(), city: customer.city.trim() || undefined },
        items: lines.map((l) => ({
          productId: l.picked?.product.id ?? l.productId.trim(),
          variantSku: l.picked?.sku ?? l.sku.trim(),
          quantity: l.quantity,
          supplierPrice: costOf(l),
          sellingPrice: Number(l.price),
        })),
      }),
    onCreated
  );
  const text = (field: keyof typeof customer) => ({
    id: `order-${field}`,
    value: customer[field],
    onChange: (e: React.ChangeEvent<HTMLInputElement>) => setCustomer((c) => ({ ...c, [field]: e.target.value })),
    className: "df-input",
  });

  return (
    <Modal title="Nouvelle commande" subtitle="Le client sera appelé pour confirmer avant l'envoi." submitLabel="Créer la commande" wide busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <h3 className="df-h-s">Client</h3>
      <div className="grid sm:grid-cols-2 gap-4">
        <Field label="Nom complet" id="order-fullName">
          <input {...text("fullName")} required autoFocus maxLength={120} />
        </Field>
        <Field label="Téléphone" id="order-phone">
          <input {...text("phone")} required type="tel" maxLength={30} placeholder="+216 22 123 456" />
        </Field>
        <Field label="Adresse" id="order-address">
          <input {...text("address")} required maxLength={255} />
        </Field>
        <Field label="Ville" id="order-city">
          <input {...text("city")} maxLength={80} placeholder="Tunis" />
        </Field>
        {!ownMerchantId && <OwnerField kind="seller" id="order-seller" value={merchantId} onChange={setMerchantId} />}
      </div>

      <h3 className="df-h-s pt-2">Articles</h3>
      {catalog === undefined ? (
        <Spinner />
      ) : (
        lines.map((l, i) => (
          <div key={l.key} className="flex flex-col gap-2">
            <div className="df-itemrow">
              {catalog ? (
                <ProductPicker
                  id={`line-${l.key}`}
                  catalog={catalog}
                  value={l.picked}
                  onChange={(picked) => {
                    const cost = picked?.product.variants.find((v) => v.sku === picked.sku)?.wholesalePrice;
                    edit(l.key, { picked, price: l.price || (cost ? String(Math.ceil(cost * 1.8)) : "") });
                  }}
                />
              ) : (
                <>
                  <Field label="Référence du produit" id={`line-${l.key}-product`}>
                    <input id={`line-${l.key}-product`} required maxLength={64} value={l.productId} onChange={(e) => edit(l.key, { productId: e.target.value })} className="df-input" />
                  </Field>
                  <Field label="Référence de la variante" id={`line-${l.key}-sku`}>
                    <input id={`line-${l.key}-sku`} required maxLength={64} value={l.sku} onChange={(e) => edit(l.key, { sku: e.target.value })} className="df-input" />
                  </Field>
                </>
              )}
              <Field label="Quantité" id={`line-${l.key}-qty`}>
                <input id={`line-${l.key}-qty`} required type="number" min={1} max={1000} value={l.quantity || ""} onChange={(e) => edit(l.key, { quantity: Number(e.target.value) })} className="df-input" />
              </Field>
              <Field label="Prix de vente" id={`line-${l.key}-price`}>
                <input id={`line-${l.key}-price`} required type="number" min={0} step="0.001" value={l.price} onChange={(e) => edit(l.key, { price: e.target.value })} className="df-input" />
              </Field>
              <button type="button" className="df-iconbtn mb-1" disabled={lines.length === 1} onClick={() => setLines((all) => all.filter((x) => x.key !== l.key))} aria-label={`Retirer l'article ${i + 1}`} title="Retirer">
                <Trash2 />
              </button>
            </div>
            {!catalog && (
              <div className="sm:w-48">
                <Field label="Prix de gros" id={`line-${l.key}-cost`}>
                  <input id={`line-${l.key}-cost`} required type="number" min={0} step="0.001" value={l.cost} onChange={(e) => edit(l.key, { cost: e.target.value })} className="df-input" />
                </Field>
              </div>
            )}
            {l.picked && Number(l.price) > 0 && (
              <p className="df-small">
                Prix de gros {tnd(costOf(l))}, bénéfice {tnd((Number(l.price) - costOf(l)) * l.quantity)}
              </p>
            )}
          </div>
        ))
      )}
      <div className="flex flex-wrap items-center justify-between gap-4">
        <button type="button" className="df-btn is--small" onClick={() => setLines((all) => [...all, emptyLine()])}>
          <Plus className="df-btn__icon" /> Ajouter un article
        </button>
        <span className="df-p">
          À encaisser <b className="text-xl text-[var(--df-text)] ml-2">{tnd(total)}</b>
        </span>
      </div>
    </Modal>
  );
}
