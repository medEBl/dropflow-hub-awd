"use client";

import { useState } from "react";
import { ItemName, useProducts } from "@/components/m1/catalog";
import { Field, messageOf, Modal, tnd } from "@/components/ui/kit";
import { useLoad } from "@/components/ui/hooks";
import { logistics, M4Error, type Parcel, type ParcelAction } from "@/lib/m4";
import { origin } from "./ui";

const TITLE: Record<ParcelAction, string> = { collect: "Collecter", pack: "Emballer", ship: "Expédier", deliver: "Livrer" };
const DEFAULT_CARRIER = "Aramex Tunisie";

/**
 * Étape suivante d'un colis. La collecte et la livraison peuvent aussi signaler un problème.
 * onDone : étape enregistrée. onStale : le colis a changé entre-temps, la page doit se recharger.
 */
export default function ActionDialog({
  parcel,
  action,
  carriers,
  onClose,
  onDone,
  onStale,
}: {
  parcel: Parcel;
  action: ParcelAction;
  carriers: string[];
  onClose: () => void;
  onDone: (message: string) => void;
  onStale: (message: string) => void;
}) {
  const known = useProducts(parcel.items.map((i) => i.productId));
  // Transporteurs enregistrés ; en cas d'échec, ceux déjà vus sur les colis restent proposés
  const { data: saved } = useLoad(async () => (action === "pack" ? logistics.carriers() : []));
  const [problem, setProblem] = useState(false);
  const [notes, setNotes] = useState("");
  const [carrier, setCarrier] = useState(carriers[0] ?? DEFAULT_CARRIER);
  const [weight, setWeight] = useState("");
  const [dimensions, setDimensions] = useState("");
  const [cod, setCod] = useState(String(parcel.codAmount ?? 0));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const isOrder = parcel.type === "ORDER";
  const optional = (value: string) => value.trim() || undefined;

  const run = async (): Promise<string> => {
    switch (action) {
      case "collect": {
        const pickup = (await logistics.pickups()).find((p) => p.parcelId === parcel.id);
        if (!pickup) throw new M4Error(409, "Ce colis a déjà été collecté.");
        await logistics.collect(pickup.id, !problem, optional(notes));
        return problem ? `Colis #${parcel.id} : produit indisponible, problème signalé` : `Colis #${parcel.id} collecté`;
      }
      case "pack": {
        const packed = await logistics.pack(parcel.id, { carrierName: carrier.trim(), packageWeightGrams: Number(weight), dimensions: optional(dimensions), qualityNotes: optional(notes) });
        return `Colis #${parcel.id} emballé, n° de suivi ${packed.trackingNumber}`;
      }
      case "ship":
        await logistics.ship(parcel.id);
        return `Colis #${parcel.id} remis à ${parcel.carrierName}`;
      case "deliver":
        if (problem) {
          await logistics.fail(parcel.id, notes.trim());
          return `Colis #${parcel.id} : livraison échouée, problème signalé`;
        }
        await logistics.deliver(parcel.id, isOrder ? Number(cod) : undefined);
        return `Colis #${parcel.id} livré`;
    }
  };
  const submit = async () => {
    setBusy(true);
    setError(null);
    try {
      onDone(await run());
    } catch (e) {
      if (e instanceof M4Error && (e.status === 401 || e.status === 409)) return onStale(e.message);
      setError(messageOf(e));
      setBusy(false);
    }
  };

  const submitLabel = {
    collect: problem ? "Signaler le problème" : "Confirmer la collecte",
    pack: "Emballer et créer le bordereau",
    ship: "Confirmer l'expédition",
    deliver: problem ? "Signaler l'échec" : "Confirmer la livraison",
  }[action];
  const results = action === "collect" ? ["Produit récupéré", "Produit indisponible"] : ["Colis remis au client", "Livraison échouée"];

  return (
    <Modal title={`${TITLE[action]} le colis #${parcel.id}`} subtitle={origin(parcel)} submitLabel={submitLabel} busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <ul className="flex flex-col gap-3 rounded-2xl p-4 bg-[var(--df-raised)]">
        {parcel.items.map((item, i) => (
          <li key={i} className="flex items-center justify-between gap-4">
            <ItemName product={known.get(item.productId ?? "")} sku={item.sku} fallback={item.productId} />
            {item.quantity != null && <b className="whitespace-nowrap">× {item.quantity}</b>}
          </li>
        ))}
      </ul>
      {(action === "collect" || action === "deliver") && (
        <div className="grid sm:grid-cols-2 gap-3" role="group" aria-label="Résultat">
          {results.map((text, i) => (
            <button key={text} type="button" className="df-choice font-bold" aria-pressed={problem === (i === 1)} onClick={() => setProblem(i === 1)}>
              {text}
            </button>
          ))}
        </div>
      )}
      {action === "pack" && (
        <>
          <Field label="Transporteur" id="parcel-carrier">
            <input id="parcel-carrier" list="parcel-carriers" required maxLength={100} value={carrier} onChange={(e) => setCarrier(e.target.value)} className="df-input" />
            <datalist id="parcel-carriers">
              {Array.from(new Set([...(saved ?? []).map((c) => c.name), ...carriers, DEFAULT_CARRIER])).map((c) => (
                <option key={c} value={c} />
              ))}
            </datalist>
          </Field>
          <div className="grid sm:grid-cols-2 gap-4">
            <Field label="Poids en grammes" id="parcel-weight">
              <input id="parcel-weight" type="number" required autoFocus min={1} step={1} value={weight} onChange={(e) => setWeight(e.target.value)} placeholder="450" className="df-input" />
            </Field>
            <Field label="Dimensions (facultatif)" id="parcel-dimensions">
              <input id="parcel-dimensions" maxLength={50} value={dimensions} onChange={(e) => setDimensions(e.target.value)} placeholder="20 x 15 x 8 cm" className="df-input" />
            </Field>
          </div>
        </>
      )}
      {action === "ship" && (
        <p className="df-p">
          Le colis part avec <b className="text-[var(--df-text)]">{parcel.carrierName}</b>, n° de suivi <b className="text-[var(--df-text)]">{parcel.trackingNumber}</b>.
        </p>
      )}
      {action === "deliver" && !problem && isOrder && (
        <Field label="Montant encaissé (TND)" id="parcel-cod" hint={`Montant attendu : ${tnd(parcel.codAmount)}`}>
          <input id="parcel-cod" type="number" required min={0} step="0.01" value={cod} onChange={(e) => setCod(e.target.value)} className="df-input" />
        </Field>
      )}
      {action === "deliver" && !problem && !isOrder && <p className="df-p">Colis de remplacement : rien à encaisser.</p>}
      {(action === "collect" || action === "pack" || (action === "deliver" && problem)) && (
        <Field label={problem ? "Que s'est-il passé ?" : "Remarque (facultatif)"} id="parcel-notes">
          <textarea
            id="parcel-notes"
            rows={2}
            maxLength={500}
            required={problem}
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
            placeholder={action === "deliver" ? "Client absent après 2 passages" : problem ? "Rupture chez le fournisseur" : "Produit conforme"}
            className="df-input"
          />
        </Field>
      )}
    </Modal>
  );
}
