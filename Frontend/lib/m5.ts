/** Portefeuilles, virements et rapports. */
import { ApiError, query, requestJson, send } from "./http";

export const STAFF_ROLES = ["ADMIN", "FINANCE_AGENT"];
export const MERCHANT_ROLES = ["MERCHANT", "ECOMMERCANT"];
export const SUPPLIER_ROLES = ["SUPPLIER", "FOURNISSEUR"];
export const FINANCE_ROLES = [...STAFF_ROLES, ...MERCHANT_ROLES, ...SUPPLIER_ROLES];

export type PayoutStatus = "REQUESTED" | "APPROVED" | "PAID" | "REJECTED" | "CANCELLED";
export type CommissionRuleType = "MARGIN" | "SALE";

export interface Wallet {
  ownerId: string;
  totalEarnings: number;
  availableBalance: number;
}

export interface Movement {
  orderId: number | null;
  payoutId: number | null;
  transactionType: string | null;
  amount: number;
  status: string;
  createdAt: string;
}

export interface Payout {
  id: number;
  merchantId: string;
  amount: number;
  status: PayoutStatus;
  paymentMethod: string | null;
  paymentDetails: string | null;
  note: string | null;
  requestedAt: string;
}

export interface FinancialReport {
  from: string;
  to: string;
  settledOrders: number;
  totalSales: number;
  totalSupplierShare: number;
  totalCommission: number;
  netProfit: number;
}

export interface CommissionRule {
  id: number;
  type: CommissionRuleType;
  rate: number;
  validFrom: string;
}

export interface Settlement {
  settlementId: number;
  orderId: number;
  merchantId: string;
  supplierEarning: number;
  platformCommission: number;
  merchantEarning: number;
}

export const PAYOUT_META: Record<PayoutStatus, { label: string; pill: string }> = {
  REQUESTED: { label: "En attente", pill: "is--quarantined" },
  APPROVED: { label: "Approuvé", pill: "is--imported" },
  PAID: { label: "Payé", pill: "is--imported" },
  REJECTED: { label: "Refusé", pill: "is--rejected" },
  CANCELLED: { label: "Annulé", pill: "is--neutral" },
};

const MOVEMENT_LABEL: Record<string, string> = {
  SUPPLIER_EARNING: "Vente livrée",
  MERCHANT_EARNING: "Bénéfice de vente",
  PLATFORM_COMMISSION: "Commission",
  REFUND: "Remboursement",
  RESERVATION: "Virement demandé",
  PAID: "Virement payé",
  REJECTED: "Virement refusé, montant rendu",
  CANCELLED: "Virement annulé, montant rendu",
};
export const movementLabel = (m: Movement) => MOVEMENT_LABEL[(m.payoutId ? m.status : m.transactionType) ?? ""] ?? "Mouvement";

/** « 12,50 » ou « 12.50 » ; NaN si ce n'est pas un montant positif avec deux décimales au plus. */
export const parseAmount = (value: string) => (/^\d{1,10}([.,]\d{1,2})?$/.test(value.trim()) ? Number(value.trim().replace(",", ".")) || NaN : NaN);

/** Date locale AAAA-MM-JJ (toISOString donnerait la veille juste après minuit). */
export const isoDay = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;

const call = <T>(path: string, method: "GET" | "POST" | "PUT" | "DELETE" = "GET", body?: unknown) =>
  requestJson<T>("m5", path, method === "GET" ? undefined : send(method, body));

const id = encodeURIComponent;

export const m5 = {
  /** null tant qu'aucune commande n'a été réglée : le portefeuille est créé au premier règlement. */
  wallet: (ownerId: string) =>
    call<Wallet>(`wallets/${id(ownerId)}`).catch((error) => {
      if (error instanceof ApiError && error.status === 404) return null;
      throw error;
    }),
  history: (kind: "merchant" | "supplier", ownerId: string) =>
    call<Movement[]>(`transactions/${kind}/${id(ownerId)}/history`),
  payouts: (status?: PayoutStatus) => call<Payout[]>(`payouts${query({ status })}`),
  requestPayout: (body: { amount: number; paymentMethod: string; paymentDetails: string; idempotencyKey: string }) =>
    call<Payout>("payouts", "POST", body),
  updatePayout: (payoutId: number, body: { paymentMethod: string; paymentDetails: string }) => call<Payout>(`payouts/${payoutId}`, "PUT", body),
  cancelPayout: (payoutId: number) => call<null>(`payouts/${payoutId}`, "DELETE"),
  decidePayout: (payoutId: number, decision: "approve" | "reject", note?: string) =>
    call<Payout>(`payouts/${payoutId}/${decision}`, "PUT", { note: note || null }),
  report: (from: string, to: string) =>
    call<FinancialReport>(`transactions/platform/report${query({ from, to })}`),
  rules: () => call<CommissionRule[]>("transactions/platform/commission-rules"),
  addRule: (body: { type: CommissionRuleType; rate: number; validFrom: string }) =>
    call<CommissionRule>("transactions/platform/commission-rules", "POST", body),
  updateRule: (ruleId: number, body: { type: CommissionRuleType; rate: number; validFrom: string }) =>
    call<CommissionRule>(`transactions/platform/commission-rules/${ruleId}`, "PUT", body),
  removeRule: (ruleId: number) => call<null>(`transactions/platform/commission-rules/${ruleId}`, "DELETE"),
  settle: (orderId: number, codCollected: number) =>
    call<Settlement>("settlements/calculate", "POST", { orderId, codCollected }),
};
