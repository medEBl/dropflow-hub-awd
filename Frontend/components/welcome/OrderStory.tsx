"use client";

import { useEffect, useState } from "react";
import { PhoneCall, ShoppingBag, Truck, Wallet } from "lucide-react";
import { CountUp, reduced } from "@/components/ui/motion";

const STAGES = [
  { icon: ShoppingBag, title: "Commande reçue", text: "Salma, Tunis. Lampe de bureau, 79 TND" },
  { icon: PhoneCall, title: "Cliente appelée", text: "Adresse vérifiée, elle confirme" },
  { icon: Truck, title: "Colis en route", text: "Livraison et paiement à domicile" },
  { icon: Wallet, title: "Vous êtes payé", text: "Votre bénéfice est dans votre portefeuille" },
];
const EVERY_MS = 2600;

/** La vie d'une commande, jouée en boucle : chaque étape s'allume, puis le bénéfice arrive. Un clic choisit l'étape. */
export default function OrderStory() {
  const [stage, setStage] = useState(0);
  const [paused, setPaused] = useState(false);
  useEffect(() => {
    if (reduced()) return setStage(STAGES.length - 1);
    if (paused) return;
    const timer = setTimeout(() => setStage((s) => (s + 1) % STAGES.length), EVERY_MS);
    return () => clearTimeout(timer);
  }, [stage, paused]);
  return (
    <div className="df-story" onPointerEnter={() => setPaused(true)} onPointerLeave={() => setPaused(false)}>
      <div className="df-story__head">
        <span>Exemple de commande</span>
        <b>#1042</b>
      </div>
      <ol className="df-story__list" style={{ "--p": stage / (STAGES.length - 1) } as React.CSSProperties}>
        {STAGES.map(({ icon: Icon, title, text }, i) => (
          <li key={title} className={i < stage ? "is--done" : i === stage ? "is--now" : ""}>
            <button type="button" onClick={() => setStage(i)} aria-current={i === stage ? "step" : undefined}>
              <span className="df-story__node">
                <Icon />
              </span>
              <span>
                <b>{title}</b>
                <span className="df-small">{text}</span>
              </span>
            </button>
          </li>
        ))}
      </ol>
      <div className={`df-story__pay ${stage === STAGES.length - 1 ? "is--on" : ""}`}>
        <span>Votre bénéfice</span>
        <b>
          +<CountUp value={stage === STAGES.length - 1 ? 30.6 : 0} decimals={2} suffix=" TND" />
        </b>
      </div>
    </div>
  );
}
