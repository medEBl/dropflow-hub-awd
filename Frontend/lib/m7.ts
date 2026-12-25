/**
 * Client de l'API de M7 — support-service (contrat : Documentation/contracts/m7.md).
 * Les appels passent par /api/m7/** (route Next.js) qui ajoute le jeton Keycloak côté serveur.
 */
import { normalizeRoles, STATUS_META, type ExchangeStatus } from "./m6";

// ---- Tickets de conseil marketing ----
export type TicketStatus = "OPEN" | "ANSWERED" | "CLOSED";
export type AdPlatform = "FACEBOOK" | "INSTAGRAM" | "TIKTOK" | "GOOGLE" | "OTHER";

export interface TicketReply {
  author: string;
  message: string;
  repliedAt: string;
}

export interface Ticket {
  id: string;
  merchantId: string;
  createdBy: string;
  platform: AdPlatform;
  subject: string;
  message: string;
  /** Budget par jour de la campagne, en TND. */
  dailyBudget: number | null;
  status: TicketStatus;
  replies: TicketReply[];
  createdAt: string;
  updatedAt: string;
  closedBy: string | null;
  closedAt: string | null;
}

export interface CreateTicket {
  /** Obligatoire pour un administrateur ; ignoré pour un marchand (pris dans son jeton). */
  merchantId?: string;
  platform: AdPlatform;
  subject: string;
  message: string;
  dailyBudget?: number;
}

export const TICKET_STATUSES: TicketStatus[] = ["OPEN", "ANSWERED", "CLOSED"];

export const TICKET_META: Record<TicketStatus, { label: string; pill: string; color: string }> = {
  OPEN: { label: "En attente", pill: "is--received", color: "var(--df-sky)" },
  ANSWERED: { label: "Répondu", pill: "is--imported", color: "var(--df-aqua)" },
  CLOSED: { label: "Fermé", pill: "is--neutral", color: "var(--df-n500)" },
};

export const PLATFORM_LABEL: Record<AdPlatform, string> = {
  FACEBOOK: "Facebook Ads",
  INSTAGRAM: "Instagram Ads",
  TIKTOK: "TikTok Ads",
  GOOGLE: "Google Ads",
  OTHER: "Autre",
};

// ---- Journal des événements ----
export type EventSource = "M1" | "M2" | "M3" | "M4" | "M5" | "M6";
export type EventLevel = "INFO" | "WARNING";

export interface SystemEvent {
  id: string;
  eventType: string;
  source: EventSource;
  level: EventLevel;
  routingKey: string;
  orderId: string | null;
  merchantId: string | null;
  occurredAt: string;
  receivedAt: string;
  payload: Record<string, unknown>;
}

export interface EventPage {
  items: SystemEvent[];
  page: number;
  size: number;
  total: number;
}

export interface ServiceStats {
  source: EventSource;
  total: number;
  warnings: number;
  lastEventAt: string | null;
  types: { eventType: string; count: number }[];
}

export interface EventStats {
  total: number;
  warnings: number;
  services: ServiceStats[];
}

export const SOURCE_LABEL: Record<EventSource, string> = {
  M1: "Produits",
  M2: "Intégrations",
  M3: "Commandes",
  M4: "Logistique",
  M5: "Transactions",
  M6: "Échanges",
};

/** Noms lisibles des événements ; un type inconnu s'affiche tel quel. */
const EVENT_LABEL: Record<string, string> = {
  STOCK_LOW_ALERT: "Stock bas",
  WEBHOOK_RECEIVED: "Webhook reçu",
  EXTERNAL_ORDER_IMPORTED: "Commande importée",
  WEBHOOK_SYNC_FAILED: "Import échoué",
  ORDER_CONFIRMED: "Commande confirmée",
  ORDER_CANCELLED: "Commande annulée",
  PARCEL_DELIVERED: "Colis livré",
  SHIPMENT_STATUS_UPDATED: "Suivi du colis",
  EXCHANGE_LOGGED: "Échange mis à jour",
};
export const eventLabel = (type: string) => EVENT_LABEL[type] ?? type;

/** De quoi il s'agit, en une ligne : commande, marchand, article, statut, motif. */
export function eventSummary({ orderId, merchantId, payload }: SystemEvent): string {
  const text = (field: string) => (typeof payload[field] === "string" ? (payload[field] as string) : "");
  const status = text("status");
  return [
    orderId && `Commande ${orderId}`,
    merchantId,
    text("variantSku"),
    typeof payload.remainingSharedStock === "number" && `reste ${payload.remainingSharedStock}`,
    text("externalOrderId") && `n° boutique ${text("externalOrderId")}`,
    STATUS_META[status as ExchangeStatus]?.label ?? status,
    text("reason"),
  ]
    .filter(Boolean)
    .join(" · ");
}

// ---- Rôles (mêmes règles que le backend M7, section 1 du contrat) ----
const has = (roles: string[], ...wanted: string[]) => normalizeRoles(roles).some((r) => wanted.includes(r));

export const can = {
  tickets: (roles: string[]) => has(roles, "MERCHANT", "SUPPORT", "ADMIN"),
  create: (roles: string[]) => has(roles, "MERCHANT", "ADMIN"),
  /** Un administrateur ouvre un ticket au nom d'un marchand : il doit dire lequel. */
  chooseMerchant: (roles: string[]) => has(roles, "SUPPORT", "ADMIN"),
  reply: (roles: string[]) => has(roles, "SUPPORT", "ADMIN"),
  events: (roles: string[]) => has(roles, "ADMIN"),
};

// ---- Appels ----
export class M7Error extends Error {
  constructor(
    public status: number,
    message: string
  ) {
    super(message);
  }
}

/** Appel JSON de l'API M7. Les erreurs RFC 7807 (title / detail / errors) deviennent des M7Error lisibles. */
async function m7<T>(path: string, init: RequestInit = {}): Promise<T> {
  const res = await fetch(`/api/m7/${path}`, {
    cache: "no-store",
    ...init,
    headers: { "Content-Type": "application/json", ...init.headers },
  });
  const text = await res.text();
  let body: unknown = null;
  try {
    body = text ? JSON.parse(text) : null;
  } catch {
    /* réponse non JSON (page d'erreur d'un proxy) : seul le code HTTP est utile */
  }
  if (!res.ok) {
    const problem = (body ?? {}) as { title?: string; detail?: string; errors?: Record<string, string> };
    const fields = Object.entries(problem.errors ?? {}).map(([field, message]) => `${field} : ${message}`);
    const fallback = res.status === 503 ? "M7 ne répond pas. Le service est-il démarré ?" : `HTTP ${res.status}`;
    throw new M7Error(res.status, [problem.detail || problem.title || fallback, fields.join(" · ")].filter(Boolean).join(" — "));
  }
  return body as T;
}

const send = (method: "POST" | "PUT", body?: unknown): RequestInit => ({ method, body: body === undefined ? undefined : JSON.stringify(body) });

export const tickets = {
  list: () => m7<Ticket[]>("support/tickets"),
  get: (id: string) => m7<Ticket>(`support/tickets/${encodeURIComponent(id)}`),
  create: (body: CreateTicket) => m7<Ticket>("support/tickets", send("POST", body)),
  reply: (id: string, message: string) => m7<Ticket>(`support/tickets/${encodeURIComponent(id)}/reply`, send("PUT", { message })),
  close: (id: string) => m7<Ticket>(`support/tickets/${encodeURIComponent(id)}/close`, send("PUT")),
};

export interface EventFilters {
  source?: EventSource;
  level?: EventLevel;
  orderId?: string;
  page?: number;
  size?: number;
}

export const events = {
  list: (filters: EventFilters) => {
    const query = new URLSearchParams();
    Object.entries(filters).forEach(([key, value]) => value !== undefined && value !== "" && query.set(key, String(value)));
    return m7<EventPage>(`events?${query}`);
  },
  stats: () => m7<EventStats>("events/stats"),
};
