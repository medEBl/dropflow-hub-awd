import "server-only";
import { randomBytes } from "node:crypto";
import { STAFF, type Account, type NewStaff, type OwnerRole, type Registration, type StaffRole } from "@/lib/accounts";

/**
 * Comptes de DropFlow, gérés dans Keycloak avec le compte de service du site (client AUTH_KEYCLOAK_ID).
 * Seul fichier qui parle à l'administration de Keycloak ; jamais appelé depuis le navigateur.
 */

/** Refus à montrer tel quel à l'utilisateur. */
export class AccountError extends Error {
  constructor(
    public status: number,
    message: string
  ) {
    super(message);
  }
}

interface KeycloakUser {
  id: string;
  username: string;
  email?: string;
  firstName?: string;
  lastName?: string;
  enabled: boolean;
  createdTimestamp?: number;
  attributes?: Record<string, string[]>;
}

const ROLES: (OwnerRole | StaffRole)[] = [...[...STAFF].reverse(), "MERCHANT", "SUPPLIER"];

let token: { value: string; until: number } | null = null;
async function serviceToken(): Promise<string> {
  if (token && Date.now() < token.until) return token.value;
  const res = await fetch(`${process.env.AUTH_KEYCLOAK_ISSUER}/protocol/openid-connect/token`, {
    method: "POST",
    body: new URLSearchParams({
      grant_type: "client_credentials",
      client_id: process.env.AUTH_KEYCLOAK_ID ?? "",
      client_secret: process.env.AUTH_KEYCLOAK_SECRET ?? "",
    }),
    cache: "no-store",
  });
  if (!res.ok) throw new Error(`Keycloak refuse le compte de service du site (${res.status})`);
  const { access_token, expires_in } = await res.json();
  token = { value: access_token, until: Date.now() + (expires_in - 30) * 1000 };
  return access_token;
}

async function keycloak(path: string, method = "GET", body?: unknown): Promise<Response> {
  const admin = `${process.env.AUTH_KEYCLOAK_ISSUER}`.replace("/realms/", "/admin/realms/");
  const res = await fetch(`${admin}/${path}`, {
    method,
    headers: { Authorization: `Bearer ${await serviceToken()}`, "Content-Type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
    cache: "no-store",
  });
  if (res.status === 401) token = null;
  if (res.status === 404) throw new AccountError(404, "Ce compte n'existe plus.");
  if (res.status === 409) throw new AccountError(409, "Un compte existe déjà avec cette adresse e-mail. Connectez-vous.");
  if (res.status === 400) throw new AccountError(400, "Vérifiez le nom, l'adresse e-mail et le mot de passe.");
  if (!res.ok) throw new Error(`Keycloak ${method} ${path} : ${res.status}`);
  return res;
}

const enc = encodeURIComponent;
const attribute = (user: KeycloakUser, name: string) => user.attributes?.[name]?.[0] ?? null;

const toAccount = (user: KeycloakUser, role: Account["role"]): Account => ({
  id: user.id,
  username: user.username,
  name: [user.firstName, user.lastName].filter(Boolean).join(" ") || user.username,
  email: user.email ?? "",
  company: attribute(user, "company"),
  phone: attribute(user, "phone"),
  role,
  number: attribute(user, role === "SUPPLIER" ? "supplier_id" : "merchant_id") ?? (role === "SUPPLIER" || role === "MERCHANT" ? user.id : null),
  active: user.enabled,
  createdAt: user.createdTimestamp ? new Date(user.createdTimestamp).toISOString() : null,
});

/** Comptes ayant l'un de ces rôles, chacun une seule fois (son premier rôle), le plus récent d'abord. */
export async function listAccounts(roles = ROLES): Promise<Account[]> {
  const lists = await Promise.all(
    roles.map(async (role) => {
      const users: KeycloakUser[] = await (await keycloak(`roles/${role}/users?briefRepresentation=false&max=1000`)).json();
      return users.map((user) => toAccount(user, role));
    })
  );
  const seen = new Map<string, Account>();
  lists.flat().forEach((account) => seen.has(account.id) || seen.set(account.id, account));
  return Array.from(seen.values()).sort((a, b) => (b.createdAt ?? "").localeCompare(a.createdAt ?? ""));
}

async function create({ role, email, password, temporary, firstName, lastName, attributes }: { role: Account["role"]; email: string; password: string; temporary: boolean; firstName: string; lastName: string; attributes: Record<string, string> }): Promise<Account> {
  const res = await keycloak("users", "POST", {
    username: email,
    email,
    firstName,
    lastName,
    enabled: true,
    attributes: Object.fromEntries(Object.entries(attributes).map(([key, value]) => [key, [value]])),
    credentials: [{ type: "password", value: password, temporary }],
  });
  const id = res.headers.get("location")!.split("/").pop()!;
  try {
    const available: { name: string }[] = await (await keycloak(`users/${id}/role-mappings/realm/available`)).json();
    const wanted = available.filter((r) => r.name === role);
    if (wanted.length === 0) throw new Error(`Rôle ${role} absent de Keycloak`);
    await keycloak(`users/${id}/role-mappings/realm`, "POST", wanted);
  } catch (error) {
    // Un compte sans rôle ne pourrait rien faire et bloquerait l'adresse e-mail
    await keycloak(`users/${id}`, "DELETE").catch(() => undefined);
    throw error;
  }
  return toAccount(await (await keycloak(`users/${id}`)).json(), role);
}

export function registerOwner({ role, company, phone, ...person }: Registration): Promise<Account> {
  const number = randomBytes(6).toString("hex");
  const own: Record<string, string> = role === "MERCHANT" ? { merchant_id: `mrc_${number}` } : { supplier_id: `sup_${number}` };
  return create({ ...person, role, temporary: false, attributes: { ...own, company, phone } });
}

export const addStaff = (staff: NewStaff) => create({ ...staff, temporary: true, attributes: {} });

/** Suspendre ferme aussi les sessions ouvertes du compte. */
export async function setAccountActive(id: string, active: boolean): Promise<void> {
  const user: KeycloakUser = await (await keycloak(`users/${enc(id)}`)).json();
  await keycloak(`users/${enc(id)}`, "PUT", { ...user, enabled: active });
  if (!active) await keycloak(`users/${enc(id)}/logout`, "POST");
}

/** Vérifie un formulaire reçu ; lève une AccountError avec ce qu'il faut corriger. */
export function readForm(body: unknown) {
  const values = (typeof body === "object" && body ? body : {}) as Record<string, unknown>;
  return {
    text(name: string, label: string, max = 100): string {
      const value = typeof values[name] === "string" ? (values[name] as string).trim() : "";
      if (!value || value.length > max) throw new AccountError(400, `Vérifiez ce champ : ${label}.`);
      return value;
    },
    email(): string {
      const value = this.text("email", "adresse e-mail", 200).toLowerCase();
      if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value)) throw new AccountError(400, "Cette adresse e-mail n'est pas valide.");
      return value;
    },
    phone(): string {
      const value = this.text("phone", "téléphone", 20);
      if (!/^\+?[\d\s.-]{8,20}$/.test(value)) throw new AccountError(400, "Ce numéro de téléphone n'est pas valide.");
      return value;
    },
    password(min: number): string {
      const value = values.password;
      if (typeof value !== "string" || value.length < min || value.length > 128) throw new AccountError(400, `Le mot de passe doit avoir au moins ${min} caractères.`);
      return value;
    },
    oneOf<T extends string>(name: string, allowed: readonly T[]): T {
      if (!allowed.includes(values[name] as T)) throw new AccountError(400, "Choisissez le type de compte.");
      return values[name] as T;
    },
  };
}
