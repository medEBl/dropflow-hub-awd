/** Échanges après livraison. */
import { query, requestJson, send } from "./http";

export type ExchangeStatus = "PENDING_VERIFICATION" | "INSPECTED" | "APPROVED" | "REJECTED" | "CANCELLED";
export type ExchangeReason = "WRONG_SIZE" | "WRONG_ITEM" | "DAMAGED_IN_TRANSIT" | "DEFECTIVE" | "OTHER";
export type ItemCondition =
  | "INTACT_SEALED"
  | "INTACT_OPENED"
  | "DEFECTIVE"
  | "DAMAGED_IN_TRANSIT"
  | "DAMAGED_BY_CUSTOMER"
  | "MISSING_PARTS";
export type OrderVerification = "VERIFIED" | "UNVERIFIED";

export interface Inspection {
  id: number;
  inspectorAgentId: string;
  itemCondition: ItemCondition;
  restockEligible: boolean;
  notes: string | null;
  inspectedAt: string;
}

export interface Exchange {
  id: number;
  orderId: string;
  productId: string;
  /** Taille ou couleur exacte retournée ; null tant que la commande n'est pas vérifiée. */
  returnedSku: string | null;
  merchantId: string;
  requestedBy: string;
  reason: ExchangeReason;
  description: string | null;
  quantity: number;
  replacementProductId: string;
  /** Article sorti du stock ; rempli à l'approbation. */
  replacementSku: string | null;
  status: ExchangeStatus;
  orderVerification: OrderVerification;
  decidedBy: string | null;
  decisionReason: string | null;
  decidedAt: string | null;
  createdAt: string;
  updatedAt: string;
  inspection: Inspection | null;
}

export interface CreateExchange {
  orderId: string;
  productId: string;
  returnedSku?: string;
  merchantId: string;
  reason: ExchangeReason;
  description?: string;
  quantity: number;
  replacementProductId?: string;
}

export type UpdateExchange = Pick<CreateExchange, "reason" | "description" | "quantity" | "replacementProductId">;

export const STATUSES: ExchangeStatus[] = ["PENDING_VERIFICATION", "INSPECTED", "APPROVED", "REJECTED", "CANCELLED"];

export const STATUS_META: Record<ExchangeStatus, { label: string; pill: string; color: string }> = {
  PENDING_VERIFICATION: { label: "En attente", pill: "is--received", color: "var(--df-sky)" },
  INSPECTED: { label: "Article contrôlé", pill: "is--quarantined", color: "var(--df-amber)" },
  APPROVED: { label: "Approuvé", pill: "is--imported", color: "var(--df-aqua)" },
  REJECTED: { label: "Refusé", pill: "is--rejected", color: "var(--df-coral)" },
  CANCELLED: { label: "Annulé", pill: "is--neutral", color: "var(--df-n500)" },
};

export const REASON_LABEL: Record<ExchangeReason, string> = {
  WRONG_SIZE: "Mauvaise taille",
  WRONG_ITEM: "Mauvais article",
  DAMAGED_IN_TRANSIT: "Abîmé pendant le transport",
  DEFECTIVE: "Défectueux",
  OTHER: "Autre",
};

export const CONDITION_LABEL: Record<ItemCondition, string> = {
  INTACT_SEALED: "Intact, scellé",
  INTACT_OPENED: "Intact, ouvert",
  DEFECTIVE: "Défectueux",
  DAMAGED_IN_TRANSIT: "Abîmé pendant le transport",
  DAMAGED_BY_CUSTOMER: "Abîmé par le client",
  MISSING_PARTS: "Pièces manquantes",
};

/** Seuls les articles intacts peuvent revenir en stock. */
export const RESTOCKABLE: ItemCondition[] = ["INTACT_SEALED", "INTACT_OPENED"];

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
  read: (roles: string[]) => has(roles, "MERCHANT", "AGENT", "LOGISTICS", "SUPPORT", "ADMIN"),
  create: (roles: string[]) => has(roles, "MERCHANT", "AGENT", "SUPPORT", "ADMIN"),
  inspect: (roles: string[]) => has(roles, "LOGISTICS", "ADMIN"),
  decide: (roles: string[]) => has(roles, "ADMIN"),
  /** Annuler, modifier ou supprimer, tant que l'article n'est pas contrôlé. */
  cancel: (roles: string[]) => has(roles, "MERCHANT", "AGENT", "SUPPORT", "ADMIN"),
};

/** Rôles qui ouvrent les pages échanges. */
export const EXCHANGE_ROLES = ["MERCHANT", "AGENT", "LOGISTICS", "SUPPORT", "ADMIN", ...Object.keys(ALIASES)];

// ---- Appels ----
const m6 = <T = unknown>(path: string, init?: RequestInit) => requestJson<T>("m6", path, init);

export const exchanges = {
  list: (status?: ExchangeStatus | "ALL") => m6<Exchange[]>(`exchanges${query({ status: status === "ALL" ? undefined : status })}`),
  get: (id: number | string) => m6<Exchange>(`exchanges/${id}`),
  create: (body: CreateExchange) => m6<Exchange>("exchanges", send("POST", body)),
  update: (id: number, body: UpdateExchange) => m6<Exchange>(`exchanges/${id}`, send("PUT", body)),
  remove: (id: number) => m6<null>(`exchanges/${id}`, send("DELETE")),
  inspect: (id: number, body: { itemCondition: ItemCondition; restockEligible: boolean; notes?: string }) =>
    m6(`exchanges/${id}/inspect`, send("POST", body)),
  approve: (id: number, comment?: string) => m6(`exchanges/${id}/approve`, send("PUT", { comment })),
  reject: (id: number, reason: string) => m6(`exchanges/${id}/reject`, send("PUT", { reason })),
  cancel: (id: number, reason?: string) => m6(`exchanges/${id}/cancel`, send("PUT", { reason })),
};
