"use client";

import { KeyRound, LogOut, Moon, Settings as SettingsIcon, Sun } from "lucide-react";
import { initials } from "@/components/shell/AppShell";
import { useTheme, type Theme } from "@/components/shell/theme";
import { CopyButton, PageHeader } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { hasRole, roleLabel, type CurrentUser } from "@/lib/roles";

const THEMES: { id: Theme; label: string; icon: typeof Moon }[] = [
  { id: "dark", label: "Sombre", icon: Moon },
  { id: "light", label: "Clair", icon: Sun },
];

/** Profil, apparence et sécurité du compte connecté. */
export default function Settings({ user }: { user: CurrentUser }) {
  const [theme, setTheme] = useTheme();
  const root = useEnter<HTMLDivElement>();
  const number = hasRole(user.roles, "MERCHANT") ? user.merchantId : hasRole(user.roles, "SUPPLIER") ? user.supplierId : null;
  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader icon={SettingsIcon} title="Paramètres" />
      <div className="grid lg:grid-cols-2 gap-6 items-start">
        <section data-reveal className="df-card p-6 flex flex-col gap-6">
          <div className="flex items-center gap-4">
            <span className="df-avatar is--lg">{initials(user.name)}</span>
            <div className="min-w-0">
              <h2 className="df-h-m truncate">{user.name}</h2>
              <p className="df-p">{roleLabel(user.roles)}</p>
            </div>
          </div>
          <dl className="df-kv">
            <dt>Adresse e-mail</dt>
            <dd>{user.email || "—"}</dd>
            {number && (
              <>
                <dt>{hasRole(user.roles, "MERCHANT") ? "Numéro de vendeur" : "Numéro de fournisseur"}</dt>
                <dd className="flex items-center gap-2">
                  <span className="truncate">{number}</span> <CopyButton value={number} label="Copier" />
                </dd>
              </>
            )}
          </dl>
        </section>
        <div className="flex flex-col gap-6">
          <section data-reveal className="df-card p-6 flex flex-col gap-4">
            <h2 className="df-h-s">Apparence</h2>
            <div className="grid grid-cols-2 gap-3" role="group" aria-label="Apparence">
              {THEMES.map(({ id, label, icon: Icon }) => (
                <button key={id} type="button" className="df-choice flex items-center gap-3 font-bold" aria-pressed={theme === id} onClick={() => setTheme(id)}>
                  <Icon className="w-5 h-5" /> {label}
                </button>
              ))}
            </div>
          </section>
          <section data-reveal className="df-card p-6 flex flex-col gap-4">
            <h2 className="df-h-s">Sécurité</h2>
            <div className="flex flex-wrap gap-3">
              <a href="/api/auth/reconnect?action=password&returnTo=/settings" className="df-btn">
                <KeyRound className="df-btn__icon" /> Changer mon mot de passe
              </a>
              <a href="/api/auth/logout" className="df-btn is--ghost">
                <LogOut className="df-btn__icon" /> Se déconnecter
              </a>
            </div>
          </section>
        </div>
      </div>
    </div>
  );
}
