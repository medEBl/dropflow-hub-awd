/** Colis et livraisons. */
import { requestJson, requestText, send } from "./http";

export { ApiError as M4Error, SESSION_EXPIRED } from "./http";

export type ParcelStatus = "TO_COLLECT" | "COLLECTED" | "PACKED" | "IN_TRANSIT" | "DELIVERED" | "FAILED" | "ANOMALY";

/** quantity : null si la quantité n'est pas connue. */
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

/** Client à livrer, lu par la logistique dans la commande. */
export interface Recipient {
  orderId: number;
  fullName: string | null;
  phone: string | null;
  address: string | null;
  city: string | null;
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

/** Prochaine action possible sur un colis ; null si le parcours est terminé. */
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

// ---- Rôles (mêmes règles que le service) ----
/** Rôles qui ouvrent la page : lecture des colis. */
export const LOGISTICS_ROLES = ["LOGISTICS", "ADMIN", "AGENT", "SUPPORT", "FINANCE_AGENT", "MERCHANT"];
const STAFF_ROLES = LOGISTICS_ROLES.filter((r) => r !== "MERCHANT");

const has = (roles: string[], wanted: string[]) => roles.some((r) => wanted.includes(r));

export const can = {
  read: (roles: string[]) => has(roles, LOGISTICS_ROLES),
  /** Collectes, emballage, expédition, livraison, bordereau. */
  act: (roles: string[]) => has(roles, ["LOGISTICS", "ADMIN"]),
  /** Le personnel voit tous les marchands ; un marchand seul ne voit que ses colis. */
  allMerchants: (roles: string[]) => has(roles, STAFF_ROLES),
};

// ---- Appels ----
const json = <T>(path: string, init?: RequestInit) => requestJson<T>("m4", path, init);

/** Champ obligatoire, remplacé côté service par l'utilisateur connecté. */
const AGENT = "web";

export const logistics = {
  parcels: () => json<Parcel[]>("logistics/parcels"),
  parcel: (id: number | string) => json<Parcel>(`logistics/parcels/${id}`),
  recipient: (id: number) => json<Recipient>(`logistics/parcels/${id}/recipient`),
  carriers: () => json<{ id: number; name: string }[]>("logistics/carriers"),
  /** Bordereau d'expédition, en texte. */
  label: (id: number) => requestText("m4", `logistics/parcels/${id}/label`),
  pickups: (status: Pickup["status"] = "TO_COLLECT") => json<Pickup[]>(`logistics/pickups?status=${status}`),
  collect: (pickupId: number, productAvailable: boolean, notes?: string) =>
    json<Pickup>(`logistics/pickups/${pickupId}/collect`, send("PUT", { productAvailable, notes })),
  pack: (id: number, body: PackParcel) =>
    json<{ trackingNumber: string }>(`logistics/parcels/${id}/pack`, send("POST", { logisticsAgentId: AGENT, ...body })),
  ship: (id: number) => json<Parcel>(`logistics/parcels/${id}/ship`, send("PUT")),
  deliver: (id: number, codCollected?: number) => json<Parcel>(`logistics/parcels/${id}/deliver`, send("PUT", { codCollected })),
  fail: (id: number, reason: string) => json<Parcel>(`logistics/parcels/${id}/fail`, send("PUT", { reason })),
};
