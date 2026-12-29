/** Appels du navigateur vers les services de DropFlow, et messages d'erreur en mots simples. */

export const SESSION_EXPIRED = "Votre session a expiré. Reconnectez-vous pour continuer.";

export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
    /** Code d'erreur du service, pour réagir à un cas précis. */
    public code?: string
  ) {
    super(message);
  }
}

interface Problem {
  title?: string;
  detail?: string;
  message?: string;
  code?: string;
  errors?: Record<string, string> | string[];
  requestedQty?: number;
  availableStock?: number;
}

/** Messages des services (anglais ou techniques) → ce que l'utilisateur doit comprendre et faire. */
const KNOWN: [RegExp, string][] = [
  [/INSUFFICIENT_STOCK|stock insuffisant/i, "Il n'y a pas assez de stock pour cet article."],
  [/PRODUCT_NOT_ACTIVE|n'est pas actif/i, "Ce produit n'est pas en vente."],
  [/VARIANT_NOT_ACTIVE|variante .* désactivée/i, "Cette variante n'est plus en vente."],
  [/SKU_ALREADY_EXISTS|SKU déjà utilisé|SKU de ce produit existe|DUPLICATE_SKU/i, "Cette référence est déjà utilisée. Choisissez-en une autre."],
  [/STOCK_BELOW_RESERVED/i, "Le stock ne peut pas être inférieur à la quantité déjà réservée."],
  [/QUANTITY_TOO_LARGE/i, "La quantité demandée est trop grande."],
  [/DURATION_TOO_LONG/i, "La durée de réservation est trop longue."],
  [/RESERVATION_(CONSUMED|EXPIRED|NOT_ACTIVE)/i, "Cette réservation est déjà terminée."],
  [/Annulation impossible.*appels/i, "Annulation impossible : appelez le client au moins 3 fois, ou joignez-le d'abord."],
  [/existe deja pour la source/i, "Une commande avec ce numéro existe déjà."],
  [/variantSku/i, "Choisissez la variante exacte de l'article."],
  [/Produit ou SKU introuvable/i, "Un article de cette commande n'est plus au catalogue."],
  [/pas autorise a deduire|refuse la (deduction|demande)/i, "Le stock n'a pas pu être mis à jour. Réessayez dans un instant."],
  [/(est deja|est) au statut/i, "Cette commande a déjà été traitée. Actualisez la page."],
  [/open exchange request already exists/i, "Un échange est déjà en cours pour cet article."],
  [/exists in several sizes|size required/i, "Ce produit existe en plusieurs tailles ou couleurs : refusez cette demande et créez-en une avec la bonne variante."],
  [/Replacement product .* is not available|Replacement out of stock/i, "L'article de remplacement n'est plus en stock."],
  [/not eligible for (an )?exchange/i, "Cet article ne peut pas être échangé : la commande doit être livrée et contenir cet article."],
  [/restockEligible can only/i, "Seul un article intact peut être remis en stock."],
  [/Ticket .* is closed/i, "Cette demande est fermée."],
  [/exceeds available balance|InsufficientBalance/i, "Le montant dépasse votre solde disponible."],
  [/exchange-locked|Exchange locked/i, "L'article a déjà été contrôlé : cette demande ne peut plus être modifiée ni supprimée."],
  [/already answered or closed/i, "Un conseiller a déjà répondu : cette demande ne peut plus être modifiée ni supprimée."],
  [/Suppression impossible/i, "Cette commande est déjà en cours de traitement : elle ne peut plus être supprimée."],
  [/Commission rule .* already started/i, "Ce taux est déjà appliqué : ajoutez-en un nouveau pour le remplacer."],
  [/Payout is already/i, "Cette demande de virement a déjà été traitée."],
  [/(already settled|duplicate order)/i, "Cette commande est déjà réglée."],
  [/Only delivered orders|has status .* in M3/i, "Seule une commande livrée peut être réglée."],
  [/Order .* does not exist/i, "Cette commande n'existe pas."],
  [/cannot start in the past/i, "La date de début ne peut pas être dans le passé."],
  [/start date must not be after/i, "La date de début doit être avant la date de fin."],
  [/(Payout amount|Amount) .*(positive|outside)/i, "Ce montant n'est pas valide."],
  [/not packed yet/i, "Emballez d'abord le colis pour obtenir son bordereau."],
  [/Cannot .* parcel/i, "Le statut du colis a changé entre-temps. La page a été actualisée."],
  [/nom de domaine/i, "Entrez une adresse de boutique valide, par exemple ma-boutique.myshopify.com."],
];

/** Un texte déjà clair en français, sans nom de champ ni code, peut être montré tel quel. */
const READABLE = /[éèêàçù]| (est|la|le|les|des|une?|pas) /;
const TECHNICAL = /\bM\d\b|\b[a-z]+[A-Z]\w+|[A-Z]{3,}_[A-Z]|\bSKU\b|HTTP|https?:|JSON|jeton|token|Keycloak|Gateway|requête|localhost|null|Exception|>=|<=|\b(prd|res|sup|mrc)_/i;

const BY_STATUS: Record<number, string> = {
  400: "Certaines informations ne sont pas valides. Vérifiez le formulaire.",
  403: "Votre compte n'a pas accès à cette action.",
  404: "Élément introuvable. Il a peut-être été supprimé.",
  409: "La situation a changé entre-temps. Actualisez la page et réessayez.",
  429: "Trop de demandes à la fois. Patientez un instant.",
};

export function friendlyMessage(status: number, body: unknown): string {
  if (status === 401) return SESSION_EXPIRED;
  if (status >= 500) return "Service momentanément indisponible. Réessayez dans un instant.";
  const problem = (typeof body === "object" && body ? body : {}) as Problem;
  const detail = problem.detail || problem.message || "";
  const errors = Object.values(problem.errors ?? {});
  const raw = [problem.code, problem.title, detail, ...errors].filter(Boolean).join(" | ");
  if (problem.code === "INSUFFICIENT_STOCK" && problem.availableStock != null) {
    return `Stock insuffisant : il en reste ${problem.availableStock}.`;
  }
  const known = KNOWN.find(([pattern]) => pattern.test(raw));
  if (known) return known[1];
  const readable = [detail, ...errors].find((text) => text && READABLE.test(text) && !TECHNICAL.test(text));
  if (status !== 403 && readable) return readable.charAt(0).toUpperCase() + readable.slice(1);
  return BY_STATUS[status] ?? "L'opération n'a pas abouti. Réessayez.";
}

function parse(text: string): unknown {
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch {
    return text;
  }
}

/** Appelle /api/<service>[/<chemin>] et renvoie le texte de la réponse. Toute erreur devient une ApiError lisible. */
export async function requestText(service: string, path: string, init: RequestInit = {}): Promise<string> {
  let res: Response;
  try {
    res = await fetch(`/api/${service}${path && `/${path}`}`, {
      cache: "no-store",
      ...init,
      headers: { "Content-Type": "application/json", ...init.headers },
    });
  } catch {
    throw new ApiError(0, "Connexion impossible. Vérifiez votre réseau puis réessayez.");
  }
  // Sans session, le site redirige vers la page de connexion : fetch suivrait et recevrait du HTML.
  if (res.redirected) throw new ApiError(401, SESSION_EXPIRED);
  const text = await res.text();
  if (!res.ok) {
    const body = parse(text);
    throw new ApiError(res.status, friendlyMessage(res.status, body), (body as Problem | null)?.code);
  }
  return text;
}

export const requestJson = async <T>(service: string, path: string, init?: RequestInit) => parse(await requestText(service, path, init)) as T;

export const send = (method: "POST" | "PUT" | "PATCH" | "DELETE", body?: unknown, headers?: Record<string, string>): RequestInit => ({
  method,
  headers,
  body: body === undefined ? undefined : JSON.stringify(body),
});

/** Paramètres d'URL : les valeurs vides sont ignorées. */
export function query(params: Record<string, string | number | boolean | undefined | null>): string {
  const qs = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== "" && value !== false) qs.set(key, String(value));
  });
  return qs.size ? `?${qs}` : "";
}
