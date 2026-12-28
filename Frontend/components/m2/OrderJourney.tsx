"use client";

import { useEffect, useRef } from "react";
import gsap from "gsap";
import { AlertTriangle, Boxes, Check, Clock, PhoneCall, Rabbit, ShieldCheck, X, type LucideIcon } from "lucide-react";
import type { OrderStatus } from "@/lib/m2";
import { reduced, setup } from "./motion";

type State = "done" | "wait" | "fail" | "hold" | "idle";

/** État de chaque étape, déduit du seul statut renvoyé par M2. */
const STATES: Record<OrderStatus, State[]> = {
  RECEIVED: ["done", "wait", "idle", "idle"],
  IMPORTED: ["done", "done", "done", "done"],
  REJECTED: ["done", "fail", "idle", "idle"],
  QUARANTINED: ["done", "hold", "idle", "idle"],
};
const STEPS: { name: string; icon: LucideIcon; text: Partial<Record<State, string>> }[] = [
  { name: "M2", icon: ShieldCheck, text: { done: "Signature vérifiée" } },
  { name: "M1", icon: Boxes, text: { done: "Stock confirmé", wait: "Vérification…", fail: "Commande refusée", hold: "M1 indisponible" } },
  { name: "RabbitMQ", icon: Rabbit, text: { done: "Événement publié", idle: "Non publié" } },
  { name: "M3", icon: PhoneCall, text: { done: "Prête à confirmer", idle: "Non transmise" } },
];
const MARK: Partial<Record<State, LucideIcon>> = { done: Check, fail: X, hold: AlertTriangle, wait: Clock };

/** Parcours d'une commande, étape par étape. S'anime à chaque changement de statut. */
export default function OrderJourney({ status }: { status: OrderStatus }) {
  const root = useRef<HTMLOListElement>(null);
  useEffect(() => {
    setup();
    const el = root.current;
    if (!el || reduced()) return;
    const tl = gsap.timeline();
    tl.fromTo(el.querySelectorAll("[data-journey-fill]"), { scaleX: 0 }, { scaleX: 1, duration: 0.55, stagger: 0.22, ease: "power2.inOut" }, 0.1).fromTo(
      el.querySelectorAll("[data-journey-mark]"),
      { scale: 0 },
      { scale: 1, duration: 0.5, stagger: 0.22, ease: "back.out(2.5)" },
      0.1
    );
    return () => {
      tl.revert();
    };
  }, [status]);

  return (
    <ol ref={root} className="df-journey" aria-label="Parcours de la commande">
      {STEPS.map(({ name, icon: Icon, text }, i) => {
        const state = STATES[status][i];
        const Mark = MARK[state];
        return (
          <li key={name} className="df-journey__step" data-state={state}>
            {i > 0 && <span className="df-journey__line">{state !== "idle" && <span data-journey-fill />}</span>}
            <span className="df-journey__tile">
              <Icon strokeWidth={1.75} />
              {Mark && (
                <span data-journey-mark className="df-journey__mark">
                  <Mark strokeWidth={3} />
                </span>
              )}
            </span>
            <span className="df-journey__name">{name}</span>
            <span className="df-journey__text">{text[state] ?? (status === "RECEIVED" ? "En attente" : "—")}</span>
          </li>
        );
      })}
    </ol>
  );
}
