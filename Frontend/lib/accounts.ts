import { requestJson, send } from "./http";

/** Comptes que l'on crée soi-même sur la page d'inscription. */
export type OwnerRole = "MERCHANT" | "SUPPLIER";
/** Comptes de l'équipe, créés par un administrateur. */
export type StaffRole = "AGENT" | "LOGISTICS" | "SUPPORT" | "FINANCE_AGENT" | "ADMIN";

export interface Account {
  id: string;
  /** Identifiant de connexion : c'est lui que les services enregistrent quand quelqu'un agit. */
  username: string;
  name: string;
  email: string;
  company: string | null;
  phone: string | null;
  role: OwnerRole | StaffRole;
  /** Numéro de vendeur ou de fournisseur. */
  number: string | null;
  active: boolean;
  createdAt: string | null;
}

export interface Registration {
  role: OwnerRole;
  firstName: string;
  lastName: string;
  company: string;
  phone: string;
  email: string;
  password: string;
}

export interface NewStaff {
  role: StaffRole;
  firstName: string;
  lastName: string;
  email: string;
  /** Provisoire : changé à la première connexion. */
  password: string;
}

export const PASSWORD_MIN = 8;
export const STAFF: StaffRole[] = ["AGENT", "LOGISTICS", "SUPPORT", "FINANCE_AGENT", "ADMIN"];

export const accounts = {
  register: (body: Registration) => requestJson<{ email: string }>("register", "", send("POST", body)),
  list: () => requestJson<Account[]>("accounts", ""),
  addStaff: (body: NewStaff) => requestJson<Account>("accounts", "", send("POST", body)),
  setActive: (id: string, active: boolean) => requestJson<{ active: boolean }>("accounts", encodeURIComponent(id), send("PATCH", { active })),
};
