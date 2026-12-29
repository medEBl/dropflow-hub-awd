/** Commandes et appels de confirmation. */
import { query, requestJson, send } from "./http";

export type OrderStatus = "PENDING_CALL" | "TO_CALL_BACK" | "CONFIRMED" | "CANCELLED" | "CLOSED";
export type CallOutcome = "ANSWERED" | "NO_ANSWER" | "WRONG_NUMBER";

export interface Customer {
  id: number;
  fullName: string;
  phone: string;
  address: string | null;
  city: string | null;
}

export interface OrderItem {
  id: number;
  productId: string;
  variantSku: string | null;
  quantity: number;
  supplierPrice: number | null;
  sellingPrice: number;
}

export interface Attempt {
  id: number;
  agentId: string;
  outcome: CallOutcome;
  attemptedAt: string;
}

export interface Order {
  id: number;
  externalId: string;
  source: string;
  merchantId: string;
  status: OrderStatus;
  totalAmount: number;
  assignedAgentId: string | null;
  notes: string | null;
  createdAt: string;
  customer: Customer | null;
  items: OrderItem[];
  attempts: Attempt[];
}

export interface HistoryLine {
  fromStatus: OrderStatus | null;
  toStatus: OrderStatus;
  changedBy: string;
  changedAt: string;
}

export interface CreateOrder {
  merchantId: string;
  customer: { fullName: string; phone: string; address: string; city?: string };
  items: { productId: string; variantSku: string; quantity: number; supplierPrice: number; sellingPrice: number }[];
  externalId?: string;
  source?: string;
  totalAmount?: number;
}

export const STATUSES: OrderStatus[] = ["PENDING_CALL", "TO_CALL_BACK", "CONFIRMED", "CANCELLED", "CLOSED"];

export const STATUS_META: Record<OrderStatus, { label: string; pill: string; color: string }> = {
  PENDING_CALL: { label: "À appeler", pill: "is--received", color: "var(--df-sky)" },
  TO_CALL_BACK: { label: "À rappeler", pill: "is--quarantined", color: "var(--df-amber)" },
  CONFIRMED: { label: "Confirmée", pill: "is--imported", color: "var(--df-aqua)" },
  CANCELLED: { label: "Annulée", pill: "is--rejected", color: "var(--df-coral)" },
  CLOSED: { label: "Terminée", pill: "is--neutral", color: "var(--df-n500)" },
};

export const OUTCOME_LABEL: Record<CallOutcome, string> = {
  ANSWERED: "Client joint",
  NO_ANSWER: "Pas de réponse",
  WRONG_NUMBER: "Mauvais numéro",
};

/** Annulation possible après 3 appels sans réponse, ou si le client a été joint (refus). */
export const MAX_NO_ANSWER = 3;

/** Statuts dans lesquels une commande est encore « à appeler » (appel, confirmation, annulation possibles). */
export const CALLABLE: OrderStatus[] = ["PENDING_CALL", "TO_CALL_BACK"];

/** Une saisie par erreur : commande manuelle dont personne ne s'est encore occupé. */
export const deletable = (o: Order) => o.source === "MANUAL" && o.status === "PENDING_CALL" && !o.assignedAgentId && !o.attempts.length;

// ---- Rôles (mêmes règles que le service) ----
const ALIASES: Record<string, string> = {
  ECOMMERCANT: "MERCHANT",
  AGENT_CONFIRMATION: "AGENT",
  AGENT_LOGISTIQUE: "LOGISTICS",
  AGENT_SUPPORT: "SUPPORT",
};

export function normalizeRoles(roles: string[]): string[] {
  return Array.from(new Set(roles.flatMap((r) => (ALIASES[r] ? [r, ALIASES[r]] : [r]))));
}

const has = (roles: string[], ...wanted: string[]) => normalizeRoles(roles).some((r) => wanted.includes(r));

export const can = {
  read: (roles: string[]) => has(roles, "AGENT", "ADMIN", "SUPPORT", "MERCHANT", "LOGISTICS"),
  create: (roles: string[]) => has(roles, "MERCHANT", "AGENT", "ADMIN"),
  /** File d'appels, appel, confirmation, annulation. */
  call: (roles: string[]) => has(roles, "AGENT", "ADMIN"),
  close: (roles: string[]) => has(roles, "LOGISTICS", "ADMIN"),
  /** Le personnel voit tous les marchands ; un marchand seul ne voit et ne crée que ses commandes. */
  allMerchants: (roles: string[]) => has(roles, "AGENT", "ADMIN", "SUPPORT", "LOGISTICS"),
};

/** Rôles qui ouvrent les pages commandes et confirmation. */
export const ORDER_ROLES = ["AGENT", "ADMIN", "SUPPORT", "MERCHANT", "LOGISTICS", ...Object.keys(ALIASES)];
export const CALL_CENTER_ROLES = ["AGENT", "ADMIN", "AGENT_CONFIRMATION"];

// ---- Appels ----
const m3 = <T>(path: string, init?: RequestInit) => requestJson<T>("m3", path, init);

export const orders = {
  list: (status?: OrderStatus | "ALL", merchantId?: string) =>
    m3<Order[]>(`orders${query({ status: status === "ALL" ? undefined : status, merchantId })}`),
  get: (id: number | string) => m3<Order>(`orders/${id}`),
  history: (id: number | string) => m3<HistoryLine[]>(`orders/${id}/history`),
  create: (body: CreateOrder) => m3<Order>("orders", send("POST", body)),
  /** Prochaine commande à appeler, attribuée à l'agent connecté ; null si la file est vide. */
  next: () => m3<Order | null>("orders/queue"),
  call: (id: number, outcome: CallOutcome) => m3<Order>(`orders/${id}/calls`, send("POST", { outcome })),
  confirm: (id: number, verifiedAddress: string, notes?: string) => m3<Order>(`orders/${id}/confirm`, send("PUT", { verifiedAddress, notes })),
  cancel: (id: number, reason: string) => m3<Order>(`orders/${id}/cancel`, send("PUT", { reason })),
  remove: (id: number) => m3<null>(`orders/${id}`, send("DELETE")),
  close: (id: number) => m3<Order>(`orders/${id}/close`, send("PUT", {})),
};
