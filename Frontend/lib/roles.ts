import { normalizeRoles } from "./m6";

/** Nom affiché de chaque rôle, du plus large au plus précis. */
const LABELS: [string, string][] = [
  ["ADMIN", "Administrateur"],
  ["MERCHANT", "Vendeur"],
  ["SUPPLIER", "Fournisseur"],
  ["AGENT", "Agent de confirmation"],
  ["LOGISTICS", "Logistique"],
  ["SUPPORT", "Conseiller"],
  ["FINANCE_AGENT", "Finance"],
];

const all = (roles: string[]) => (roles.includes("FOURNISSEUR") ? ["SUPPLIER", ...normalizeRoles(roles)] : normalizeRoles(roles));

export const hasRole = (roles: string[], ...wanted: string[]) => all(roles).some((role) => wanted.includes(role));

export const roleLabel = (roles: string[]) => LABELS.find(([role]) => all(roles).includes(role))?.[1] ?? "Utilisateur";

export interface CurrentUser {
  id: string;
  name: string;
  email: string;
  username: string;
  roles: string[];
  /** Identifiant du vendeur ou du fournisseur ; à défaut celui du compte (même règle que les services). */
  merchantId: string;
  supplierId: string;
}
