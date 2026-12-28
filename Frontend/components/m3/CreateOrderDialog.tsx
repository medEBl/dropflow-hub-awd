"use client";

import { useState } from "react";
import { Loader2, Plus, Trash2, X } from "lucide-react";
import { RollLabel } from "@/components/m2/motion";
import { useEscape } from "@/components/m2/ui";
import { M3Error, orders, type Order } from "@/lib/m3";
import { Field, tnd } from "./ui";

type Line = { productId: string; variantSku: string; quantity: number; supplierPrice: string; sellingPrice: string };

const emptyLine = (): Line => ({ productId: "", variantSku: "", quantity: 1, supplierPrice: "", sellingPrice: "" });

/**
 * Saisie manuelle d'une commande (POST /api/orders). Elle arrive « à appeler » dans la file du call center.
 * Le SKU de chaque article est obligatoire : c'est lui que M1 déduit à la confirmation.
 */
export default function CreateOrderDialog({
  ownMerchantId,
  onClose,
  onCreated,
}: {
  /** Marchand connecté : sa commande est toujours à son nom, M3 l'impose. */
  ownMerchantId?: string;
  onClose: () => void;
  onCreated: (o: Order) => void;
}) {
  const [merchantId, setMerchantId] = useState(ownMerchantId ?? "mrc_007");
  const [fullName, setFullName] = useState("");
  const [phone, setPhone] = useState("");
  const [address, setAddress] = useState("");
  const [city, setCity] = useState("");
  const [lines, setLines] = useState<Line[]>([emptyLine()]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  useEscape(onClose);

  const setLine = (i: number, patch: Partial<Line>) => setLines((ls) => ls.map((l, k) => (k === i ? { ...l, ...patch } : l)));
  const total = lines.reduce((sum, l) => sum + (Number(l.sellingPrice) || 0) * (l.quantity || 0), 0);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const created = await orders.create({
        merchantId: merchantId.trim(),
        customer: { fullName: fullName.trim(), phone: phone.trim(), address: address.trim(), city: city.trim() || undefined },
        items: lines.map((l) => ({
          productId: l.productId.trim(),
          variantSku: l.variantSku.trim(),
          quantity: l.quantity,
          supplierPrice: Number(l.supplierPrice),
          sellingPrice: Number(l.sellingPrice),
        })),
      });
      onCreated(created);
    } catch (err) {
      setError(err instanceof M3Error ? err.message : "Erreur inattendue");
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <div className="df-overlay" onClick={onClose} />
      <div className="df-dialog df-scroll !w-[min(48em,calc(100vw-2em))]" role="dialog" aria-modal="true" aria-labelledby="m3-create-title">
        <form onSubmit={submit} className="p-[2em] flex flex-col gap-[1.5em]">
          <div className="flex items-start justify-between gap-[1em]">
            <div className="flex flex-col gap-[0.5em]">
              <span className="df-eyebrow is--aqua">Nouvelle commande</span>
              <h2 id="m3-create-title" className="df-h-m">Saisir une commande</h2>
              <p className="df-small">Elle part dans la file du call center : un agent appellera le client pour la confirmer.</p>
            </div>
            <button type="button" onClick={onClose} className="df-iconbtn" aria-label="Fermer">
              <X className="w-[1em] h-[1em]" />
            </button>
          </div>

          <fieldset className="flex flex-col gap-[1em]">
            <legend className="df-h-s pb-[0.75em]">Client</legend>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-[1em]">
              <Field label="Nom complet" id="m3-fullName">
                <input id="m3-fullName" required autoFocus maxLength={120} value={fullName} onChange={(e) => setFullName(e.target.value)} className="df-input" />
              </Field>
              <Field label="Téléphone" id="m3-phone">
                <input id="m3-phone" required type="tel" maxLength={30} value={phone} onChange={(e) => setPhone(e.target.value)} placeholder="+216 22 123 456" className="df-input df-mono" />
              </Field>
              <Field label="Adresse" id="m3-address">
                <input id="m3-address" required maxLength={255} value={address} onChange={(e) => setAddress(e.target.value)} className="df-input" />
              </Field>
              <Field label="Ville (facultatif)" id="m3-city">
                <input id="m3-city" maxLength={80} value={city} onChange={(e) => setCity(e.target.value)} className="df-input" />
              </Field>
            </div>
            <Field label="Marchand" id="m3-merchant" hint={ownMerchantId ? "Votre compte : la commande est créée à votre nom." : undefined}>
              <input id="m3-merchant" required readOnly={!!ownMerchantId} maxLength={64} value={merchantId} onChange={(e) => setMerchantId(e.target.value)} className="df-input df-mono" />
            </Field>
          </fieldset>

          <fieldset className="flex flex-col gap-[1em]">
            <legend className="df-h-s pb-[0.75em]">Articles</legend>
            {lines.map((l, i) => (
              <div key={i} className="m3-itemrow">
                <Field label="Produit (M1)" id={`m3-p-${i}`}>
                  <input id={`m3-p-${i}`} required maxLength={64} value={l.productId} onChange={(e) => setLine(i, { productId: e.target.value })} placeholder="prd_…" className="df-input df-mono" />
                </Field>
                <Field label="SKU" id={`m3-s-${i}`}>
                  <input id={`m3-s-${i}`} required maxLength={64} value={l.variantSku} onChange={(e) => setLine(i, { variantSku: e.target.value })} placeholder="HOOD-BOXY-BLK-M" className="df-input df-mono" />
                </Field>
                <Field label="Qté" id={`m3-q-${i}`}>
                  <input id={`m3-q-${i}`} required type="number" min={1} max={1000} value={l.quantity} onChange={(e) => setLine(i, { quantity: Number(e.target.value) })} className="df-input df-mono" />
                </Field>
                <Field label="Prix fourn." id={`m3-sp-${i}`}>
                  <input id={`m3-sp-${i}`} required type="number" min={0} step="0.001" value={l.supplierPrice} onChange={(e) => setLine(i, { supplierPrice: e.target.value })} className="df-input df-mono" />
                </Field>
                <Field label="Prix vente" id={`m3-sl-${i}`}>
                  <input id={`m3-sl-${i}`} required type="number" min={0} step="0.001" value={l.sellingPrice} onChange={(e) => setLine(i, { sellingPrice: e.target.value })} className="df-input df-mono" />
                </Field>
                <button
                  type="button"
                  className="df-iconbtn mb-[0.3em]"
                  disabled={lines.length === 1}
                  onClick={() => setLines((ls) => ls.filter((_, k) => k !== i))}
                  aria-label={`Retirer l'article ${i + 1}`}
                  title="Retirer l'article"
                >
                  <Trash2 className="w-[1em] h-[1em]" />
                </button>
              </div>
            ))}
            <div className="flex flex-wrap items-center justify-between gap-[1em]">
              <button type="button" className="df-btn is--ghost is--small" onClick={() => setLines((ls) => [...ls, emptyLine()])}>
                <Plus className="df-btn__icon" />
                <RollLabel>Ajouter un article</RollLabel>
              </button>
              <span className="df-small">
                Total : <span className="df-mono text-[var(--df-text)]">{tnd(total)}</span>
              </span>
            </div>
          </fieldset>

          {error && (
            <p role="alert" className="df-small" style={{ color: "var(--df-coral)" }}>
              M3 a refusé la commande : {error}
            </p>
          )}

          <div className="flex justify-end gap-[0.5em]">
            <button type="button" onClick={onClose} className="df-btn is--ghost">
              <RollLabel>Annuler</RollLabel>
            </button>
            <button type="submit" disabled={busy} className="df-btn is--primary">
              {busy && <Loader2 className="df-btn__icon animate-spin" />}
              <RollLabel>Créer la commande</RollLabel>
            </button>
          </div>
        </form>
      </div>
    </>
  );
}
