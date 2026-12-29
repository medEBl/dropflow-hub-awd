"use client";

import { useEffect, useState } from "react";
import { Mark } from "@/components/ui/Logo";

const KEY = "df-entering";

/** À appeler juste avant de quitter le site pour la connexion : l'arrivée sera animée. */
export function markEntering() {
  try {
    sessionStorage.setItem(KEY, "1");
  } catch {
    /* sans stockage : pas d'animation, rien d'autre ne change */
  }
}

/** Rideau de marque plein écran : `leaving` le ferme (déconnexion), sinon il s'ouvre une fois après la connexion. */
export function Curtain({ name, leaving }: { name: string; leaving: boolean }) {
  const [entering, setEntering] = useState(false);
  useEffect(() => {
    try {
      if (sessionStorage.getItem(KEY) !== "1") return;
      sessionStorage.removeItem(KEY);
    } catch {
      return;
    }
    setEntering(true);
    const timer = setTimeout(() => setEntering(false), 1900);
    return () => clearTimeout(timer);
  }, []);
  if (!entering && !leaving) return null;
  return (
    <div className={`df-curtain ${leaving ? "is--leaving" : ""}`} role="status">
      <div className="df-curtain__body">
        <Mark />
        <p className="df-h-xl">{leaving ? "À bientôt" : `Bonjour ${name}`}</p>
      </div>
    </div>
  );
}
