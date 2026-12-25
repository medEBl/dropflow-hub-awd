"use client";

import { useState } from "react";
import { Loader2, X } from "lucide-react";
import { RollLabel } from "@/components/m2/motion";
import { useEscape } from "@/components/m2/ui";
import { Field } from "@/components/m6/CreateExchangeDialog";
import { PLATFORM_LABEL, tickets, type AdPlatform, type Ticket } from "@/lib/m7";

/** Nouvelle demande de conseil (POST /api/support/tickets). */
export default function CreateTicketDialog({
  chooseMerchant,
  onClose,
  onCreated,
}: {
  chooseMerchant: boolean;
  onClose: () => void;
  onCreated: (t: Ticket) => void;
}) {
  const [merchantId, setMerchantId] = useState("");
  const [platform, setPlatform] = useState<AdPlatform>("FACEBOOK");
  const [dailyBudget, setDailyBudget] = useState("");
  const [subject, setSubject] = useState("");
  const [message, setMessage] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  useEscape(onClose);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const created = await tickets.create({
        merchantId: chooseMerchant ? merchantId.trim() : undefined,
        platform,
        subject: subject.trim(),
        message: message.trim(),
        dailyBudget: dailyBudget === "" ? undefined : Number(dailyBudget),
      });
      onCreated(created);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Erreur inattendue");
      setBusy(false);
    }
  };

  return (
    <>
      <div className="df-overlay" onClick={onClose} />
      <div className="df-dialog df-scroll" role="dialog" aria-modal="true" aria-labelledby="ticket-title">
        <form onSubmit={submit} className="p-[2em] flex flex-col gap-[1.25em]">
          <div className="flex items-start justify-between gap-[1em]">
            <div className="flex flex-col gap-[0.5em]">
              <span className="df-eyebrow is--aqua">Conseil marketing</span>
              <h2 id="ticket-title" className="df-h-m">Décrire votre campagne</h2>
            </div>
            <button type="button" onClick={onClose} className="df-iconbtn" aria-label="Fermer">
              <X className="w-[1em] h-[1em]" />
            </button>
          </div>

          {chooseMerchant && (
            <Field label="Marchand concerné" id="merchantId">
              <input id="merchantId" required autoFocus maxLength={64} value={merchantId} onChange={(e) => setMerchantId(e.target.value)} placeholder="mrc_007" className="df-input df-mono" />
            </Field>
          )}
          <div className="grid grid-cols-2 gap-[1em]">
            <Field label="Publicité" id="platform">
              <select id="platform" value={platform} onChange={(e) => setPlatform(e.target.value as AdPlatform)} className="df-input m6-select">
                {Object.entries(PLATFORM_LABEL).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </select>
            </Field>
            <Field label="Budget / jour (TND)" id="dailyBudget">
              <input id="dailyBudget" type="number" min={0} step="any" value={dailyBudget} onChange={(e) => setDailyBudget(e.target.value)} placeholder="50" className="df-input df-mono" />
            </Field>
          </div>
          <Field label="Sujet" id="subject">
            <input id="subject" required maxLength={120} value={subject} onChange={(e) => setSubject(e.target.value)} placeholder="Beaucoup de clics, peu de ventes" className="df-input" />
          </Field>
          <Field label="Votre question" id="message">
            <textarea
              id="message"
              required
              maxLength={2000}
              rows={5}
              value={message}
              onChange={(e) => setMessage(e.target.value)}
              placeholder="Ma vidéo TikTok reçoit 2000 clics par jour mais seulement 3 commandes. Que dois-je changer ?"
              className="df-input"
            />
          </Field>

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
              <RollLabel>Envoyer</RollLabel>
            </button>
          </div>
        </form>
      </div>
    </>
  );
}
