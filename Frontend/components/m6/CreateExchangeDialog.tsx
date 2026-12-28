"use client";

import { useState } from "react";
import { Loader2, X } from "lucide-react";
import { RollLabel } from "@/components/m2/motion";
import { useEscape } from "@/components/m2/ui";
import { exchanges, M6Error, REASON_LABEL, type Exchange, type ExchangeReason } from "@/lib/m6";

/** Ouverture d'une demande d'échange (POST /api/exchanges). M6 vérifie la commande auprès de M3 et le stock auprès de M1. */
export default function CreateExchangeDialog({ onClose, onCreated }: { onClose: () => void; onCreated: (e: Exchange) => void }) {
  const [orderId, setOrderId] = useState("");
  const [productId, setProductId] = useState("");
  const [returnedSku, setReturnedSku] = useState("");
  const [merchantId, setMerchantId] = useState("mrc_007");
  const [quantity, setQuantity] = useState(1);
  const [reason, setReason] = useState<ExchangeReason>("WRONG_SIZE");
  const [description, setDescription] = useState("");
  const [replacementProductId, setReplacement] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  useEscape(onClose);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const created = await exchanges.create({
        orderId: orderId.trim(),
        productId: productId.trim(),
        returnedSku: returnedSku.trim() || undefined,
        merchantId: merchantId.trim(),
        quantity,
        reason,
        description: description.trim() || undefined,
        replacementProductId: replacementProductId.trim() || undefined,
      });
      onCreated(created);
    } catch (err) {
      setError(err instanceof M6Error ? err.message : "Erreur inattendue");
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <div className="df-overlay" onClick={onClose} />
      <div className="df-dialog df-scroll" role="dialog" aria-modal="true" aria-labelledby="create-title">
        <form onSubmit={submit} className="p-[2em] flex flex-col gap-[1.25em]">
          <div className="flex items-start justify-between gap-[1em]">
            <div className="flex flex-col gap-[0.5em]">
              <span className="df-eyebrow is--aqua">Nouvelle demande</span>
              <h2 id="create-title" className="df-h-m">Échanger un article livré</h2>
            </div>
            <button type="button" onClick={onClose} className="df-iconbtn" aria-label="Fermer">
              <X className="w-[1em] h-[1em]" />
            </button>
          </div>

          <div className="grid grid-cols-2 gap-[1em]">
            <Field label="Commande (M3)" id="orderId">
              <input id="orderId" required autoFocus maxLength={64} value={orderId} onChange={(e) => setOrderId(e.target.value)} placeholder="1" className="df-input df-mono" />
            </Field>
            <Field label="Quantité" id="quantity">
              <input id="quantity" type="number" required min={1} max={100} value={quantity} onChange={(e) => setQuantity(Number(e.target.value))} className="df-input df-mono" />
            </Field>
          </div>
          <Field label="Produit retourné" id="productId">
            <input id="productId" required maxLength={64} value={productId} onChange={(e) => setProductId(e.target.value)} placeholder="prd_tshirt_m" className="df-input df-mono" />
          </Field>
          <Field label="Taille retournée : SKU (vide = lue dans la commande)" id="returnedSku">
            <input id="returnedSku" maxLength={64} value={returnedSku} onChange={(e) => setReturnedSku(e.target.value)} placeholder="TEE-BLK-M" className="df-input df-mono" />
          </Field>
          <Field label="Remplacement : SKU ou ID produit (vide = le même)" id="replacement">
            <input id="replacement" maxLength={64} value={replacementProductId} onChange={(e) => setReplacement(e.target.value)} placeholder="TEE-BLK-L" className="df-input df-mono" />
          </Field>
          <div className="grid grid-cols-2 gap-[1em]">
            <Field label="Motif" id="reason">
              <select id="reason" value={reason} onChange={(e) => setReason(e.target.value as ExchangeReason)} className="df-input m6-select">
                {Object.entries(REASON_LABEL).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </select>
            </Field>
            <Field label="Marchand" id="merchantId">
              <input id="merchantId" required maxLength={64} value={merchantId} onChange={(e) => setMerchantId(e.target.value)} className="df-input df-mono" />
            </Field>
          </div>
          <Field label="Description" id="description">
            <textarea id="description" maxLength={500} rows={3} value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Le client a commandé M, il a reçu S" className="df-input" />
          </Field>
          <p className="df-small">
            Le demandeur est pris dans votre connexion Keycloak. Un marchand ne peut ouvrir une demande que pour sa propre boutique.
          </p>

          {error && (
            <p role="alert" className="df-small" style={{ color: "var(--df-coral)" }}>
              {error}
            </p>
          )}

          <div className="flex justify-end gap-[0.5em]">
            <button type="button" onClick={onClose} className="df-btn is--ghost">
              <RollLabel>Annuler</RollLabel>
            </button>
            <button type="submit" disabled={busy} className="df-btn is--primary">
              {busy && <Loader2 className="df-btn__icon animate-spin" />}
              <RollLabel>Ouvrir la demande</RollLabel>
            </button>
          </div>
        </form>
      </div>
    </>
  );
}

export function Field({ label, id, children }: { label: string; id: string; children: React.ReactNode }) {
  return (
    <div className="flex flex-col gap-[0.5em]">
      <label className="df-label" htmlFor={id}>
        {label}
      </label>
      {children}
    </div>
  );
}
