/** Demandes de conseil et activité de la plateforme. */
import { query, requestJson, send } from "./http";
import { reasonText } from "./m2";
import { STATUS_META as ORDER_META } from "./m3";
import { STATUS_META as PARCEL_META } from "./m4";
import { normalizeRoles, STATUS_META as EXCHANGE_META } from "./m6";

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
  /** Obligatoire pour un administrateur ; ignoré pour un vendeur. */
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
  M2: "Boutiques",
  M3: "Commandes",
  M4: "Livraisons",
  M5: "Finances",
  M6: "Échanges",
};

/** Noms lisibles des événements. */
const EVENT_LABEL: Record<string, string> = {
  STOCK_LOW_ALERT: "Stock faible",
  WEBHOOK_RECEIVED: "Commande reçue d'une boutique",
  EXTERNAL_ORDER_IMPORTED: "Commande importée",
  WEBHOOK_SYNC_FAILED: "Import de commande échoué",
  ORDER_CONFIRMED: "Commande confirmée",
  ORDER_CANCELLED: "Commande annulée",
  PARCEL_DELIVERED: "Colis livré",
  SHIPMENT_STATUS_UPDATED: "Suivi du colis",
  EXCHANGE_LOGGED: "Échange mis à jour",
};
export const eventLabel = (type: string) => EVENT_LABEL[type] ?? "Mise à jour";

const STATUS_LABEL: Record<string, string> = Object.fromEntries(
  [EXCHANGE_META, PARCEL_META, ORDER_META].flatMap((metas) => Object.entries(metas).map(([status, meta]) => [status, meta.label]))
);

/** De quoi il s'agit, en une ligne : commande, article, stock restant, statut, raison. */
export function eventSummary({ source, orderId, payload }: SystemEvent): string {
  const text = (field: string) => (typeof payload[field] === "string" ? (payload[field] as string) : "");
  return [
    orderId ? `commande #${orderId}` : text("externalOrderId") && `commande ${text("externalOrderId")} de la boutique`,
    text("variantSku"),
    typeof payload.remainingSharedStock === "number" && `reste ${payload.remainingSharedStock} en stock`,
    STATUS_LABEL[text("status")]?.toLowerCase(),
    source === "M2" ? reasonText(text("reason")) : text("reason"),
  ]
    .filter(Boolean)
    .join(", ");
}

// ---- Rôles (mêmes règles que le service) ----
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
const m7 = <T>(path: string, init?: RequestInit) => requestJson<T>("m7", path, init);

export const tickets = {
  list: () => m7<Ticket[]>("support/tickets"),
  get: (id: string) => m7<Ticket>(`support/tickets/${encodeURIComponent(id)}`),
  create: (body: CreateTicket) => m7<Ticket>("support/tickets", send("POST", body)),
  update: (id: string, body: CreateTicket) => m7<Ticket>(`support/tickets/${encodeURIComponent(id)}`, send("PUT", body)),
  remove: (id: string) => m7<null>(`support/tickets/${encodeURIComponent(id)}`, send("DELETE")),
  reply: (id: string, message: string) => m7<Ticket>(`support/tickets/${encodeURIComponent(id)}/reply`, send("PUT", { message })),
  close: (id: string) => m7<Ticket>(`support/tickets/${encodeURIComponent(id)}/close`, send("PUT")),
};

// ---- Notifications ----
export type NotificationTopic = "ORDER" | "CALL" | "PARCEL" | "EXCHANGE" | "FINANCE" | "STOCK" | "SHOP" | "TICKET";

export interface Notification {
  id: string;
  topic: NotificationTopic;
  level: EventLevel;
  message: string;
  /** Commande, échange, produit ou question à ouvrir. */
  targetId: string | null;
  createdAt: string;
  read: boolean;
}

export interface NotificationList {
  /** Les 30 dernières. */
  items: Notification[];
  unread: number;
}

const PAGE: Record<NotificationTopic, string> = {
  ORDER: "/orders",
  CALL: "/call-center",
  PARCEL: "/logistics",
  EXCHANGE: "/exchanges",
  FINANCE: "/finance",
  STOCK: "/products",
  SHOP: "/integrations/logs",
  TICKET: "/support",
};
export const notificationLink = ({ topic, targetId }: Notification) => (targetId ? `${PAGE[topic]}/${encodeURIComponent(targetId)}` : PAGE[topic]);

export const notifications = {
  list: () => m7<NotificationList>("support/notifications"),
  read: (id: string) => m7<null>(`support/notifications/${encodeURIComponent(id)}/read`, send("PUT")),
  readAll: () => m7<null>("support/notifications/read", send("PUT")),
  /** Connexion ouverte (Server-Sent Events) : une par onglet affiché. */
  streamUrl: "/api/m7/support/notifications/stream",
};

export interface EventFilters {
  source?: EventSource;
  level?: EventLevel;
  orderId?: string;
  page?: number;
  size?: number;
}

export const events = {
  list: (filters: EventFilters) => m7<EventPage>(`events${query({ ...filters })}`),
  stats: () => m7<EventStats>("events/stats"),
};
