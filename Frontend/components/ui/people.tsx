"use client";

import { useEffect, useState } from "react";
import { hasRole, type CurrentUser } from "@/lib/roles";
import { Field } from "./kit";

export interface Person {
  /** Numéro de vendeur ou de fournisseur, ou identifiant de connexion, tel qu'il est enregistré. */
  id: string;
  name: string;
  kind: "seller" | "supplier" | "user";
}

let request: Promise<Person[]> | null = null;
/** Noms des comptes, demandés une seule fois. Réservé à l'équipe : liste vide pour les autres comptes. */
function usePeople(staff = true) {
  const [people, setPeople] = useState<Person[]>([]);
  useEffect(() => {
    if (!staff) return;
    let alive = true;
    request ??= fetch("/api/people")
      .then((res) => (res.ok ? (res.json() as Promise<Person[]>) : []))
      .catch(() => []);
    request.then((list) => alive && setPeople(list));
    return () => {
      alive = false;
    };
  }, [staff]);
  return people;
}

/** Nom d'un vendeur ou d'un fournisseur ; son numéro si le nom n'est pas connu. */
export function PersonName({ id }: { id: string | null | undefined }) {
  const person = usePeople().find((p) => p.id === id);
  return <>{person?.name ?? id ?? "—"}</>;
}

/** Qui a agi : « Vous », le nom pour l'équipe, « Équipe DropFlow » pour un vendeur ou un fournisseur. */
export function UserName({ login, user }: { login: string | null | undefined; user: CurrentUser }) {
  const staff = !hasRole(user.roles, "MERCHANT", "SUPPLIER");
  const person = usePeople(staff).find((p) => p.kind === "user" && p.id === login);
  if (!login) return <>—</>;
  if (login === user.username) return <>Vous</>;
  if (/^(system|service|m\d)/i.test(login)) return <>Automatique</>;
  return <>{person?.name ?? (staff ? login : "Équipe DropFlow")}</>;
}

const OWNER = {
  seller: { label: "Vendeur", empty: "Choisir un vendeur", hint: "Son numéro de vendeur" },
  supplier: { label: "Fournisseur", empty: "Choisir un fournisseur", hint: "Son numéro de fournisseur" },
};

/** Choix d'un vendeur ou d'un fournisseur par son nom, ou par son numéro si la liste n'est pas disponible. */
export function OwnerField({ kind, id, value, onChange }: { kind: keyof typeof OWNER; id: string; value: string; onChange: (id: string) => void }) {
  const owners = usePeople().filter((p) => p.kind === kind);
  const text = OWNER[kind];
  return (
    <Field label={text.label} id={id} hint={owners.length ? undefined : text.hint}>
      {owners.length ? (
        <select id={id} required value={value} onChange={(e) => onChange(e.target.value)} className="df-input df-select">
          <option value="">{text.empty}</option>
          {owners.map((o) => (
            <option key={o.id} value={o.id}>
              {o.name}
            </option>
          ))}
        </select>
      ) : (
        <input id={id} required maxLength={64} value={value} onChange={(e) => onChange(e.target.value.trim())} className="df-input" />
      )}
    </Field>
  );
}
