"use client";

import { STATUS_META, type ExchangeStatus, type OrderVerification } from "@/lib/m6";

export function ExchangeStatusBadge({ status }: { status: ExchangeStatus }) {
  const meta = STATUS_META[status];
  return (
    <span className={`df-pill ${meta.pill} ${status === "PENDING_VERIFICATION" ? "is--live" : ""}`}>
      <span className="df-pill__dot" />
      {meta.label}
    </span>
  );
}

/** Résultat de la vérification de la commande auprès de M3 au moment de la demande. */
export function VerificationBadge({ value }: { value: OrderVerification }) {
  return value === "VERIFIED" ? (
    <span className="df-pill is--imported" title="Commande vérifiée auprès de M3">
      Commande vérifiée
    </span>
  ) : (
    <span className="df-pill is--quarantined" title="M3 était injoignable : à vérifier avant décision">
      Non vérifiée
    </span>
  );
}
