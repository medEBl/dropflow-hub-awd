/** Boutiques connectées et commandes reçues. */
import { ApiError, requestJson, send } from "./http";

export type Platform = "SHOPIFY" | "WOOCOMMERCE";
export type OrderStatus = "RECEIVED" | "IMPORTED" | "REJECTED" | "QUARANTINED";
export type LogType =
  | "SHOP_CONNECTED"
  | "WEBHOOK_RECEIVED"
  | "WEBHOOK_DUPLICATE"
  | "SIGNATURE_REJECTED"
  | "ORDER_IMPORTED"
  | "ORDER_REJECTED"
  | "ORDER_QUARANTINED"
  | "SYNC_REQUESTED";

export interface Shop {
  id: string;
  name: string;
  platform: Platform;
  domain: string;
  active: boolean;
  webhookUrl: string;
  signatureHeader: string;
  createdAt: string;
}

export interface ShopConnected {
  shop: Shop;
  webhookSecret: string;
}

export interface OrderLine {
  sku: string;
  title: string | null;
  quantity: number;
  unitPrice: number | null;
}

export interface NormalizedOrder {
  customerName: string | null;
  customerPhone: string | null;
  customerEmail: string | null;
  shippingAddress: string | null;
  shippingCity: string | null;
  currency: string | null;
  totalAmount: number | null;
  cashOnDelivery: boolean;
  lines: OrderLine[];
  importedAt: string;
}

export interface ReceivedOrder {
  id: string;
  shopId: string;
  externalOrderId: string;
  status: OrderStatus;
  failureReason: string | null;
  attempts: number;
  receivedAt: string;
  processedAt: string | null;
  normalized: NormalizedOrder | null;
}

export interface ReceivedOrderDetail {
  order: ReceivedOrder;
  rawPayload: unknown;
}

export interface IntegrationLog {
  createdAt: string;
  type: LogType;
  shopId: string | null;
  rawOrderId: string | null;
  message: string | null;
}

export interface SyncResult {
  shopId: string;
  replayed: number;
}

const m2 = <T>(path: string, init?: RequestInit) => requestJson<T>("m2", path, init);
const enc = encodeURIComponent;

export const shops = {
  list: () => m2<Shop[]>("integrations/shops"),
  get: (id: string) => m2<Shop>(`integrations/shops/${enc(id)}`),
  connect: (body: { name: string; platform: Platform; domain: string }) => m2<ShopConnected>("integrations/shops", send("POST", body)),
  update: (id: string, body: { name: string; domain: string }) => m2<Shop>(`integrations/shops/${enc(id)}`, send("PUT", body)),
  remove: (id: string) => m2<null>(`integrations/shops/${enc(id)}`, send("DELETE")),
  setActive: (id: string, active: boolean) => m2<Shop>(`integrations/shops/${enc(id)}`, send("PATCH", { active })),
  orders: (id: string) => m2<ReceivedOrder[]>(`integrations/shops/${enc(id)}/orders`),
  logs: (id: string) => m2<IntegrationLog[]>(`integrations/shops/${enc(id)}/logs`),
  allLogs: () => m2<IntegrationLog[]>("integrations/logs"),
  order: (id: string) => m2<ReceivedOrderDetail>(`integrations/orders/${enc(id)}`),
  /** Relance les commandes en attente ; renvoie combien. */
  retry: async (id: string) => (await m2<SyncResult>(`integrations/shops/${enc(id)}/sync`, send("POST"))).replayed,
};

/** Base64(HMAC-SHA256(corps, secret)) — exactement ce que calculent Shopify et WooCommerce. */
async function signBase64(body: string, secret: string): Promise<string> {
  const enc = new TextEncoder();
  const key = await crypto.subtle.importKey("raw", enc.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const signature = new Uint8Array(await crypto.subtle.sign("HMAC", key, enc.encode(body)));
  let binary = "";
  signature.forEach((byte) => (binary += String.fromCharCode(byte)));
  return btoa(binary);
}

// ---- Clé de sécurité : montrée une seule fois ; gardée pour l'onglet seulement (sessionStorage) ----
const secretKey = (shopId: string) => `m2:secret:${shopId}`;

export function rememberSecret(shopId: string, secret: string) {
  try {
    sessionStorage.setItem(secretKey(shopId), secret);
  } catch {
    /* stockage indisponible : la clé reste à saisir à la main */
  }
}

export function recallSecret(shopId: string): string {
  try {
    return sessionStorage.getItem(secretKey(shopId)) ?? "";
  } catch {
    return "";
  }
}

// ---- Commande d'essai ----
interface SampleLine {
  sku: string;
  title: string;
  quantity: number;
  price: number;
}

/** Une commande au format réel de la plateforme (Shopify « orders/create », WooCommerce « order.created »). */
function buildSample(platform: Platform, lines: SampleLine[]): string {
  const id = Date.now() * 10 + Math.floor(Math.random() * 10);
  const total = lines.reduce((sum, l) => sum + l.quantity * l.price, 0);
  if (platform === "SHOPIFY") {
    return JSON.stringify(
      {
        id,
        name: `#${String(id).slice(-4)}`,
        email: "amine.bensalah@example.com",
        currency: "TND",
        total_price: total.toFixed(3),
        payment_gateway_names: ["Cash on Delivery (COD)"],
        customer: { first_name: "Amine", last_name: "Ben Salah", phone: "+21622123456" },
        shipping_address: {
          name: "Amine Ben Salah",
          address1: "12 rue de Marseille",
          city: "Tunis",
          zip: "1000",
          phone: "+21622123456",
        },
        line_items: lines.map((l, i) => ({ id: i + 1, sku: l.sku, title: l.title, quantity: l.quantity, price: l.price.toFixed(3) })),
      },
      null,
      2
    );
  }
  return JSON.stringify(
    {
      id,
      number: String(id),
      status: "processing",
      currency: "TND",
      total: total.toFixed(3),
      payment_method: "cod",
      billing: {
        first_name: "Sarra",
        last_name: "Trabelsi",
        email: "sarra.trabelsi@example.com",
        phone: "+21698765432",
        address_1: "Avenue Habib Bourguiba",
        city: "Sousse",
        postcode: "4000",
      },
      shipping: { first_name: "Sarra", last_name: "Trabelsi", address_1: "Avenue Habib Bourguiba", city: "Sousse", postcode: "4000", phone: "" },
      line_items: lines.map((l, i) => ({ id: i + 1, name: l.title, sku: l.sku, quantity: l.quantity, price: l.price })),
    },
    null,
    2
  );
}

/** Envoie une commande d'essai comme le ferait la boutique, signée avec sa clé. */
export async function sendTestOrder(shop: Shop, line: SampleLine, key: string): Promise<void> {
  const body = buildSample(shop.platform, [line]);
  try {
    await m2(`webhooks/${enc(shop.id)}/orders`, { method: "POST", body, headers: { [shop.signatureHeader]: await signBase64(body, key) } });
  } catch (e) {
    // Ici 401 = clé refusée, pas session expirée.
    if (e instanceof ApiError && e.status === 401) throw new ApiError(422, "Cette clé n'est pas celle de la boutique. Vérifiez-la puis réessayez.");
    throw e;
  }
}

// ---- Libellés ----
export const STATUSES: OrderStatus[] = ["IMPORTED", "RECEIVED", "QUARANTINED", "REJECTED"];
export const STATUS_META: Record<OrderStatus, { label: string; pill: string; color: string }> = {
  RECEIVED: { label: "En cours", pill: "is--received", color: "var(--df-sky)" },
  IMPORTED: { label: "Importée", pill: "is--imported", color: "var(--df-aqua)" },
  REJECTED: { label: "Refusée", pill: "is--rejected", color: "var(--df-coral)" },
  QUARANTINED: { label: "En attente", pill: "is--quarantined", color: "var(--df-amber)" },
};
export const PLATFORM_LABEL: Record<Platform, string> = { SHOPIFY: "Shopify", WOOCOMMERCE: "WooCommerce" };
export const LOG_META: Record<LogType, { label: string; pill: string }> = {
  SHOP_CONNECTED: { label: "Boutique connectée", pill: "is--violet" },
  WEBHOOK_RECEIVED: { label: "Commande reçue", pill: "is--received" },
  WEBHOOK_DUPLICATE: { label: "Déjà reçue", pill: "is--neutral" },
  SIGNATURE_REJECTED: { label: "Envoi refusé", pill: "is--rejected" },
  ORDER_IMPORTED: { label: "Commande importée", pill: "is--imported" },
  ORDER_REJECTED: { label: "Commande refusée", pill: "is--rejected" },
  ORDER_QUARANTINED: { label: "Mise en attente", pill: "is--quarantined" },
  SYNC_REQUESTED: { label: "Nouvel essai", pill: "is--received" },
};

/** Pourquoi une commande n'a pas été importée, en mots simples. */
export function reasonText(reason: string | null): string {
  if (!reason) return "";
  const texts = reason.split(" ; ").map((part) => {
    const sku = part.match(/(?::|pour) ([^\s:]+)(?: :|$)/)?.[1];
    const stock = part.match(/demandé (\d+), disponible (\d+)/);
    if (stock) return `Stock insuffisant pour ${sku} : ${stock[1]} demandés, ${stock[2]} disponibles`;
    if (/SKU inconnu/.test(part)) return `L'article ${sku} n'existe pas au catalogue`;
    if (/non commercialisable/.test(part)) return `L'article ${sku} n'est plus en vente`;
    if (/sans article/.test(part)) return "La commande ne contient aucun article";
    if (/Article sans SKU/.test(part)) return `Un article n'a pas de référence${part.includes(":") ? ` (${part.split(":")[1].trim()})` : ""}`;
    if (/Quantité invalide/.test(part)) return "La quantité d'un article n'est pas valide";
    return "Le catalogue ne répondait pas : la commande sera relancée";
  });
  return Array.from(new Set(texts)).join(". ");
}

/** Une ligne de l'historique, en mots simples. */
export function logText({ type, message }: IntegrationLog): string {
  const text = message ?? "";
  const number = text.match(/ommande (\S+)/)?.[1] ?? "";
  switch (type) {
    case "SHOP_CONNECTED":
      return `La boutique ${text.split(" ").pop()} est prête à envoyer ses commandes`;
    case "WEBHOOK_RECEIVED":
      return `Commande ${number} reçue de la boutique`;
    case "WEBHOOK_DUPLICATE":
      return `La commande ${number} avait déjà été reçue : rien n'a été ajouté`;
    case "SIGNATURE_REJECTED":
      return "Une commande est arrivée avec une clé de sécurité absente ou fausse. Vérifiez la clé dans votre boutique.";
    case "ORDER_IMPORTED": {
      const [, articles, total] = text.match(/^(\d+) article.*total (.+)$/) ?? [];
      return articles ? `${articles} article${Number(articles) > 1 ? "s" : ""}, total ${total}. Prête à être confirmée par téléphone` : "Prête à être confirmée par téléphone";
    }
    case "SYNC_REQUESTED":
      return `${text.match(/^\d+/)?.[0] ?? 0} commande(s) en attente relancée(s)`;
    default:
      return reasonText(text);
  }
}

/** Rôles qui ouvrent les pages boutiques. */
export const INTEGRATION_ROLES = ["ADMIN", "MERCHANT", "ECOMMERCANT", "SUPPORT", "AGENT_SUPPORT"];
