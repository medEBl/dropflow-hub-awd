"use client";

import { useEffect, useState } from "react";

type Health = "checking" | "up" | "down";

/** Indique si la Gateway et M2 répondent (vérification toutes les 10 s). */
export default function LivePulse() {
  const [health, setHealth] = useState<Health>("checking");

  useEffect(() => {
    let alive = true;
    const check = async () => {
      try {
        const res = await fetch("/api/m2/integrations/shops", { cache: "no-store" });
        if (alive) setHealth(res.ok ? "up" : "down");
      } catch {
        if (alive) setHealth("down");
      }
    };
    check();
    const timer = setInterval(check, 10000);
    return () => {
      alive = false;
      clearInterval(timer);
    };
  }, []);

  const meta = {
    checking: { pill: "is--neutral", text: "Vérification" },
    up: { pill: "is--imported is--live", text: "M2 en ligne" },
    down: { pill: "is--rejected is--live", text: "M2 injoignable" },
  }[health];

  return (
    <span className={`df-pill ${meta.pill} !hidden md:!inline-flex`} title="État de la Gateway et du service M2">
      <span className="df-pill__dot" />
      {meta.text}
    </span>
  );
}
