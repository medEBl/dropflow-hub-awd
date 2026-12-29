"use client";

import { useState } from "react";
import { useSubmit } from "@/components/ui/hooks";
import { Field, Modal } from "@/components/ui/kit";
import { OwnerField } from "@/components/ui/people";
import { PLATFORM_LABEL, tickets, type AdPlatform, type Ticket } from "@/lib/m7";

/** Demander conseil sur une publicité. L'équipe peut le faire au nom d'un vendeur. */
export default function CreateTicketDialog({ chooseMerchant, onClose, onCreated }: { chooseMerchant: boolean; onClose: () => void; onCreated: (t: Ticket) => void }) {
  const [merchantId, setMerchantId] = useState("");
  const [platform, setPlatform] = useState<AdPlatform>("FACEBOOK");
  const [budget, setBudget] = useState("");
  const [subject, setSubject] = useState("");
  const [message, setMessage] = useState("");
  const { busy, error, submit } = useSubmit(
    () =>
      tickets.create({
        merchantId: chooseMerchant ? merchantId : undefined,
        platform,
        subject: subject.trim(),
        message: message.trim(),
        dailyBudget: budget === "" ? undefined : Number(budget),
      }),
    onCreated
  );
  return (
    <Modal title="Demander conseil" subtitle="Décrivez votre publicité, un conseiller vous répond ici." submitLabel="Envoyer" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      {chooseMerchant && <OwnerField kind="seller" id="ticket-seller" value={merchantId} onChange={setMerchantId} />}
      <Field label="Où passe votre publicité ?" id="ticket-platform">
        <select id="ticket-platform" value={platform} onChange={(e) => setPlatform(e.target.value as AdPlatform)} className="df-input df-select">
          {Object.entries(PLATFORM_LABEL).map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </select>
      </Field>
      <Field label="Sujet" id="ticket-subject">
        <input id="ticket-subject" required autoFocus maxLength={120} value={subject} onChange={(e) => setSubject(e.target.value)} placeholder="Beaucoup de clics, peu de ventes" className="df-input" />
      </Field>
      <Field label="Votre question" id="ticket-message">
        <textarea
          id="ticket-message"
          required
          maxLength={2000}
          rows={5}
          value={message}
          onChange={(e) => setMessage(e.target.value)}
          placeholder="Ma vidéo reçoit 2 000 clics par jour mais seulement 3 commandes. Que dois-je changer ?"
          className="df-input"
        />
      </Field>
      <Field label="Budget par jour, en TND (facultatif)" id="ticket-budget">
        <input id="ticket-budget" type="number" min={0} step="any" value={budget} onChange={(e) => setBudget(e.target.value)} placeholder="50" className="df-input" />
      </Field>
    </Modal>
  );
}
