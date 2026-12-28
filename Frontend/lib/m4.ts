/**
 * Client de l'API de M4 — logistique-service (contrat : Backend/m4-logistics-service/README.md).
 * Les appels passent par /api/m4/** (route Next.js) qui ajoute le jeton Keycloak côté serveur.
 * L'agent qui agit est celui du jeton : M4 ignore le logisticsAgentId du corps quand la sécurité est active.
 */

export type ParcelStatus = "TO_COLLECT" | "COLLECTED" | "PACKED" | "IN_TRANSIT" | "DELIVERED" | "FAILED" | "ANOMALY";

/** quantity : null si M3 n'a transmis que le premier article, sans quantité. */
export interface ParcelItem {
  productId: string | null;
  sku: string | null;
  quantity: number | null;
}

export interface Parcel {
  id: number;
  orderId: number | null;
  exchangeId: number | null;
  type: "ORDER" | "EXCHANGE_REPLACEMENT";
  merchantId: string | null;
  items: ParcelItem[];
  status: ParcelStatus;
  trackingNumber: string | null;
  carrierName: string | null;
  packageWeightGrams: number | null;
  codAmount: number | null;
  codCollected: number | null;
  failureReason: string | null;
  createdAt: string | null;
  packedAt: string | null;
  shippedAt: string | null;
  deliveredAt: string | null;
}

export interface Pickup {
  id: number;
  parcelId: number;
  orderId: number | null;
  supplierId: string | null;
  productId: string | null;
  status: "TO_COLLECT" | "COLLECTED" | "FAILED";
  scheduledAt: string | null;
  collectedAt: string | null;
  collectedBy: string | null;
  notes: string | null;
}

export interface PackParcel {
  carrierName: string;
  packageWeightGrams: number;
  dimensions?: string;
  qualityNotes?: string;
}

/** Parcours normal d'un colis, dans l'ordre. FAILED et ANOMALY sont les deux sorties en incident. */
export const PIPELINE: ParcelStatus[] = ["TO_COLLECT", "COLLECTED", "PACKED", "IN_TRANSIT", "DELIVERED"];
export const INCIDENTS: ParcelStatus[] = ["FAILED", "ANOMALY"];
export const STATUSES: ParcelStatus[] = [...PIPELINE, ...INCIDENTS];

/** Pastilles du thème commun (classes df-pill de app/integrations/flow.css). */
export const STATUS_META: Record<ParcelStatus, { label: string; pill: string; color: string }> = {
  TO_COLLECT: { label: "À collecter", pill: "is--quarantined", color: "var(--df-amber)" },
  COLLECTED: { label: "Collecté", pill: "is--violet", color: "var(--df-accent)" },
  PACKED: { label: "Emballé", pill: "is--neutral", color: "var(--df-n500)" },
  IN_TRANSIT: { label: "En livraison", pill: "is--received", color: "var(--df-sky)" },
  DELIVERED: { label: "Livré", pill: "is--imported", color: "var(--df-aqua)" },
  FAILED: { label: "Livraison échouée", pill: "is--rejected", color: "var(--df-coral)" },
  ANOMALY: { label: "Produit indisponible", pill: "is--rejected", color: "var(--df-coral)" },
};

export type ParcelAction = "collect" | "pack" | "ship" | "deliver";

/** Prochaine action possible sur un colis (mêmes transitions que Shipment.java) ; null si le parcours est terminé. */
export function nextAction(status: ParcelStatus): ParcelAction | null {
  switch (status) {
    case "TO_COLLECT":
      return "collect";
    case "COLLECTED":
      return "pack";
    case "PACKED":
      return "ship";
    case "IN_TRANSIT":
      return "deliver";
    default:
      return null;
  }
}

export const ACTION_LABEL: Record<ParcelAction, string> = {
  collect: "Collecter",
  pack: "Emballer",
  ship: "Expédier",
  deliver: "Livrer",
};

// ---- Rôles (mêmes règles que SecurityConfig de M4 ; noms du realm dropflow) ----
/** Rôles qui ouvrent la page : lecture des colis. */
export const LOGISTICS_ROLES = ["LOGISTICS", "ADMIN", "AGENT", "SUPPORT", "FINANCE_AGENT", "MERCHANT"];
const STAFF_ROLES = LOGISTICS_ROLES.filter((r) => r !== "MERCHANT");

const has = (roles: string[], wanted: string[]) => roles.some((r) => wanted.includes(r));

export const can = {
  read: (roles: string[]) => has(roles, LOGISTICS_ROLES),
  /** Collectes, emballage, expédition, livraison, bordereau. */
  act: (roles: string[]) => has(roles, ["LOGISTICS", "ADMIN"]),
  /** Le personnel voit tous les marchands ; un marchand seul ne voit que ses colis (règle de M4). */
  allMerchants: (roles: string[]) => has(roles, STAFF_ROLES),
};

// ---- Appels ----
/** Tout 401 : le site garde son cookie 30 jours, mais Keycloak ferme la session bien avant (voir ui.tsx, LoadError). */
export const SESSION_EXPIRED = "Votre session a expiré. Reconnectez-vous pour continuer.";

export class M4Error extends Error {
  constructor(
    public status: number,
    message: string
  ) {
    super(message);
  }
}

interface Problem {
  title?: string;
  detail?: string;
  message?: string;
  errors?: Record<string, string>;
}

function problemMessage(status: number, text: string): string {
  let problem: Problem = {};
  try {
    problem = (JSON.parse(text) ?? {}) as Problem;
  } catch {
    // corps non JSON : message par défaut
  }
  if (status === 403) return "Votre rôle ne permet pas cette action (LOGISTICS ou ADMIN requis).";
  if (status === 409) return "Action impossible : le statut du colis a changé entre-temps. La page a été actualisée.";
  if (problem.errors) return Object.entries(problem.errors).map(([field, m]) => `${field} : ${m}`).join(" · ");
  return problem.detail || problem.message || problem.title || `Erreur HTTP ${status}`;
}

/** Appel de l'API M4 par le relais. Les erreurs (application/problem+json) deviennent des M4Error lisibles. */
async function request(path: string, init: RequestInit = {}): Promise<string> {
  const res = await fetch(`/api/m4/${path}`, {
    cache: "no-store",
    ...init,
    headers: { "Content-Type": "application/json", ...init.headers },
  });
  // Sans session, le middleware commun redirige vers /login : fetch suit et recevrait la page HTML
  if (res.status === 401 || res.redirected) throw new M4Error(401, SESSION_EXPIRED);
  const text = await res.text();
  if (!res.ok) throw new M4Error(res.status, problemMessage(res.status, text));
  return text;
}

const json = async <T>(path: string, init?: RequestInit) => JSON.parse(await request(path, init)) as T;
const put = (body?: unknown): RequestInit => ({ method: "PUT", body: body === undefined ? undefined : JSON.stringify(body) });

/** Exigé par la validation du corps de /pack ; M4 le remplace par l'utilisateur du jeton. */
const AGENT = "web";

export const logistics = {
  parcels: () => json<Parcel[]>("logistics/parcels"),
  parcel: (id: number | string) => json<Parcel>(`logistics/parcels/${id}`),
  /** Bordereau d'expédition, en texte. */
  label: (id: number) => request(`logistics/parcels/${id}/label`),
  pickups: (status: Pickup["status"] = "TO_COLLECT") => json<Pickup[]>(`logistics/pickups?status=${status}`),
  collect: (pickupId: number, productAvailable: boolean, notes?: string) =>
    json<Pickup>(`logistics/pickups/${pickupId}/collect`, put({ productAvailable, notes })),
  pack: (id: number, body: PackParcel) =>
    json<{ trackingNumber: string }>(`logistics/parcels/${id}/pack`, {
      method: "POST",
      body: JSON.stringify({ logisticsAgentId: AGENT, ...body }),
    }),
  ship: (id: number) => json<Parcel>(`logistics/parcels/${id}/ship`, put()),
  deliver: (id: number, codCollected?: number) => json<Parcel>(`logistics/parcels/${id}/deliver`, put({ codCollected })),
  fail: (id: number, reason: string) => json<Parcel>(`logistics/parcels/${id}/fail`, put({ reason })),
};
