"use client";

import { useEffect } from "react";
import { markEntering } from "@/components/shell/Transition";
import { Mark } from "@/components/ui/Logo";

/** Passage animé entre le site et la page de connexion. */
export default function Connecting({ returnTo }: { returnTo: string }) {
  useEffect(() => {
    markEntering();
    // replace : le bouton « précédent » revient à l'accueil, pas ici
    const timer = setTimeout(() => window.location.replace(`/api/auth/reconnect?returnTo=${encodeURIComponent(returnTo)}`), 450);
    return () => clearTimeout(timer);
  }, [returnTo]);
  return (
    <div className="df-connect" role="status">
      <Mark />
      <p className="df-h-m">Ouverture de votre espace</p>
      <span className="df-connect__bar" />
    </div>
  );
}
