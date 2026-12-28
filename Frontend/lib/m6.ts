/**
 * Client de l'API de M6 — echanges-service (contrat : Documentation/contracts/m6.md).
 * Les appels passent par /api/m6/** (route Next.js) qui ajoute le jeton Keycloak côté serveur.
 */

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
  /** Taille ou couleur exacte retournée (SKU M1) ; null tant que M3 n'a pas confirmé la commande. */
  returnedSku: string | null;
  merchantId: string;
  requestedBy: string;
  reason: ExchangeReason;
  description: string | null;
  quantity: number;
  replacementProductId: string;
  /** SKU sorti du stock de M1 ; rempli à l'approbation. */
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

export const STATUSES: ExchangeStatus[] = ["PENDING_VERIFICATION", "INSPECTED", "APPROVED", "REJECTED", "CANCELLED"];

export const STATUS_META: Record<ExchangeStatus, { label: string; pill: string; color: string }> = {
  PENDING_VERIFICATION: { label: "En attente", pill: "is--received", color: "var(--df-sky)" },
  INSPECTED: { label: "Inspecté", pill: "is--quarantined", color: "var(--df-amber)" },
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

/** Seuls les articles intacts peuvent revenir en stock (règle de M6). */
export const RESTOCKABLE: ItemCondition[] = ["INTACT_SEALED", "INTACT_OPENED"];

// ---- Rôles (mêmes règles que le backend M6, section 1.1 du contrat ; noms du realm et alias acceptés) ----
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
  cancel: (roles: string[]) => has(roles, "MERCHANT", "AGENT", "SUPPORT", "ADMIN"),
};

/** Rôles M6 pour le contrôle d'accès des pages /exchanges (middleware). */
export const EXCHANGE_ROLES = ["MERCHANT", "AGENT", "LOGISTICS", "SUPPORT", "ADMIN", ...Object.keys(ALIASES)];

// ---- Appels ----
export class M6Error extends Error {
  constructor(
    public status: number,
    message: string,
    public errors?: Record<string, string>
  ) {
    super(message);
  }
}

function parseBody(text: string): unknown {
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch {
    return text;
  }
}

/** Appel JSON de l'API M6. Les erreurs RFC 7807 (title / detail / errors) deviennent des M6Error lisibles. */
export async function m6<T>(path: string, init: RequestInit = {}): Promise<T> {
  const res = await fetch(`/api/m6/${path.replace(/^\//, "")}`, {
    cache: "no-store",
    ...init,
    headers: { "Content-Type": "application/json", ...init.headers },
  });
  const body = parseBody(await res.text());
  if (!res.ok) {
    const problem = (typeof body === "object" && body ? body : {}) as {
      title?: string;
      detail?: string;
      errors?: Record<string, string>;
    };
    const fields = problem.errors ? Object.entries(problem.errors).map(([f, m]) => `${f} : ${m}`).join(" · ") : "";
    throw new M6Error(res.status, [problem.detail || problem.title || `HTTP ${res.status}`, fields].filter(Boolean).join(" — "), problem.errors);
  }
  return body as T;
}

export const exchanges = {
  list: (status?: ExchangeStatus | "ALL") => m6<Exchange[]>(`exchanges${status && status !== "ALL" ? `?status=${status}` : ""}`),
  get: (id: number | string) => m6<Exchange>(`exchanges/${id}`),
  create: (body: CreateExchange) => m6<Exchange>("exchanges", { method: "POST", body: JSON.stringify(body) }),
  inspect: (id: number, body: { itemCondition: ItemCondition; restockEligible: boolean; notes?: string }) =>
    m6(`exchanges/${id}/inspect`, { method: "POST", body: JSON.stringify(body) }),
  approve: (id: number, comment?: string) => m6(`exchanges/${id}/approve`, { method: "PUT", body: JSON.stringify({ comment }) }),
  reject: (id: number, reason: string) => m6(`exchanges/${id}/reject`, { method: "PUT", body: JSON.stringify({ reason }) }),
  cancel: (id: number, reason?: string) => m6(`exchanges/${id}/cancel`, { method: "PUT", body: JSON.stringify({ reason }) }),
};
