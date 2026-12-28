"use client";

import { useEffect, useRef, useState } from "react";
import { RollLabel } from "@/components/m2/motion";
import { ErrorBanner } from "@/components/m2/ui";
import { logistics, M4Error, type Parcel, type ParcelAction } from "@/lib/m4";
import { Dialog, Field, ItemLine, SubmitButton, tnd } from "./ui";

const TITLE: Record<ParcelAction, string> = {
  collect: "Collecter le colis",
  pack: "Emballer le colis",
  ship: "Expédier le colis",
  deliver: "Livrer le colis",
};

const DEFAULT_CARRIER = "Aramex Tunisie";

/**
 * Prochaine étape d'un colis. Une seule fenêtre pour les quatre actions ; la collecte et la livraison
 * proposent aussi leur cas d'échec (produit indisponible → ANOMALY, livraison échouée → FAILED).
 * onDone(message) : action enregistrée. onStale(message) : 401 ou 409, la page doit se recharger.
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
  const [problem, setProblem] = useState(false);
  const [notes, setNotes] = useState("");
  const [carrier, setCarrier] = useState(carriers[0] ?? DEFAULT_CARRIER);
  const [weight, setWeight] = useState("");
  const [dimensions, setDimensions] = useState("");
  const [cod, setCod] = useState(String(parcel.codAmount ?? 0));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const form = useRef<HTMLFormElement>(null);

  useEffect(() => {
    form.current?.querySelector<HTMLElement>("input:not([type=radio]), textarea, button[type=submit]")?.focus();
  }, []);

  const isOrder = parcel.type === "ORDER";
  const optional = (value: string) => value.trim() || undefined;

  const run = async (): Promise<string> => {
    switch (action) {
      case "collect": {
        const pickup = (await logistics.pickups()).find((p) => p.parcelId === parcel.id);
        if (!pickup) throw new M4Error(409, "Ce colis a déjà été collecté. La page a été actualisée.");
        await logistics.collect(pickup.id, !problem, optional(notes));
        return problem ? `Colis #${parcel.id} : produit indisponible, incident enregistré` : `Colis #${parcel.id} collecté`;
      }
      case "pack": {
        const packed = await logistics.pack(parcel.id, {
          carrierName: carrier.trim(),
          packageWeightGrams: Number(weight),
          dimensions: optional(dimensions),
          qualityNotes: optional(notes),
        });
        return `Colis #${parcel.id} emballé, suivi ${packed.trackingNumber}`;
      }
      case "ship":
        await logistics.ship(parcel.id);
        return `Colis #${parcel.id} remis à ${parcel.carrierName}`;
      case "deliver":
        if (problem) {
          await logistics.fail(parcel.id, notes.trim());
          return `Colis #${parcel.id} : livraison échouée, incident enregistré`;
        }
        await logistics.deliver(parcel.id, isOrder ? Number(cod) : undefined);
        return `Colis #${parcel.id} livré`;
    }
  };

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      onDone(await run());
    } catch (err) {
      if (err instanceof M4Error && (err.status === 401 || err.status === 409)) return onStale(err.message);
      setError(err instanceof Error ? err.message : "Erreur inattendue");
      setBusy(false);
    }
  };

  const submitLabel = {
    collect: problem ? "Signaler l'incident" : "Confirmer la collecte",
    pack: "Emballer et créer le bordereau",
    ship: "Confirmer l'expédition",
    deliver: problem ? "Enregistrer l'échec" : "Confirmer la livraison",
  }[action];

  return (
    <Dialog title={`${TITLE[action]} #${parcel.id}`} onClose={onClose}>
      <form ref={form} onSubmit={submit} className="flex flex-col gap-[1.25em]">
        <div className="flex flex-col gap-[0.375em] text-[0.9375em]">
          {parcel.orderId != null && <span className="df-small">Commande #{parcel.orderId}</span>}
          <ul className="m4-items">
            {parcel.items.map((item, i) => (
              <li key={i}>
                <ItemLine item={item} />
              </li>
            ))}
          </ul>
        </div>

        {(action === "collect" || action === "deliver") && (
          <fieldset className="flex flex-col gap-[0.625em] border-0 p-0 m-0">
            <legend className="df-label">Résultat</legend>
            {[
              { failed: false, text: action === "collect" ? "Produit récupéré chez le fournisseur" : "Colis remis au client" },
              { failed: true, text: action === "collect" ? "Produit indisponible" : "Livraison échouée" },
            ].map((o) => (
              <label key={o.text} className="flex items-center gap-[0.625em] text-[0.9375em] cursor-pointer">
                <input type="radio" name="m4-result" checked={problem === o.failed} onChange={() => setProblem(o.failed)} className="accent-[var(--df-accent)]" />
                {o.text}
              </label>
            ))}
          </fieldset>
        )}

        {action === "pack" && (
          <>
            <Field label="Transporteur" id="m4-carrier">
              <input id="m4-carrier" list="m4-carriers" required maxLength={100} value={carrier} onChange={(e) => setCarrier(e.target.value)} className="df-input" />
              <datalist id="m4-carriers">
                {Array.from(new Set([...carriers, DEFAULT_CARRIER])).map((c) => (
                  <option key={c} value={c} />
                ))}
              </datalist>
            </Field>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-[1em]">
              <Field label="Poids (g)" id="m4-weight">
                <input id="m4-weight" type="number" required min={1} step={1} value={weight} onChange={(e) => setWeight(e.target.value)} placeholder="450" className="df-input df-mono" />
              </Field>
              <Field label="Dimensions (facultatif)" id="m4-dimensions">
                <input id="m4-dimensions" maxLength={50} value={dimensions} onChange={(e) => setDimensions(e.target.value)} placeholder="20x15x8 cm" className="df-input df-mono" />
              </Field>
            </div>
          </>
        )}

        {action === "ship" && (
          <p className="df-p">
            Le colis <span className="df-mono">{parcel.trackingNumber}</span> est remis à <strong>{parcel.carrierName}</strong> et passe en livraison.
          </p>
        )}

        {action === "deliver" && !problem && isOrder && (
          <Field label="Montant encaissé (TND)" id="m4-cod" hint={`Montant attendu : ${tnd(parcel.codAmount)}. Il est transmis à M5 pour le règlement.`}>
            <input id="m4-cod" type="number" required min={0} step="0.01" value={cod} onChange={(e) => setCod(e.target.value)} className="df-input df-mono" />
          </Field>
        )}
        {action === "deliver" && !problem && !isOrder && <p className="df-small">Colis de remplacement : rien à encaisser.</p>}

        {(action === "collect" || action === "pack" || (action === "deliver" && problem)) && (
          <Field label={problem ? "Motif" : action === "pack" ? "Contrôle qualité (facultatif)" : "Remarque (facultatif)"} id="m4-notes">
            <textarea
              id="m4-notes"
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

        {error && <ErrorBanner message={error} />}

        <div className="flex flex-wrap justify-end gap-[0.5em]">
          <button type="button" onClick={onClose} className="df-btn is--ghost">
            <RollLabel>Annuler</RollLabel>
          </button>
          <SubmitButton busy={busy} tone={problem ? "warn" : "primary"}>
            {submitLabel}
          </SubmitButton>
        </div>
      </form>
    </Dialog>
  );
}
