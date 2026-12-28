/**
 * Client de l'API de M3 — commandes-service (contrat : Documentation/contracts/m3.md).
 * Les appels passent par /api/m3/** (route Next.js) qui ajoute le jeton Keycloak côté serveur.
 * L'agent qui agit est toujours l'utilisateur du jeton : aucun agentId n'est envoyé.
 */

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

/** Pastilles du thème commun (classes df-pill de app/integrations/flow.css). */
export const STATUS_META: Record<OrderStatus, { label: string; pill: string; color: string }> = {
  PENDING_CALL: { label: "À appeler", pill: "is--received", color: "var(--df-sky)" },
  TO_CALL_BACK: { label: "À rappeler", pill: "is--quarantined", color: "var(--df-amber)" },
  CONFIRMED: { label: "Confirmée", pill: "is--imported", color: "var(--df-aqua)" },
  CANCELLED: { label: "Annulée", pill: "is--rejected", color: "var(--df-coral)" },
  CLOSED: { label: "Clôturée", pill: "is--neutral", color: "var(--df-n500)" },
};

export const OUTCOME_LABEL: Record<CallOutcome, string> = {
  ANSWERED: "Client joint",
  NO_ANSWER: "Pas de réponse",
  WRONG_NUMBER: "Mauvais numéro",
};

/** Règle métier de M3 : annulation possible après 3 appels sans réponse, ou si le client a été joint (refus). */
export const MAX_NO_ANSWER = 3;

/** Statuts dans lesquels une commande est encore « à appeler » (appel, confirmation, annulation possibles). */
export const CALLABLE: OrderStatus[] = ["PENDING_CALL", "TO_CALL_BACK"];

// ---- Rôles (mêmes règles que le backend M3, section 1.1 du contrat ; noms du realm et alias acceptés) ----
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
  /** Le personnel voit tous les marchands ; un marchand seul ne voit et ne crée que ses commandes (règle de M3). */
  allMerchants: (roles: string[]) => has(roles, "AGENT", "ADMIN", "SUPPORT", "LOGISTICS"),
};

/** Rôles M3 pour le contrôle d'accès des pages (middleware). */
export const ORDER_ROLES = ["AGENT", "ADMIN", "SUPPORT", "MERCHANT", "LOGISTICS", ...Object.keys(ALIASES)];
export const CALL_CENTER_ROLES = ["AGENT", "ADMIN", "AGENT_CONFIRMATION"];

// ---- Appels ----
/** Tout 401 : le site garde son cookie 30 jours, mais Keycloak ferme la session bien avant (voir ui.tsx, LoadError). */
export const SESSION_EXPIRED = "Votre session a expiré. Reconnectez-vous pour continuer.";

export class M3Error extends Error {
  constructor(
    public status: number,
    message: string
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

/**
 * Appel JSON de l'API M3. Les erreurs de M3 ({ status, error, message }) et celles du relais
 * ({ title, detail }) deviennent des M3Error lisibles. 204 (file vide) renvoie null.
 */
export async function m3<T>(path: string, init: RequestInit = {}): Promise<T> {
  const res = await fetch(`/api/m3/${path.replace(/^\//, "")}`, {
    cache: "no-store",
    ...init,
    headers: { "Content-Type": "application/json", ...init.headers },
  });
  if (res.status === 401) throw new M3Error(401, SESSION_EXPIRED);
  const body = parseBody(await res.text());
  if (!res.ok) {
    const problem = (typeof body === "object" && body ? body : {}) as {
      message?: string;
      detail?: string;
      title?: string;
      error?: string;
    };
    throw new M3Error(res.status, problem.message || problem.detail || problem.title || problem.error || `HTTP ${res.status}`);
  }
  return body as T;
}

const put = (body: unknown): RequestInit => ({ method: "PUT", body: JSON.stringify(body) });

export const orders = {
  list: (status?: OrderStatus | "ALL", merchantId?: string) => {
    const query = new URLSearchParams();
    if (status && status !== "ALL") query.set("status", status);
    if (merchantId) query.set("merchantId", merchantId);
    const q = query.toString();
    return m3<Order[]>(`orders${q ? `?${q}` : ""}`);
  },
  get: (id: number | string) => m3<Order>(`orders/${id}`),
  history: (id: number | string) => m3<HistoryLine[]>(`orders/${id}/history`),
  create: (body: CreateOrder) => m3<Order>("orders", { method: "POST", body: JSON.stringify(body) }),
  /** Prochaine commande à appeler, attribuée à l'agent connecté ; null si la file est vide. */
  next: () => m3<Order | null>("orders/queue"),
  call: (id: number, outcome: CallOutcome) => m3<Order>(`orders/${id}/calls`, { method: "POST", body: JSON.stringify({ outcome }) }),
  confirm: (id: number, verifiedAddress: string, notes?: string) => m3<Order>(`orders/${id}/confirm`, put({ verifiedAddress, notes })),
  cancel: (id: number, reason: string) => m3<Order>(`orders/${id}/cancel`, put({ reason })),
  close: (id: number) => m3<Order>(`orders/${id}/close`, put({})),
};
