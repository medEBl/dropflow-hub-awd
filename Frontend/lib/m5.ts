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

export class M5Error extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

/** Spring Security répond 401 et 403 sans corps. */
function fallback(status: number) {
  if (status === 401) return "Votre session a expiré. Reconnectez-vous.";
  if (status === 403) return "Votre compte n’a pas accès à ces données financières.";
  return `Le service financier a répondu avec une erreur (HTTP ${status}).`;
}

async function call<T>(path: string, method = "GET", body?: unknown): Promise<T> {
  let response: Response;
  try {
    response = await fetch(`/api/m5/${path}`, {
      method,
      cache: "no-store",
      headers: { Accept: "application/json", "Content-Type": "application/json" },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new M5Error(0, "Connexion impossible. Vérifiez le réseau puis réessayez.");
  }
  const text = await response.text();
  let parsed: unknown = null;
  try {
    parsed = text ? JSON.parse(text) : null;
  } catch {
    parsed = null;
  }
  if (!response.ok) {
    const problem = (parsed ?? {}) as { title?: string; detail?: string; message?: string };
    throw new M5Error(response.status, problem.detail || problem.message || problem.title || fallback(response.status));
  }
  return parsed as T;
}

const id = encodeURIComponent;

export const m5 = {
  /** null tant qu'aucune commande n'a été réglée : M5 crée le wallet au premier règlement. */
  wallet: (ownerId: string) =>
    call<Wallet>(`wallets/${id(ownerId)}`).catch((error) => {
      if (error instanceof M5Error && error.status === 404) return null;
      throw error;
    }),
  history: (kind: "merchant" | "supplier", ownerId: string) =>
    call<Movement[]>(`transactions/${kind}/${id(ownerId)}/history`),
  payouts: (status?: PayoutStatus) => call<Payout[]>(`payouts${status ? `?status=${status}` : ""}`),
  requestPayout: (body: { amount: number; paymentMethod: string; paymentDetails: string; idempotencyKey: string }) =>
    call<Payout>("payouts", "POST", body),
  decidePayout: (payoutId: number, decision: "approve" | "reject", note?: string) =>
    call<Payout>(`payouts/${payoutId}/${decision}`, "PUT", { note: note || null }),
  report: (from: string, to: string) =>
    call<FinancialReport>(`transactions/platform/report?from=${id(from)}&to=${id(to)}`),
  rules: () => call<CommissionRule[]>("transactions/platform/commission-rules"),
  addRule: (body: { type: CommissionRuleType; rate: number; validFrom: string }) =>
    call<CommissionRule>("transactions/platform/commission-rules", "POST", body),
  settle: (orderId: number, codCollected: number) =>
    call<Settlement>("settlements/calculate", "POST", { orderId, codCollected }),
};
