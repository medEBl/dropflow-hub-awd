"use client";

import { useMemo, useState } from "react";
import { Headset, Plus, Store, Users, UserX, Warehouse } from "lucide-react";
import { initials } from "@/components/shell/AppShell";
import { useLoad, useSubmit } from "@/components/ui/hooks";
import { ConfirmDialog, dateTime, EmptyState, ErrorBanner, Field, Modal, PageHeader, Pill, SearchInput, StatCard, TableSkeleton, Toast, type ToastMsg } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { accounts, PASSWORD_MIN, STAFF, type Account, type StaffRole } from "@/lib/accounts";
import { roleLabel, type CurrentUser } from "@/lib/roles";

type Group = "sellers" | "suppliers" | "team" | "suspended";
const GROUPS: { id: Group; label: string; icon: typeof Users; color?: string; has: (a: Account) => boolean }[] = [
  { id: "sellers", label: "Vendeurs", icon: Store, has: (a) => a.role === "MERCHANT" },
  { id: "suppliers", label: "Fournisseurs", icon: Warehouse, color: "var(--df-sky)", has: (a) => a.role === "SUPPLIER" },
  { id: "team", label: "Équipe", icon: Headset, color: "var(--df-aqua)", has: (a) => a.role !== "MERCHANT" && a.role !== "SUPPLIER" },
  { id: "suspended", label: "Suspendus", icon: UserX, color: "var(--df-coral)", has: (a) => !a.active },
];

/** Tous les comptes : chercher, suspendre ou réactiver, ajouter un membre de l'équipe. */
export default function UsersClient({ user }: { user: CurrentUser }) {
  const { data, error, reload } = useLoad(accounts.list, { every: 30000 });
  const [group, setGroup] = useState<Group | null>(null);
  const [query, setQuery] = useState("");
  const [adding, setAdding] = useState(false);
  const [changing, setChanging] = useState<Account | null>(null);
  const [toast, setToast] = useState<ToastMsg>(null);
  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    const inGroup = GROUPS.find((g) => g.id === group)?.has;
    return (data ?? []).filter((a) => (!inGroup || inGroup(a)) && (!q || [a.name, a.email, a.company, a.phone, a.number].join(" ").toLowerCase().includes(q)));
  }, [data, group, query]);
  const change = useSubmit(
    () => accounts.setActive(changing!.id, !changing!.active),
    ({ active }) => {
      setToast({ kind: "success", text: active ? "Compte réactivé" : "Compte suspendu" });
      setChanging(null);
      reload();
    }
  );
  const root = useEnter<HTMLDivElement>();
  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader
        icon={Users}
        title="Utilisateurs"
        description="Les vendeurs et les fournisseurs s'inscrivent eux-mêmes. Vous ajoutez les membres de l'équipe."
        actions={
          <button type="button" className="df-btn is--primary" onClick={() => setAdding(true)}>
            <Plus className="df-btn__icon" /> Ajouter un membre
          </button>
        }
      />
      <div className="df-stats">
        {GROUPS.map((g) => (
          <StatCard key={g.id} label={g.label} value={data && data.filter(g.has).length} icon={g.icon} color={g.color} active={group === g.id} onClick={() => setGroup(group === g.id ? null : g.id)} />
        ))}
      </div>
      {error && <ErrorBanner message={error} onRetry={reload} />}
      <section className="flex flex-col gap-4">
        <div className="df-toolbar">
          <SearchInput value={query} onChange={setQuery} placeholder="Nom, e-mail ou téléphone" />
        </div>
        <div className="df-card overflow-hidden">
          {data && visible.length === 0 ? (
            <EmptyState icon={Users} title="Aucun compte ne correspond" hint="Changez la recherche ou le filtre." />
          ) : (
            <div className="overflow-x-auto">
              <table className="df-table">
                <thead>
                  <tr>
                    <th>Nom</th>
                    <th>Contact</th>
                    <th>Compte</th>
                    <th>Inscrit le</th>
                    <th>Statut</th>
                    <th>
                      <span className="sr-only">Action</span>
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {!data && !error && <TableSkeleton columns={6} />}
                  {visible.map((a) => (
                    <tr key={a.id}>
                      <td>
                        <span className="flex items-center gap-3">
                          <span className="df-avatar">{initials(a.name)}</span>
                          <span>
                            <b className="block">{a.name}</b>
                            {a.company && <span className="df-small">{a.company}</span>}
                          </span>
                        </span>
                      </td>
                      <td data-label="Contact">
                        {a.email || "—"}
                        {a.phone && <p className="df-small">{a.phone}</p>}
                      </td>
                      <td data-label="Compte">{roleLabel([a.role])}</td>
                      <td data-label="Inscrit le" className="text-[var(--df-muted)]">{a.createdAt ? dateTime(a.createdAt).split(",")[0] : "—"}</td>
                      <td data-label="Statut">
                        <Pill meta={a.active ? { label: "Actif", pill: "is--imported" } : { label: "Suspendu", pill: "is--rejected" }} />
                      </td>
                      <td className="text-right">
                        {a.id !== user.id && (
                          <button type="button" className="df-btn is--small" onClick={() => setChanging(a)}>
                            {a.active ? "Suspendre" : "Réactiver"}
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </section>
      {changing && (
        <ConfirmDialog
          title={changing.active ? `Suspendre ${changing.name} ?` : `Réactiver ${changing.name} ?`}
          body={change.error ?? (changing.active ? "Cette personne ne pourra plus se connecter. Ses commandes et son argent sont conservés." : "Cette personne pourra se connecter à nouveau.")}
          confirmLabel={changing.active ? "Suspendre" : "Réactiver"}
          tone={changing.active ? "warn" : "primary"}
          busy={change.busy}
          onConfirm={change.submit}
          onClose={() => {
            change.clearError();
            setChanging(null);
          }}
        />
      )}
      {adding && (
        <StaffDialog
          onClose={() => setAdding(false)}
          onDone={(a) => {
            setAdding(false);
            setToast({ kind: "success", text: `${a.name} peut maintenant se connecter` });
            reload();
          }}
        />
      )}
      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}

function StaffDialog({ onClose, onDone }: { onClose: () => void; onDone: (a: Account) => void }) {
  const [form, setForm] = useState({ firstName: "", lastName: "", email: "", password: "" });
  const [role, setRole] = useState<StaffRole>("AGENT");
  const input = (name: keyof typeof form) => ({ id: `staff-${name}`, required: true, value: form[name], onChange: (e: React.ChangeEvent<HTMLInputElement>) => setForm({ ...form, [name]: e.target.value }), className: "df-input" });
  const { busy, error, submit } = useSubmit(() => accounts.addStaff({ role, ...form }), onDone);
  return (
    <Modal title="Ajouter un membre de l'équipe" submitLabel="Créer le compte" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <div className="grid sm:grid-cols-2 gap-4">
        <Field label="Prénom" id="staff-firstName">
          <input {...input("firstName")} autoFocus maxLength={100} />
        </Field>
        <Field label="Nom" id="staff-lastName">
          <input {...input("lastName")} maxLength={100} />
        </Field>
      </div>
      <Field label="Son travail" id="staff-role">
        <select id="staff-role" value={role} onChange={(e) => setRole(e.target.value as StaffRole)} className="df-input df-select">
          {STAFF.map((r) => (
            <option key={r} value={r}>
              {roleLabel([r])}
            </option>
          ))}
        </select>
      </Field>
      <Field label="Adresse e-mail" id="staff-email">
        <input {...input("email")} type="email" maxLength={200} autoComplete="off" />
      </Field>
      <Field label="Mot de passe provisoire" id="staff-password" hint="Donnez-le à cette personne. Elle en choisira un autre à sa première connexion.">
        <input {...input("password")} minLength={PASSWORD_MIN} maxLength={128} autoComplete="off" />
      </Field>
    </Modal>
  );
}
