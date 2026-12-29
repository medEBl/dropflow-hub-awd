"use client";

import { useEffect } from "react";
import { ErrorBanner } from "@/components/ui/kit";

/** Filet de sécurité : une page qui échoue garde le menu et propose de réessayer. */
export default function PageError({ error, reset }: { error: Error; reset: () => void }) {
  useEffect(() => console.error(error), [error]);
  return <ErrorBanner message="Cette page n'a pas pu s'afficher." onRetry={reset} />;
}
