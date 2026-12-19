/**
 * Client de l'API de M1 — Product & Stock Service (contrat : Documentation/contracts/m1-product-stock/).
 * Les appels passent par /api/m1/** (route Next.js) qui ajoute le jeton Keycloak côté serveur.
 */

export type ProductStatus = "DRAFT" | "ACTIVE" | "ARCHIVED";
export type ReservationStatus = "ACTIVE" | "CONSUMED" | "CANCELLED" | "EXPIRED";
export type MovementType =
  | "INITIAL_STOCK"
  | "RESERVATION"
  | "RELEASE"
  | "EXPIRATION"
  | "DEDUCTION"
  | "DEDUCTION_REVERSAL"
  | "RESTOCK"
  | "ADJUSTMENT";

/** physicalStock et reservedStock ne sont renvoyés qu'au fournisseur propriétaire, à l'ADMIN et au SERVICE. */
export interface Variant {
  sku: string;
  attributes: Record<string, string> | null;
  wholesalePrice: number;
  physicalStock?: number | null;
  reservedStock?: number | null;
  availableStock?: number | null;
  lowStockThreshold?: number | null;
  active: boolean;
}

export interface Product {
  id: string;
  supplierId: string;
  name: string;
  description: string | null;
  brand: string | null;
  /** Lien http(s) vers la photo (absent des anciens produits). */
  imageUrl?: string | null;
  category: string | null;
  currency: string;
  status: ProductStatus;
  attributes: Record<string, string> | null;
  variants: Variant[];
  createdAt: string;
  updatedAt: string;
}

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface Movement {
  id: string;
  productId: string;
  variantSku: string;
  type: MovementType;
  quantity: number;
  reservationId: string | null;
  referenceId: string | null;
  merchantId: string | null;
  actor: string | null;
  createdAt: string;
}

export interface Reservation {
  reservationId: string;
  status: ReservationStatus;
  productId: string;
  variantSku: string;
  merchantId: string;
  reservedQty: number;
  consumedQty: number;
  releasedQty: number;
  remainingQty: number;
  createdAt: string;
  expiresAt: string;
}

export interface StockResult {
  productId: string;
  variantSku: string;
  physicalStock: number;
  reservedStock: number;
  availableStock: number;
  lowStockThreshold: number;
  duplicate: boolean;
}

export interface VariantInput {
  sku: string;
  attributes?: Record<string, string>;
  wholesalePrice: number;
  initialStock?: number;
  lowStockThreshold?: number;
}

export interface CreateProduct {
  name: string;
  description?: string;
  brand?: string;
  imageUrl?: string;
  category?: string;
  supplierId?: string;
  currency?: string;
  attributes?: Record<string, string>;
  publish: boolean;
  variants: VariantInput[];
}

export interface ListParams {
  page?: number;
  size?: number;
  q?: string;
  status?: ProductStatus;
  category?: string;
  supplierId?: string;
  inStock?: boolean;
}

// ---- Libellés et couleurs (classes df-pill du thème partagé) ----
export const STATUS_META: Record<ProductStatus, { label: string; pill: string; hint: string }> = {
  ACTIVE: { label: "Actif", pill: "is--imported", hint: "Visible des marchands, réservable" },
  DRAFT: { label: "Brouillon", pill: "is--quarantined", hint: "Visible de son fournisseur seulement" },
  ARCHIVED: { label: "Archivé", pill: "is--neutral", hint: "Retiré du catalogue, non réservable" },
};

export const RESERVATION_META: Record<ReservationStatus, { label: string; pill: string }> = {
  ACTIVE: { label: "Active", pill: "is--received" },
  CONSUMED: { label: "Consommée", pill: "is--imported" },
  CANCELLED: { label: "Annulée", pill: "is--neutral" },
  EXPIRED: { label: "Expirée", pill: "is--quarantined" },
};

/** `sign` : effet sur le stock disponible (+ il remonte, − il baisse, 0 neutre). */
export const MOVEMENT_META: Record<MovementType, { label: string; pill: string; sign: 1 | -1 | 0 }> = {
  INITIAL_STOCK: { label: "Stock initial", pill: "is--imported", sign: 1 },
  RESTOCK: { label: "Réapprovisionnement", pill: "is--imported", sign: 1 },
  RESERVATION: { label: "Réservation", pill: "is--received", sign: -1 },
  RELEASE: { label: "Libération", pill: "is--violet", sign: 1 },
  EXPIRATION: { label: "Expiration", pill: "is--quarantined", sign: 1 },
  DEDUCTION: { label: "Déduction (commande)", pill: "is--rejected", sign: -1 },
  DEDUCTION_REVERSAL: { label: "Annulation de déduction", pill: "is--violet", sign: 1 },
  ADJUSTMENT: { label: "Correction d'inventaire", pill: "is--neutral", sign: 0 },
};

export const CURRENCIES = ["TND", "EUR", "USD"];

// ---- Rôles (mêmes règles que le backend M1 ; noms du realm et alias acceptés) ----
const ALIASES: Record<string, string> = {
  FOURNISSEUR: "SUPPLIER",
  ECOMMERCANT: "MERCHANT",
};

export function normalizeRoles(roles: string[]): string[] {
  return Array.from(new Set(roles.flatMap((r) => (ALIASES[r] ? [r, ALIASES[r]] : [r]))));
}

const has = (roles: string[], ...wanted: string[]) => normalizeRoles(roles).some((r) => wanted.includes(r));

export const can = {
  read: (roles: string[]) => has(roles, "SUPPLIER", "MERCHANT", "ADMIN"),
  /** Publier, modifier, changer le statut, ajouter une variante, réapprovisionner, corriger le stock, journal. */
  manage: (roles: string[]) => has(roles, "SUPPLIER", "ADMIN"),
  reserve: (roles: string[]) => has(roles, "MERCHANT", "ADMIN"),
  /** Le stock physique et réservé n'est renvoyé qu'à ces rôles. */
  seeStock: (roles: string[]) => has(roles, "SUPPLIER", "ADMIN"),
  /** ADMIN : doit préciser le fournisseur / le marchand dans ses requêtes. */
  isAdmin: (roles: string[]) => has(roles, "ADMIN"),
  isMerchant: (roles: string[]) => has(roles, "MERCHANT") && !has(roles, "ADMIN"),
};

/** Rôles autorisés sur les pages /products (middleware). */
export const PRODUCT_ROLES = ["SUPPLIER", "MERCHANT", "ADMIN", ...Object.keys(ALIASES)];

// ---- Stock ----
export type StockLevel = "hidden" | "out" | "low" | "ok";

export function stockLevel(v: Pick<Variant, "availableStock" | "lowStockThreshold">): StockLevel {
  if (v.availableStock == null) return "hidden";
  if (v.availableStock <= 0) return "out";
  if (v.lowStockThreshold != null && v.availableStock <= v.lowStockThreshold) return "low";
  return "ok";
}

export const STOCK_META: Record<StockLevel, { label: string; pill: string }> = {
  hidden: { label: "—", pill: "is--neutral" },
  out: { label: "Rupture", pill: "is--rejected" },
  low: { label: "Stock bas", pill: "is--quarantined" },
  ok: { label: "En stock", pill: "is--imported" },
};

/** Niveau le plus critique parmi les variantes actives d'un produit. */
export function productStockLevel(p: Product): StockLevel {
  const levels = p.variants.filter((v) => v.active).map(stockLevel);
  if (levels.length === 0 || levels.every((l) => l === "hidden")) return "hidden";
  if (levels.includes("out")) return "out";
  if (levels.includes("low")) return "low";
  return "ok";
}

export const totalAvailable = (p: Product) => p.variants.reduce((sum, v) => sum + (v.availableStock ?? 0), 0);

export function priceRange(p: Product): string {
  const prices = p.variants.map((v) => v.wholesalePrice).filter((x) => typeof x === "number");
  if (prices.length === 0) return "—";
  const fmt = (n: number) => n.toLocaleString("fr-FR", { minimumFractionDigits: 2, maximumFractionDigits: 3 });
  const min = Math.min(...prices);
  const max = Math.max(...prices);
  return `${min === max ? fmt(min) : `${fmt(min)} – ${fmt(max)}`} ${p.currency}`;
}

// ---- Appels ----
export class M1Error extends Error {
  constructor(
    public status: number,
    message: string,
    public code?: string,
    public details?: string[]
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

/** Appel JSON de l'API M1. Les erreurs RFC 7807 (title / detail / code / errors) deviennent des M1Error lisibles. */
export async function m1<T>(path: string, init: RequestInit = {}): Promise<T> {
  const res = await fetch(`/api/m1/${path.replace(/^\//, "")}`, {
    cache: "no-store",
    ...init,
    headers: { "Content-Type": "application/json", ...init.headers },
  });
  const body = parseBody(await res.text());
  if (!res.ok) {
    const problem = (typeof body === "object" && body ? body : {}) as {
      title?: string;
      detail?: string;
      code?: string;
      errors?: string[];
      requestedQty?: number;
      availableStock?: number;
      variantSku?: string;
    };
    let message = problem.detail || problem.title || `HTTP ${res.status}`;
    if (problem.code === "INSUFFICIENT_STOCK" && problem.requestedQty != null) {
      message = `Stock insuffisant${problem.variantSku ? ` pour ${problem.variantSku}` : ""} : demandé ${problem.requestedQty}, disponible ${problem.availableStock ?? 0}.`;
    }
    const details = Array.isArray(problem.errors) ? problem.errors : undefined;
    throw new M1Error(res.status, [message, details?.join(" · ")].filter(Boolean).join(" — "), problem.code, details);
  }
  return body as T;
}

const json = (method: string, body?: unknown, headers?: Record<string, string>): RequestInit => ({
  method,
  headers,
  body: body === undefined ? undefined : JSON.stringify(body),
});

const enc = encodeURIComponent;

export const products = {
  list: (params: ListParams = {}) => {
    const qs = new URLSearchParams();
    Object.entries(params).forEach(([k, v]) => {
      if (v !== undefined && v !== "" && v !== false) qs.set(k, String(v));
    });
    return m1<Page<Product>>(`products${qs.size ? `?${qs}` : ""}`);
  },
  get: (id: string) => m1<Product>(`products/${enc(id.trim())}`),
  bySku: (sku: string) => m1(`products/sku/${enc(sku.trim())}`),
  create: (body: CreateProduct) => m1<Product>("products", json("POST", body)),
  update: (id: string, body: { name?: string; description?: string; brand?: string; imageUrl?: string; category?: string }) =>
    m1<Product>(`products/${enc(id)}`, json("PUT", body)),
  setStatus: (id: string, status: ProductStatus) => m1<Product>(`products/${enc(id)}/status`, json("PATCH", { status })),
  addVariant: (id: string, body: VariantInput) => m1<Product>(`products/${enc(id)}/variants`, json("POST", body)),
  updateVariant: (id: string, sku: string, body: { wholesalePrice?: number; lowStockThreshold?: number; active?: boolean }) =>
    m1<Product>(`products/${enc(id)}/variants/${enc(sku)}`, json("PUT", body)),
  restock: (id: string, body: { variantSku: string; quantity: number; referenceId?: string }) =>
    m1<StockResult>(`products/${enc(id)}/restock`, json("PUT", body)),
  setStock: (id: string, body: { variantSku: string; physicalStock: number }) =>
    m1<StockResult>(`products/${enc(id)}/stock`, json("PUT", body)),
  reserve: (id: string, body: { variantSku: string; reservedQty: number; durationHours?: number; merchantId?: string }, idempotencyKey: string) =>
    m1<Reservation>(`products/${enc(id)}/reserve`, json("POST", body, { "Idempotency-Key": idempotencyKey })),
  reservation: (id: string, reservationId: string) => m1<Reservation>(`products/${enc(id)}/reservations/${enc(reservationId.trim())}`),
  cancelReservation: (id: string, reservationId: string) => m1<Reservation>(`products/${enc(id)}/reservations/${enc(reservationId)}`, json("DELETE")),
  movements: (id: string, params: { sku?: string; page?: number; size?: number } = {}) => {
    const qs = new URLSearchParams();
    Object.entries(params).forEach(([k, v]) => v !== undefined && v !== "" && qs.set(k, String(v)));
    return m1<Page<Movement>>(`products/${enc(id)}/movements${qs.size ? `?${qs}` : ""}`);
  },
};
