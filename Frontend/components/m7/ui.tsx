"use client";

import { TICKET_META, type EventLevel, type TicketStatus } from "@/lib/m7";

export function TicketStatusBadge({ status }: { status: TicketStatus }) {
  const meta = TICKET_META[status];
  return (
    <span className={`df-pill ${meta.pill} ${status === "OPEN" ? "is--live" : ""}`}>
      <span className="df-pill__dot" />
      {meta.label}
    </span>
  );
}

export function LevelBadge({ level }: { level: EventLevel }) {
  return level === "WARNING" ? <span className="df-pill is--quarantined">À surveiller</span> : <span className="df-pill is--neutral">Info</span>;
}
